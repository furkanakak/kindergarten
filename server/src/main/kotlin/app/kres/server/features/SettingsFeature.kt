package app.kres.server.features

import app.kres.shared.model.BrandPalettes
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import io.ktor.server.request.userAgent
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import java.util.UUID

/** KVKK metinleri ve kurum ayarları (modüller). */
fun ApiRegistry.settingsFeature(s: Services) {

    // ---------- KVKK ----------

    handle(Api.legalDocuments) {
        dbQuery {
            val docs = Policy.documentsFor(user.role, user.orgId)
            val decisions = Policy.latestDecisions(user.userId, docs.map { it[LegalDocuments.id] })
            docs.map { it.toLegalDto(decisions[it[LegalDocuments.id]]) }
        }
    }

    handle(Api.decideConsent) {
        val req = body
        val agent = call.request.userAgent()?.take(300)
        dbQuery {
            val docId = parseUuid(req.documentId, "documentId")
            // Yalnızca yürürlükteki sürüme karar verilebilir; eski sürüme verilen karar geçersizdir.
            val doc = Policy.documentsFor(user.role, user.orgId).firstOrNull { it[LegalDocuments.id] == docId }
                ?: notFound("Metin bulunamadı ya da güncel değil")
            if (doc[LegalDocuments.kind] == LegalDocumentKind.PRIVACY_NOTICE.name) {
                ensure(req.accepted) { "Aydınlatma metni bilgilendirme amaçlıdır; okuduğunuzu onaylamanız gerekir" }
            }
            ConsentDecisions.insert {
                it[id] = UUID.randomUUID()
                it[documentId] = docId
                it[userId] = user.userId
                it[accepted] = req.accepted
                it[decidedAt] = s.clock.now()
                it[userAgent] = agent
            }
            doc.toLegalDto(Policy.latestDecisions(user.userId, listOf(docId))[docId])
        }
    }

    handle(Api.publishLegalDocument) {
        val req = body
        ensure(req.title.isNotBlank() && req.body.isNotBlank()) { "Başlık ve metin gerekli" }
        ensure(req.kind == LegalDocumentKind.EXPLICIT_CONSENT || req.purpose == ConsentPurpose.GENERAL) {
            "Aydınlatma metninin amacı GENERAL olmalı"
        }
        dbQuery {
            val latest = LegalDocuments.select(LegalDocuments.version)
                .where { (LegalDocuments.orgId eq user.orgId) and (LegalDocuments.kind eq req.kind.name) and (LegalDocuments.purpose eq req.purpose.name) }
                .maxOfOrNull { it[LegalDocuments.version] } ?: 0
            val id = UUID.randomUUID()
            LegalDocuments.insert {
                it[LegalDocuments.id] = id
                it[orgId] = user.orgId
                it[kind] = req.kind.name
                it[purpose] = req.purpose.name
                it[version] = latest + 1
                it[title] = req.title.trim()
                it[LegalDocuments.body] = req.body.trim()
                it[publishedBy] = user.userId
                it[publishedAt] = s.clock.now()
            }
            LegalDocuments.selectAll().where { LegalDocuments.id eq id }.single().toLegalDto(null)
        }
    }

    // ---------- Modüller ----------

    handle(Api.settings) { dbQuery { settingsOf(s, user.orgId) } }

    handle(Api.saveHealthScope) {
        val req = body
        dbQuery {
            Organizations.update({ Organizations.id eq user.orgId }) { it[teacherHealthOwnClass] = req.teacherOwnClassOnly }
            settingsOf(s, user.orgId)
        }
    }

    // Kurum rengi: müdür hazır paletlerden seçer ya da logodan otomatik seçime bırakır (bkz. Branding).
    handle(Api.organizationPaletteTemplates) { BrandPalettes.templates }

    handle(Api.organizationPalette) {
        val paletteId = body.paletteId?.trim()?.ifEmpty { null }
        dbQuery { Branding.setPalette(s, user.orgId, paletteId) }
    }

    handle(Api.organizationLogo) {
        Branding.replaceLogo(s, user.orgId, body.dataBase64)
    }

    handle(Api.recordAudit) {
        val entity = query("entity")?.let { name -> AuditEntity.entries.find { it.name == name } ?: badRequest("Geçersiz kayıt türü: $name") }
        val participantId = queryId("participantId")
        val before = query("before")?.let { runCatching { kotlinx.datetime.Instant.parse(it) }.getOrElse { badRequest("before geçerli bir zaman olmalı") } }
        val limit = query("limit")?.toIntOrNull() ?: 100
        dbQuery { RecordAuditLog.history(user.orgId, entity, participantId, before, limit) }
    }

    handle(Api.updateFeatures) {
        val enabled = body.enabled.toSet()
        dbQuery {
            val notInPlan = enabled - Policy.entitledFeatures(user.orgId)
            if (notInPlan.isNotEmpty()) {
                forbidden("Paketinizde olmayan modül açılamaz: ${notInPlan.joinToString { it.title }}")
            }
            OrganizationFeatures.deleteWhere { orgId eq user.orgId }
            OrganizationFeatures.batchInsert(enabled) { feature ->
                this[OrganizationFeatures.orgId] = user.orgId
                this[OrganizationFeatures.feature] = feature.name
            }
            settingsOf(s, user.orgId)
        }
    }
}

private fun settingsOf(s: Services, orgId: UUID) = OrganizationSettingsDto(
    organization = Organizations.selectAll().where { Organizations.id eq orgId }.single().toOrganizationDto(s.storage),
    enabledFeatures = Policy.enabledFeatures(orgId).sorted(),
    availableFeatures = Policy.entitledFeatures(orgId).sorted(),
    teacherHealthOwnClassOnly = Access.teacherHealthOwnClassOnly(orgId),
)

private fun ResultRow.toLegalDto(decision: ResultRow?) = LegalDocumentDto(
    id = this[LegalDocuments.id].toString(),
    kind = LegalDocumentKind.valueOf(this[LegalDocuments.kind]),
    purpose = ConsentPurpose.valueOf(this[LegalDocuments.purpose]),
    version = this[LegalDocuments.version],
    title = this[LegalDocuments.title],
    body = this[LegalDocuments.body],
    publishedAt = this[LegalDocuments.publishedAt],
    myDecision = decision?.let { ConsentDecisionDto(it[ConsentDecisions.accepted], it[ConsentDecisions.decidedAt]) },
)
