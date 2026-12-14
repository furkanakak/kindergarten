package app.kres.server.core

import app.kres.server.db.Organizations
import app.kres.server.db.PlatformAuditLog
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID

/** Platform değişiklik kaydı. Bir `dbQuery` içinden çağrılır. */
object PlatformAudit {
    /**
     * [actorId] boşsa işlemi sistem yaptı (deneme bitişi, zamanlı silme). Kurumun adı da yazılır:
     * kurum silindikten sonra kayıt "hangi kurum" sorusuna yine cevap verir. Kurum o anda silinmişse
     * kayıt kurum bağı olmadan, [knownOrgName] ile yazılır.
     */
    fun record(now: Instant, actorId: UUID?, action: String, orgId: UUID?, summary: String, knownOrgName: String? = null) {
        val current = orgId?.let { id -> Organizations.select(Organizations.name).where { Organizations.id eq id }.singleOrNull()?.get(Organizations.name) }
        val orgName = current ?: knownOrgName
        PlatformAuditLog.insert {
            it[id] = UUID.randomUUID()
            it[PlatformAuditLog.actorId] = actorId
            it[PlatformAuditLog.action] = action
            it[PlatformAuditLog.orgId] = orgId?.takeIf { current != null }
            it[PlatformAuditLog.orgName] = orgName
            it[PlatformAuditLog.summary] = summary
            it[at] = now
        }
    }

    const val SYSTEM_NAME = "Sistem"
}
