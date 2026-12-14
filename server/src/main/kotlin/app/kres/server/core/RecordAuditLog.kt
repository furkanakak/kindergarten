package app.kres.server.core

import app.kres.server.db.*
import app.kres.shared.model.AuditAction
import app.kres.shared.model.AuditEntity
import app.kres.shared.model.CancelRecordRequest
import app.kres.shared.model.RecordAuditDto
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import java.util.UUID

/**
 * Silinmeyen kayıtların işlem kaydı: yoklama, aidat, ilaç ve çocuk kaydı. Kim, neyi, ne zaman değiştirdi.
 * Kayıt yalnızca eklenir; düzeltilmez ve silinmez (çocuk kalıcı silinince onun satırları da gider, KVKK).
 * Personel yetki değişiklikleri ayrı tutulur ([StaffAccess]).
 *
 * Bu fonksiyonlar bir `dbQuery` içinden, kaydı değiştiren işlemle aynı işlemde çağrılır.
 */
object RecordAuditLog {
    const val MAX_LIMIT = 200

    fun write(
        ctx: UserContext, entity: AuditEntity, entityId: UUID, action: AuditAction, at: Instant,
        participantId: UUID? = null, detail: String? = null,
    ) {
        val actor = ctx.principal.userId
        val name = Users.select(Users.displayName).where { Users.id eq actor }.single()[Users.displayName]
        RecordAudit.insert {
            it[id] = UUID.randomUUID()
            it[orgId] = ctx.principal.orgId
            it[RecordAudit.entity] = entity.name
            it[RecordAudit.entityId] = entityId
            it[RecordAudit.action] = action.name
            it[RecordAudit.detail] = detail
            it[RecordAudit.participantId] = participantId
            it[actorId] = actor
            it[actorName] = name
            it[RecordAudit.at] = at
        }
    }

    /** İptal gerekçesi: zorunlu, en fazla [CancelRecordRequest.MAX_REASON] karakter. */
    fun cancelReason(req: CancelRecordRequest): String {
        val reason = req.reason.trim()
        ensure(reason.isNotEmpty()) { "İptal gerekçesi gerekli" }
        ensure(reason.length <= CancelRecordRequest.MAX_REASON) { "Gerekçe en fazla ${CancelRecordRequest.MAX_REASON} karakter olabilir" }
        return reason
    }

    fun history(orgId: UUID, entity: AuditEntity?, participantId: UUID?, before: Instant?, limit: Int): List<RecordAuditDto> {
        val rows = RecordAudit.selectAll()
            .where {
                var op: Op<Boolean> = RecordAudit.orgId eq orgId
                if (entity != null) op = op and (RecordAudit.entity eq entity.name)
                if (participantId != null) op = op and (RecordAudit.participantId eq participantId)
                if (before != null) op = op and (RecordAudit.at less before)
                op
            }
            .orderBy(RecordAudit.at to SortOrder.DESC, RecordAudit.id to SortOrder.ASC)
            .limit(limit.coerceIn(1, MAX_LIMIT))
            .toList()
        val children = rows.mapNotNull { it[RecordAudit.participantId] }.toSet().let { ids ->
            if (ids.isEmpty()) emptyMap()
            else Participants.select(Participants.id, Participants.firstName, Participants.lastName)
                .where { Participants.id inList ids }
                .associate { it[Participants.id] to "${it[Participants.firstName]} ${it[Participants.lastName]}" }
        }
        return rows.map {
            RecordAuditDto(
                id = it[RecordAudit.id].toString(),
                entity = AuditEntity.valueOf(it[RecordAudit.entity]),
                entityId = it[RecordAudit.entityId].toString(),
                action = AuditAction.valueOf(it[RecordAudit.action]),
                detail = it[RecordAudit.detail],
                participantId = it[RecordAudit.participantId]?.toString(),
                participantName = it[RecordAudit.participantId]?.let { p -> children[p] },
                actorName = it[RecordAudit.actorName],
                at = it[RecordAudit.at],
            )
        }
    }
}
