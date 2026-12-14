package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID

/**
 * Servis rotaları. Rotayı ve görevlisini müdür kurar; servis görevlisi (ya da servis paketi verilmiş öğretmen /
 * personel) yalnızca kendi rotalarını ve o rotalardaki çocukların yoklama durumunu ve teslim zincirini görür.
 * Çocuğun sağlık, günlük bakım, fotoğraf ve aidat bilgisi burada yoktur.
 */
fun ApiRegistry.transportFeature(s: Services) {

    handle(Api.transportRoutes) {
        dbQuery { routeDtos(s, visibleRouteIds(context)) }
    }

    handle(Api.createRoute) {
        val req = body
        dbQuery {
            val id = UUID.randomUUID()
            TransportRoutes.insert {
                it[TransportRoutes.id] = id
                it[orgId] = user.orgId
                it[name] = req.validName()
                it[createdAt] = s.clock.now()
            }
            writeRoute(user.orgId, id, req)
            routeDtos(s, listOf(id)).single()
        }
    }

    handle(Api.updateRoute) {
        val id = pathId("routeId")
        val req = body
        dbQuery {
            requireRoute(user.orgId, id)
            TransportRoutes.update({ TransportRoutes.id eq id }) { it[name] = req.validName() }
            writeRoute(user.orgId, id, req)
            routeDtos(s, listOf(id)).single()
        }
    }

    handle(Api.deleteRoute) {
        val id = pathId("routeId")
        dbQuery {
            requireRoute(user.orgId, id)
            TransportRoutes.deleteWhere { TransportRoutes.id eq id }
        }
        OkResponse()
    }

    handle(Api.routeDay) {
        val id = pathId("routeId")
        dbQuery {
            requireRoute(user.orgId, id)
            if (id !in visibleRouteIds(context)) notFound("Rota bulunamadı")
            val day = queryDate("date") ?: s.clock.today(orgTimezone(user))
            val route = routeDtos(s, listOf(id)).single()
            val children = Participants.selectAll()
                .where { Participants.id inList route.stops.map { UUID.fromString(it.participantId) } }
                .toList()
            val attendance = attendanceFor(children, day).associateBy { it.participantId }
            val handovers = handoversFor(children.map { it[Participants.id] }, day).groupBy { it.participantId }
            RouteDayDto(
                route = route,
                date = day,
                stops = route.stops.map { stop ->
                    val a = attendance[stop.participantId]
                    RouteDayStopDto(
                        stop = stop,
                        attendance = a?.status ?: AttendanceStatus.UNKNOWN,
                        guardianNote = a?.guardianNote,
                        handovers = handovers[stop.participantId].orEmpty(),
                    )
                },
            )
        }
    }
}

private const val MAX_ROUTE_NAME = 80

private fun SaveRouteRequest.validName(): String {
    val trimmed = name.trim()
    ensure(trimmed.isNotEmpty() && trimmed.length <= MAX_ROUTE_NAME) { "Rota adı 1-$MAX_ROUTE_NAME karakter olmalı" }
    return trimmed
}

/** Müdür kurumun bütün rotalarını, diğerleri yalnızca sürdükleri rotaları görür. */
private fun visibleRouteIds(context: UserContext): List<UUID> {
    val user = context.principal
    // Müdür ve öğretmen bütün rotaları görür; servis görevlisi (öğretmen olmayan) yalnızca sürdüğü rotaları.
    return if (user.role == Role.ADMIN || user.role == Role.TEACHER) {
        TransportRoutes.select(TransportRoutes.id).where { TransportRoutes.orgId eq user.orgId }.map { it[TransportRoutes.id] }
    } else {
        RouteDrivers.select(RouteDrivers.routeId).where { RouteDrivers.userId eq user.userId }.map { it[RouteDrivers.routeId] }
    }
}

private fun requireRoute(orgId: UUID, id: UUID): ResultRow =
    TransportRoutes.selectAll().where { (TransportRoutes.id eq id) and (TransportRoutes.orgId eq orgId) }.singleOrNull()
        ?: notFound("Rota bulunamadı")

