package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.notify.SmsMessage
import app.kres.server.notify.SmsText
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.slf4j.LoggerFactory
import java.util.UUID

/*
 * Öğretmenin mesaj oluşturucusu: hazır şablonlar, kişiye özel yer tutucular ({veli}, {cocuk} ...), önizleme ve
 * gönderim. Kanallar: uygulama bildirimi (her zaman) ve SMS (yalnızca sunucuda SMS sağlayıcısı tanımlıysa).
 * Her gönderim kayda geçer (kim, kaç kişi, kaç SMS): SMS ücretlidir.
 */
fun ApiRegistry.composerFeature(s: Services) {
    val log = LoggerFactory.getLogger("composer")

    // ---------- Şablonlar ----------

    handle(Api.messageTemplates) {
        val category = query("category")?.let { v -> TemplateCategory.entries.find { it.name == v } ?: badRequest("Bilinmeyen şablon türü: $v") }
        dbQuery { Templates.list(user.orgId, category) }
    }

    handle(Api.createMessageTemplate) {
        val req = Templates.validate(body)
        dbQuery {
            val id = UUID.randomUUID()
            MessageTemplates.insert {
                it[MessageTemplates.id] = id
                it[orgId] = user.orgId
                it[title] = req.title
                it[MessageTemplates.body] = req.body
                it[category] = req.category.name
                it[createdBy] = user.userId
            }
            Templates.list(user.orgId, null).single { it.id == id.toString() }
        }
    }

    handle(Api.updateMessageTemplate) {
        val id = pathId("templateId")
        val req = Templates.validate(body)
        dbQuery {
            Templates.require(user.orgId, id)
            MessageTemplates.update({ MessageTemplates.id eq id }) {
                it[title] = req.title
                it[MessageTemplates.body] = req.body
                it[category] = req.category.name
            }
            Templates.list(user.orgId, null).single { it.id == id.toString() }
        }
    }

    handle(Api.deleteMessageTemplate) {
        val id = pathId("templateId")
        dbQuery {
            Templates.require(user.orgId, id)
            MessageTemplates.deleteWhere { MessageTemplates.id eq id }
        }
        OkResponse()
    }

    // ---------- Oluştur, önizle, gönder ----------

    handle(Api.composeOptions) {
        ComposeOptionsDto(
            placeholders = MessagePlaceholder.entries,
            channels = listOfNotNull(ComposeChannel.IN_APP, ComposeChannel.SMS.takeIf { s.sms != null }),
            smsSegmentLength = SmsText.segmentLength("ş"),
        )
    }

    handle(Api.composePreview) {
        val req = Compose.validate(body, smsAvailable = s.sms != null)
        val messages = dbQuery { Compose.render(s, context, req) }
        ComposePreviewDto(
            recipients = messages.map { m ->
                ComposeRecipientDto(
                    guardianName = m.guardianName,
                    participantName = m.participantName,
                    text = m.text,
                    hasPhone = m.phone != null,
                    smsSegments = if (ComposeChannel.SMS in req.channels) SmsText.segments(m.text) else 0,
                )
            },
            smsCount = if (ComposeChannel.SMS in req.channels) messages.filter { it.phone != null }.sumOf { SmsText.segments(it.text) } else 0,
            unknownPlaceholders = Compose.unknownPlaceholders(req.title + " " + req.body),
        )
    }

    handle(Api.composeSend) {
        val req = Compose.validate(body, smsAvailable = s.sms != null)
        val unknown = Compose.unknownPlaceholders(req.title + " " + req.body)
        ensure(unknown.isEmpty()) { "Tanınmayan yer tutucu: ${unknown.joinToString()}" }
        val messages = dbQuery { Compose.render(s, context, req) }
        ensure(messages.isNotEmpty()) { "Seçilen çocukların açık hesaplı velisi yok" }

        if (ComposeChannel.IN_APP in req.channels) {
            messages.forEach { m ->
                s.notifier.notify(listOf(m.guardianId), NotificationType.CLASS_MESSAGE, m.title, m.text, mapOf("participantId" to m.participantId.toString()))
            }
        }
        var smsSent = 0
        var smsFailed = 0
        val withoutPhone = messages.count { it.phone == null }
        if (ComposeChannel.SMS in req.channels) {
            val sms = messages.mapNotNull { m -> m.phone?.let { SmsMessage(it, m.text) } }
            val failed = runCatching { s.sms!!.send(sms) }.getOrElse { e ->
                log.warn("SMS gönderilemedi: {}", e.message)
                sms.map { it.to }.toSet()
            }
            smsFailed = sms.count { it.to in failed }
            smsSent = sms.size - smsFailed
        }
        dbQuery {
            ComposeLog.insert {
                it[id] = UUID.randomUUID()
                it[orgId] = user.orgId
                it[sentBy] = user.userId
                it[title] = req.title
                it[channels] = req.channels.joinToString(",") { c -> c.name }
                it[recipientCount] = messages.size
                it[smsCount] = smsSent
                it[createdAt] = s.clock.now()
            }
        }
        ComposeResultDto(
            notified = if (ComposeChannel.IN_APP in req.channels) messages.size else 0,
            smsSent = smsSent,
            smsSkippedNoPhone = if (ComposeChannel.SMS in req.channels) withoutPhone else 0,
            smsFailed = smsFailed,
        )
    }
}

private object Templates {
    fun validate(req: SaveMessageTemplateRequest): SaveMessageTemplateRequest {
        val title = req.title.trim()
        val body = req.body.trim()
        ensure(title.isNotEmpty() && title.length <= SaveMessageTemplateRequest.MAX_TITLE) { "Başlık 1-${SaveMessageTemplateRequest.MAX_TITLE} karakter olmalı" }
        ensure(body.isNotEmpty() && body.length <= SaveMessageTemplateRequest.MAX_BODY) { "Metin 1-${SaveMessageTemplateRequest.MAX_BODY} karakter olmalı" }
        return req.copy(title = title, body = body)
    }

