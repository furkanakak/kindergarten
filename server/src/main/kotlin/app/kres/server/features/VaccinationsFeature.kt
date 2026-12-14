package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.LocalDate
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID

/**
 * Aşı takibi. Veli çocuğunun aşı kartını girer (yapılanlar ve planlananlar), öğretmen ve yönetici görür.
 * Sağlık verisi olduğu için kayıt eklemek velinin sağlık açık rızasını ister.
 */
fun ApiRegistry.vaccinationsFeature(s: Services) {

    handle(Api.participantVaccinations) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireHealthScope(context, participantId)
            val today = s.clock.today(orgTimezone(user))
            vaccinationDtos(Vaccinations.selectAll().where { Vaccinations.participantId eq participantId }.toList(), today)
        }
    }

    handle(Api.createVaccination) {
        val participantId = pathId("participantId")
        val req = body.validated()
        val (dto, groupId, name) = dbQuery {
            val child = Access.requireHealthScope(context, participantId).also(Access::requireActive)
            Access.requireHealthConsent(user.orgId, participantId, child.participantName)
            val id = UUID.randomUUID()
            val now = s.clock.now()
            Vaccinations.insert {
                it[Vaccinations.id] = id
                it[Vaccinations.participantId] = participantId
                it[vaccine] = req.vaccine
                it[doseLabel] = req.doseLabel
                it[administeredOn] = req.administeredOn
                it[dueOn] = req.dueOn
                it[note] = req.note
                it[createdBy] = user.userId
                it[createdAt] = now
                it[updatedAt] = now
            }
            val today = s.clock.today(orgTimezone(user))
            Triple(vaccinationDtos(Vaccinations.selectAll().where { Vaccinations.id eq id }.toList(), today).single(), child[Participants.groupId], child.participantName)
        }
        // Veli girdiyse sınıf öğretmeni bilgilensin (ör. aşı sonrası ateş takibi).
        if (user.isGuardian) {
            val teachers = dbQuery { Access.teacherIdsOf(groupId) }
            s.notifier.notify(teachers, NotificationType.VACCINATION_ADDED, "Aşı kaydı: $name", "${dto.vaccine}${dto.doseLabel?.let { " ($it)" } ?: ""}", mapOf("participantId" to dto.participantId))
        }
        dto
    }

    handle(Api.updateVaccination) {
        val id = pathId("vaccinationId")
        val req = body.validated()
        dbQuery {
            requireOwnVaccination(context, id)
            Vaccinations.update({ Vaccinations.id eq id }) {
                it[vaccine] = req.vaccine
                it[doseLabel] = req.doseLabel
                it[administeredOn] = req.administeredOn
                it[dueOn] = req.dueOn
                it[note] = req.note
                it[updatedAt] = s.clock.now()
            }
            vaccinationDtos(Vaccinations.selectAll().where { Vaccinations.id eq id }.toList(), s.clock.today(orgTimezone(user))).single()
        }
    }

    handle(Api.deleteVaccination) {
        val id = pathId("vaccinationId")
        dbQuery {
            requireOwnVaccination(context, id)
            Vaccinations.deleteWhere { Vaccinations.id eq id }
        }
        OkResponse()
    }
}

private fun SaveVaccinationRequest.validated(): SaveVaccinationRequest {
    ensure(vaccine.isNotBlank()) { "Aşının adını yazın" }
    ensure(administeredOn != null || dueOn != null) { "Yapıldığı tarihi ya da planlanan tarihi girin" }
    ensure((note?.length ?: 0) <= 500) { "Not en fazla 500 karakter olabilir" }
    return copy(vaccine = vaccine.trim(), doseLabel = doseLabel?.trim()?.ifBlank { null }, note = note?.trim()?.ifBlank { null })
}

private fun requireOwnVaccination(context: UserContext, id: UUID): ResultRow {
    val row = Vaccinations.selectAll().where { Vaccinations.id eq id }.singleOrNull() ?: notFound("Aşı kaydı bulunamadı")
    Access.requireHealthScope(context, row[Vaccinations.participantId])
    Access.requireAuthorOrClassroom(context.principal, row[Vaccinations.createdBy])
    return row
}

private fun vaccinationDtos(rows: List<ResultRow>, today: LocalDate): List<VaccinationDto> {
    val names = userNames(rows.map { it[Vaccinations.createdBy] })
    return rows.map {
        val administered = it[Vaccinations.administeredOn]
        val due = it[Vaccinations.dueOn]
        VaccinationDto(
            id = it[Vaccinations.id].toString(),
            participantId = it[Vaccinations.participantId].toString(),
            vaccine = it[Vaccinations.vaccine],
            doseLabel = it[Vaccinations.doseLabel],
            administeredOn = administered,
            dueOn = due,
            status = when {
                administered != null -> VaccinationStatus.DONE
                due != null && due < today -> VaccinationStatus.OVERDUE
                else -> VaccinationStatus.PLANNED
            },
            note = it[Vaccinations.note],
            recordedByName = names[it[Vaccinations.createdBy]].orEmpty(),
            updatedAt = it[Vaccinations.updatedAt],
        )
    }.sortedWith(compareBy<VaccinationDto> { it.status != VaccinationStatus.OVERDUE }.thenByDescending { it.administeredOn ?: it.dueOn })
}