/** Görevlileri ve durakları doğrular, sonra rotayı tamamen yeniler. */
private fun writeRoute(orgId: UUID, routeId: UUID, req: SaveRouteRequest) {
    val driverIds = req.driverIds.map { parseUuid(it, "driverIds") }.toSet()
    ensure(driverIds.isNotEmpty()) { "Rotayı sürecek en az bir kişi seçin" }
    val drivers = Users.selectAll()
        .where { (Users.id inList driverIds) and (Users.orgId eq orgId) and (Users.active eq true) }
        .toList()
    ensure(drivers.size == driverIds.size) { "Görevlilerden biri bulunamadı ya da hesabı kapalı" }
    drivers.forEach { row ->
        val role = Role.valueOf(row[Users.role])
        val canDrive = Permission.TRANSPORT in Policy.permissionsOf(row[Users.id], role)
        ensure(canDrive) { "${row[Users.displayName]} servis görevlisi değil; önce servis paketini verin" }
    }

    val stops = req.stops.map { parseUuid(it.participantId, "participantId") to it.stopName?.trim()?.ifBlank { null } }
    ensure(stops.map { it.first }.toSet().size == stops.size) { "Bir çocuk rotada bir kez yer alır" }
    stops.forEach { (_, stop) -> ensure(stop == null || stop.length <= MAX_ROUTE_NAME) { "Durak adı en fazla $MAX_ROUTE_NAME karakter olabilir" } }
    val children = stops.map { it.first }
    if (children.isNotEmpty()) {
        val found = Participants.select(Participants.id)
            .where { (Participants.id inList children) and (Participants.orgId eq orgId) and (Participants.active eq true) }
            .count()
        ensure(found.toInt() == children.size) { "Çocuklardan biri bulunamadı ya da kaydı arşivde" }
    }

    RouteDrivers.deleteWhere { RouteDrivers.routeId eq routeId }
    RouteDrivers.batchInsert(driverIds) { d ->
        this[RouteDrivers.routeId] = routeId
        this[RouteDrivers.userId] = d
    }
    RouteStops.deleteWhere { RouteStops.routeId eq routeId }
    RouteStops.batchInsert(stops.withIndex()) { (i, stop) ->
        this[RouteStops.routeId] = routeId
        this[RouteStops.participantId] = stop.first
        this[RouteStops.position] = i
        this[RouteStops.stopName] = stop.second
    }
}

private fun routeDtos(s: Services, ids: List<UUID>): List<TransportRouteDto> {
    if (ids.isEmpty()) return emptyList()
    val drivers = RouteDrivers.join(Users, JoinType.INNER, RouteDrivers.userId, Users.id)
        .select(RouteDrivers.routeId, Users.id, Users.displayName)
        .where { RouteDrivers.routeId inList ids }
        .groupBy({ it[RouteDrivers.routeId] }, { RouteDriverDto(it[Users.id].toString(), it[Users.displayName]) })
    val stopRows = RouteStops.join(Participants, JoinType.INNER, RouteStops.participantId, Participants.id)
        .selectAll()
        .where { (RouteStops.routeId inList ids) and (Participants.active eq true) }
        .orderBy(RouteStops.position)
        .toList()
    val groups = groupNames(stopRows.map { it[Participants.groupId] })
    val stops = stopRows.groupBy({ it[RouteStops.routeId] }) {
        RouteStopDto(
            participantId = it[Participants.id].toString(),
            participantName = it.participantName,
            groupId = it[Participants.groupId].toString(),
            groupName = groups[it[Participants.groupId]].orEmpty(),
            photoUrl = it[Participants.photoKey]?.let { key -> s.storage.presignDownload(key) },
            stopName = it[RouteStops.stopName],
            position = it[RouteStops.position],
        )
    }
    return TransportRoutes.selectAll().where { TransportRoutes.id inList ids }.orderBy(TransportRoutes.name).map {
        val id = it[TransportRoutes.id]
        TransportRouteDto(id.toString(), it[TransportRoutes.name], drivers[id].orEmpty().sortedBy { d -> d.displayName }, stops[id].orEmpty())
    }
}