    fun require(orgId: UUID, id: UUID) {
        MessageTemplates.select(MessageTemplates.id).where { (MessageTemplates.id eq id) and (MessageTemplates.orgId eq orgId) }
            .singleOrNull() ?: notFound("Şablon bulunamadı")
    }

    fun list(orgId: UUID, category: TemplateCategory?): List<MessageTemplateDto> {
        val rows = MessageTemplates.selectAll()
            .where {
                val op = MessageTemplates.orgId eq orgId
                if (category != null) op and (MessageTemplates.category eq category.name) else op
            }
            .orderBy(MessageTemplates.title).toList()
        val names = userNames(rows.map { it[MessageTemplates.createdBy] })
        return rows.map {
            MessageTemplateDto(
                id = it[MessageTemplates.id].toString(),
                title = it[MessageTemplates.title],
                body = it[MessageTemplates.body],
                category = TemplateCategory.valueOf(it[MessageTemplates.category]),
                createdByName = it[MessageTemplates.createdBy]?.let(names::get),
            )
        }
    }
}

private object Compose {
    private val TOKEN = Regex("\\{[^{}\\s]{1,30}}")

    data class Message(
        val guardianId: UUID,
        val guardianName: String,
        val participantId: UUID,
        val participantName: String,
        val title: String,
        val text: String,
        /** SMS için uluslararası biçimde cep telefonu; yoksa ya da cep değilse boş. */
        val phone: String?,
    )

    fun validate(req: ComposeRequest, smsAvailable: Boolean): ComposeRequest {
        val title = req.title.trim()
        val body = req.body.trim()
        ensure(title.isNotEmpty() && title.length <= ComposeRequest.MAX_TITLE) { "Başlık 1-${ComposeRequest.MAX_TITLE} karakter olmalı" }
        ensure(body.isNotEmpty() && body.length <= ComposeRequest.MAX_BODY) { "Metin 1-${ComposeRequest.MAX_BODY} karakter olmalı" }
        ensure(req.channels.isNotEmpty()) { "En az bir kanal seçin" }
        if (ComposeChannel.SMS in req.channels && !smsAvailable) conflict("SMS gönderimi bu sunucuda açık değil", "sms_unavailable")
        ensure(req.groupId != null || req.participantIds.isNotEmpty()) { "Bir sınıf ya da en az bir çocuk seçin" }
        ensure(req.participantIds.size <= ComposeRequest.MAX_RECIPIENTS) { "En fazla ${ComposeRequest.MAX_RECIPIENTS} çocuk seçilebilir" }
        return req.copy(title = title, body = body, channels = req.channels.distinct())
    }

    fun unknownPlaceholders(text: String): List<String> {
        val known = MessagePlaceholder.entries.map { it.token }.toSet()
        return TOKEN.findAll(text).map { it.value }.filter { it !in known }.distinct().toList()
    }

    /** Alıcıları bulur ve her (veli, çocuk) çifti için metni doldurur. Personel kapsamı uygulanır. */
    fun render(s: Services, context: UserContext, req: ComposeRequest): List<Message> {
        val user = context.principal
        val children = if (req.participantIds.isNotEmpty()) {
            req.participantIds.map { parseUuid(it, "participantId") }.distinct().map { Access.requireActiveParticipant(context, it) }
        } else {
            val groupId = parseUuid(req.groupId!!, "groupId")
            Access.requireStaffGroup(context, groupId)
            Access.visibleChildrenOf(context, groupId)
        }
        if (children.isEmpty()) return emptyList()
        val groups = groupNames(children.map { it[Participants.groupId] })
        val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
            .select(Guardianships.participantId, Users.id, Users.displayName, Users.phone)
            .where { (Guardianships.participantId inList children.map { it[Participants.id] }) and (Users.active eq true) }
            .groupBy { it[Guardianships.participantId] }
        val organization = Organizations.select(Organizations.name).where { Organizations.id eq user.orgId }.single()[Organizations.name]
        val sender = userNames(listOf(user.userId))[user.userId].orEmpty()
        val today = formatDate(s.clock.today(orgTimezone(user)))

        val messages = children.flatMap { child ->
            guardians[child[Participants.id]].orEmpty().map { g ->
                val values = mapOf(
                    MessagePlaceholder.GUARDIAN to g[Users.displayName],
                    MessagePlaceholder.CHILD to child[Participants.firstName],
                    MessagePlaceholder.CHILD_FULL to child.participantName,
                    MessagePlaceholder.GROUP to groups[child[Participants.groupId]].orEmpty(),
                    MessagePlaceholder.SENDER to sender,
                    MessagePlaceholder.ORGANIZATION to organization,
                    MessagePlaceholder.DATE to today,
                )
                Message(
                    guardianId = g[Users.id],
                    guardianName = g[Users.displayName],
                    participantId = child[Participants.id],
                    participantName = child.participantName,
                    title = fill(req.title, values),
                    text = fill(req.body, values),
                    phone = SmsText.normalizeTurkishMobile(g[Users.phone]),
                )
            }
        }
        ensure(messages.size <= ComposeRequest.MAX_RECIPIENTS) { "Tek seferde en fazla ${ComposeRequest.MAX_RECIPIENTS} mesaj gönderilebilir" }
        return messages
    }

    private fun fill(template: String, values: Map<MessagePlaceholder, String>): String =
        values.entries.fold(template) { text, (placeholder, value) -> text.replace(placeholder.token, value) }
}
