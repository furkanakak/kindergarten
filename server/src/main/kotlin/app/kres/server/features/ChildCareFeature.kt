package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.core.Access.pickup
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID

/**
 * Çocuk bakımının üç modülü:
 *  - Sağlık kartı: alerjiler, kronik durumlar, acil durum kişileri (sağlık verisi; muhasebe ve servis görmez).
 *  - Teslim alacak kişiler: veliler + velinin ya da sınıf personelinin eklediği yetkili kişiler.
 *  - Uyku takibi: öğretmen sınıfta topluca başlatır / bitirir, veli çocuğunun gününde görür.
 */
fun ApiRegistry.childCareFeature(s: Services) {

    // ---------- Sağlık kartı ----------

    handle(Api.healthCard) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireHealthScope(context, participantId)
            HealthCard.read(participantId)
        }
    }

    handle(Api.saveHealthCard) {
        val participantId = pathId("participantId")
        val req = body.validated()
        val (card, name) = dbQuery {
            val child = Access.requireHealthScope(context, participantId).also(Access::requireActive)
            Access.requireHealthConsent(user.orgId, participantId, child.participantName)
            HealthCard.write(participantId, req, user.userId, s.clock.now())
            HealthCard.read(participantId) to child.participantName
        }
        // Personel güncellediyse velilere haber verilir; veli güncellediyse kimseye bildirim gitmez
        // (kurum tarafının bildirim alanı yok, öğretmen kartı çocuğun sayfasında görür).
        val recipients = if (user.isGuardian) emptySet() else dbQuery { Access.guardianIdsOf(listOf(participantId)) } - user.userId
        s.notifier.notify(recipients, NotificationType.HEALTH_CARD, "Sağlık kartı güncellendi: $name", "Alerji ve acil durum bilgilerine göz atın.", mapOf("participantId" to participantId.toString()))
        card
    }

    // ---------- Teslim alacak kişiler ----------

    handle(Api.pickupPeople) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context.pickup, participantId)
            PickupList.of(participantId, showPhone = AccessRules.canSeeGuardianContact(user.role) || user.isGuardian)
        }
    }

    handle(Api.addPickupPerson) {
        val participantId = pathId("participantId")
        val req = body.validated()
        dbQuery {
            Access.requireActiveParticipant(context.pickup, participantId)
            val id = UUID.randomUUID()
            PickupPeople.insert {
                it[PickupPeople.id] = id
                it[PickupPeople.participantId] = participantId
                it[name] = req.name
                it[relation] = req.relation
                it[phone] = req.phone
                it[note] = req.note
                it[active] = true
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            PickupList.of(participantId, showPhone = true).single { it.id == id.toString() }
        }
    }

    handle(Api.updatePickupPerson) {
        val id = pathId("pickupPersonId")
        val req = body.validated()
        dbQuery {
            val row = requirePickupPerson(context.pickup, id)
            PickupPeople.update({ PickupPeople.id eq id }) {
                it[name] = req.name
                it[relation] = req.relation
                it[phone] = req.phone
                it[note] = req.note
            }
            PickupList.of(row[PickupPeople.participantId], showPhone = true).single { it.id == id.toString() }
        }
    }

    handle(Api.removePickupPerson) {
        val id = pathId("pickupPersonId")
        dbQuery {
            requirePickupPerson(context.pickup, id)
            // Silinmez, pasife alınır: geçmiş teslim kayıtları kimin teslim aldığını göstermeye devam eder.
            PickupPeople.update({ PickupPeople.id eq id }) { it[active] = false }
        }
        OkResponse()
    }

    // ---------- Velinin bugünkü teslim planı ----------

    handle(Api.pickupPlan) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context.pickup, participantId)
            PickupPlan.of(listOf(participantId), s.clock.today(orgTimezone(user))).singleOrNull()
        }
    }

    handle(Api.savePickupPlan) {
        val participantId = pathId("participantId")
        val req = body.validated()
        dbQuery {
            Access.requireActiveParticipant(context, participantId)
            val today = s.clock.today(orgTimezone(user))
            // Gün başına tek plan: yeniden seçilince üzerine yazılır.
            PickupPlans.upsert {
                it[PickupPlans.participantId] = participantId
                it[day] = today
                it[who] = req.who.name
                it[personName] = req.personName
                it[relation] = req.relation
                it[setBy] = user.userId
                it[setAt] = s.clock.now()
            }
            PickupPlan.of(listOf(participantId), today).single()
        }
    }

    handle(Api.groupPickupPlans) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context.pickup, groupId)
            PickupPlan.of(Access.visibleChildrenOf(context.pickup, groupId).map { it[Participants.id] }, s.clock.today(orgTimezone(user)))
        }
    }

    // ---------- Uyku ----------

    fun ApiCall<*>.dayOrToday(): LocalDate = queryDate("date") ?: s.clock.today(orgTimezone(user))

    handle(Api.groupSleep) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val children = Access.visibleChildrenOf(context, groupId).map { it[Participants.id] }
            Sleep.records(children, from = dayOrToday(), to = dayOrToday())
        }
    }

    handle(Api.startSleep) {
        val groupId = pathId("groupId")
        val req = body
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val children = Sleep.requireChildrenOf(context, groupId, req.participantIds)
            val now = s.clock.now()
            val at = Sleep.validTime(req.at, now)
            val day = at.toLocalDateTime(TimeZone.of(orgTimezone(user))).date
            val sleeping = Sleep.openRecords(children).keys
            val ids = (children - sleeping).map { child ->
                UUID.randomUUID().also { id ->
                    SleepRecords.insert {
                        it[SleepRecords.id] = id
                        it[participantId] = child
                        it[SleepRecords.day] = day
                        it[startedAt] = at
                        it[recordedBy] = user.userId
                        it[updatedAt] = now
                    }
                }
            }
            Sleep.recordsById(ids)
        }
    }

    handle(Api.endSleep) {
        val groupId = pathId("groupId")
        val req = body
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val children = Sleep.requireChildrenOf(context, groupId, req.participantIds)
            val now = s.clock.now()
            val at = Sleep.validTime(req.at, now)
            val open = Sleep.openRecords(children)
            open.values.forEach { row ->
                ensure(at >= row[SleepRecords.startedAt]) { "Uyanma saati uyuma saatinden önce olamaz" }
                SleepRecords.update({ SleepRecords.id eq row[SleepRecords.id] }) {
                    it[endedAt] = at
                    it[recordedBy] = user.userId
                    it[updatedAt] = now
                }
            }
            Sleep.recordsById(open.values.map { it[SleepRecords.id] })
        }
    }

    handle(Api.updateSleep) {
        val id = pathId("sleepId")
        val req = body
        dbQuery {
            val row = Sleep.requireRecord(context, id)
            val now = s.clock.now()
            val end = req.endedAt
            ensure(req.startedAt <= now && (end == null || end <= now)) { "İleri tarihli saat girilemez" }
            ensure(end == null || end >= req.startedAt) { "Uyanma saati uyuma saatinden önce olamaz" }
            val note = req.note?.trim()?.ifBlank { null }
            ensure(note == null || note.length <= Sleep.MAX_NOTE) { "Not en fazla ${Sleep.MAX_NOTE} karakter olabilir" }
            if (req.endedAt == null && row[SleepRecords.endedAt] != null) {
                ensure(Sleep.openRecords(setOf(row[SleepRecords.participantId])).isEmpty()) { "Çocuğun açık bir uyku kaydı zaten var" }
            }
            SleepRecords.update({ SleepRecords.id eq id }) {
                it[startedAt] = req.startedAt
                it[endedAt] = req.endedAt
                it[SleepRecords.note] = note
                it[day] = req.startedAt.toLocalDateTime(TimeZone.of(orgTimezone(user))).date
                it[recordedBy] = user.userId
                it[updatedAt] = now
            }
            Sleep.recordsById(listOf(id)).single()
        }
    }

    handle(Api.deleteSleep) {
        val id = pathId("sleepId")
        dbQuery {
            Sleep.requireRecord(context, id)
            SleepRecords.deleteWhere { SleepRecords.id eq id }
        }
        OkResponse()
    }

    handle(Api.participantSleep) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            val to = queryDate("to") ?: s.clock.today(orgTimezone(user))
            val from = queryDate("from") ?: LocalDate.fromEpochDays(to.toEpochDays() - 30)
            ensure(from <= to) { "Başlangıç tarihi bitişten sonra olamaz" }
            ensure(to.toEpochDays() - from.toEpochDays() <= Sleep.MAX_RANGE_DAYS) { "En fazla ${Sleep.MAX_RANGE_DAYS} günlük aralık istenebilir" }
            Sleep.records(listOf(participantId), from, to)
        }
    }
}

// =====================================================================================================
// Sağlık kartı
// =====================================================================================================

/** Sağlık kartının okunması, yazılması ve çocuk kaydındaki alerji özetinin üretilmesi. Hepsi `dbQuery` içinden. */
object HealthCard {

    private val PHONE = Regex("^[+0-9 ()-]{7,20}$")

    /** Özette ağır alerjinin arkasına eklenen işaret; özet forma geri gelirse ad bozulmasın diye ayrıştırırken atılır. */
    private const val SEVERE_MARK = " (ağır)"

    /** "Fıstık (ağır), Laktoz" → ["Fıstık", "Laktoz"]; büyük/küçük harf farkıyla tekrar edenler bir kez. */
    fun parseAllergyText(text: String?): List<String> =
        text.orEmpty().split(',').map { it.trim().removeSuffix(SEVERE_MARK.trim()).trim() }
            .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    fun read(participantId: UUID): HealthCardDto {
        val card = HealthCards.selectAll().where { HealthCards.participantId eq participantId }.singleOrNull()
        return HealthCardDto(
            participantId = participantId.toString(),
            bloodType = card?.get(HealthCards.bloodType),
            doctorName = card?.get(HealthCards.doctorName),
            doctorPhone = card?.get(HealthCards.doctorPhone),
            allergies = allergiesOf(participantId),
            conditions = HealthConditions.selectAll().where { HealthConditions.participantId eq participantId }
                .orderBy(HealthConditions.position)
                .map { ChronicConditionDto(it[HealthConditions.name], it[HealthConditions.note]) },
            emergencyContacts = emergencyContacts(participantId),
            updatedAt = card?.get(HealthCards.updatedAt),
            updatedByName = card?.get(HealthCards.updatedBy)?.let { userNames(listOf(it))[it] },
        )
    }

    fun write(participantId: UUID, req: SaveHealthCardRequest, by: UUID, now: Instant) {
        HealthCards.upsert {
            it[HealthCards.participantId] = participantId
            it[bloodType] = req.bloodType
            it[doctorName] = req.doctorName
            it[doctorPhone] = req.doctorPhone
            it[updatedBy] = by
            it[updatedAt] = now
        }
        writeAllergies(participantId, req.allergies)
        HealthConditions.deleteWhere { HealthConditions.participantId eq participantId }
        HealthConditions.batchInsert(req.conditions.withIndex()) { (i, c) ->
            this[HealthConditions.id] = UUID.randomUUID()
            this[HealthConditions.participantId] = participantId
            this[HealthConditions.position] = i
            this[HealthConditions.name] = c.name
            this[HealthConditions.note] = c.note
        }
        EmergencyContacts.deleteWhere { EmergencyContacts.participantId eq participantId }
        EmergencyContacts.batchInsert(req.emergencyContacts.withIndex()) { (i, c) ->
            this[EmergencyContacts.id] = UUID.randomUUID()
            this[EmergencyContacts.participantId] = participantId
            this[EmergencyContacts.position] = i
            this[EmergencyContacts.name] = c.name
            this[EmergencyContacts.relation] = c.relation
            this[EmergencyContacts.phone] = c.phone
        }
    }

    /**
     * Çocuk kaydı formundaki tek satırlık alerji metni (eski alan): virgülle ayrılmış adlar. Adı aynı kalan
     * alerjinin şiddeti ve tepki notu korunur; listeden çıkanlar silinir, yeniler "orta" şiddetle eklenir.
     */
    fun setAllergiesFromText(participantId: UUID, text: String?, by: UUID, now: Instant) {
        val names = parseAllergyText(text)
        ensure(names.size <= SaveHealthCardRequest.MAX_ITEMS) { "En fazla ${SaveHealthCardRequest.MAX_ITEMS} alerji girilebilir" }
        val current = allergiesOf(participantId).associateBy { it.name.lowercase() }
        val merged = names.map { current[it.lowercase()] ?: AllergyDto(it) }
        writeAllergies(participantId, merged)
        HealthCards.upsert(onUpdateExclude = listOf(HealthCards.bloodType, HealthCards.doctorName, HealthCards.doctorPhone)) {
            it[HealthCards.participantId] = participantId
            it[updatedBy] = by
            it[updatedAt] = now
        }
    }

    fun allergyNames(participantId: UUID): Set<String> = allergiesOf(participantId).map { it.name.lowercase() }.toSet()

    /** Çocuk listelerinde gösterilen kısa özet: "Fıstık (ağır), Laktoz". */
    /** Acil durum kişileri, sırasıyla; sağlık kartının geri kalanından bağımsız okunur (servis yalnızca bunları görür). */
    fun emergencyContacts(participantId: UUID): List<EmergencyContactDto> =
        EmergencyContacts.selectAll().where { EmergencyContacts.participantId eq participantId }
            .orderBy(EmergencyContacts.position)
            .map { EmergencyContactDto(it[EmergencyContacts.name], it[EmergencyContacts.relation], it[EmergencyContacts.phone]) }

    fun allergySummaries(participantIds: Collection<UUID>): Map<UUID, String> {
        if (participantIds.isEmpty()) return emptyMap()
        return HealthAllergies.selectAll().where { HealthAllergies.participantId inList participantIds }
            .orderBy(HealthAllergies.position)
            .groupBy({ it[HealthAllergies.participantId] }) {
                val severe = it[HealthAllergies.severity] == AllergySeverity.SEVERE.name
                if (severe) it[HealthAllergies.name] + SEVERE_MARK else it[HealthAllergies.name]
            }
            .mapValues { (_, names) -> names.joinToString(", ") }
    }

    private fun allergiesOf(participantId: UUID): List<AllergyDto> =
        HealthAllergies.selectAll().where { HealthAllergies.participantId eq participantId }
            .orderBy(HealthAllergies.position)
            .map { AllergyDto(it[HealthAllergies.name], AllergySeverity.valueOf(it[HealthAllergies.severity]), it[HealthAllergies.reaction]) }

    private fun writeAllergies(participantId: UUID, allergies: List<AllergyDto>) {
        HealthAllergies.deleteWhere { HealthAllergies.participantId eq participantId }
        HealthAllergies.batchInsert(allergies.withIndex()) { (i, a) ->
            this[HealthAllergies.id] = UUID.randomUUID()
            this[HealthAllergies.participantId] = participantId
            this[HealthAllergies.position] = i
            this[HealthAllergies.name] = a.name
            this[HealthAllergies.severity] = a.severity.name
            this[HealthAllergies.reaction] = a.reaction
        }
    }

    fun validPhone(phone: String, label: String): String {
        val trimmed = phone.trim()
        ensure(PHONE.matches(trimmed)) { "$label için geçerli bir telefon numarası yazın" }
        return trimmed
    }
}

private fun String?.clean(label: String, max: Int = SaveHealthCardRequest.MAX_TEXT): String? {
    val trimmed = this?.trim()?.ifBlank { null } ?: return null
    ensure(trimmed.length <= max) { "$label en fazla $max karakter olabilir" }
    return trimmed
}

private fun String.required(label: String, max: Int = SaveHealthCardRequest.MAX_TEXT): String =
    clean(label, max) ?: badRequest("$label gerekli")

private fun SaveHealthCardRequest.validated(): SaveHealthCardRequest {
    val max = SaveHealthCardRequest.MAX_ITEMS
    ensure(allergies.size <= max && conditions.size <= max) { "En fazla $max alerji ve $max kronik durum girilebilir" }
    ensure(emergencyContacts.size <= SaveHealthCardRequest.MAX_CONTACTS) { "En fazla ${SaveHealthCardRequest.MAX_CONTACTS} acil durum kişisi girilebilir" }
    val blood = bloodType?.trim()?.ifBlank { null }
    ensure(blood == null || blood in SaveHealthCardRequest.BLOOD_TYPES) { "Kan grubu şunlardan biri olmalı: ${SaveHealthCardRequest.BLOOD_TYPES.joinToString()}" }
    val cleanAllergies = allergies.map { AllergyDto(it.name.required("Alerji adı", 100), it.severity, it.reaction.clean("Tepki notu")) }
    ensure(cleanAllergies.map { it.name.lowercase() }.toSet().size == cleanAllergies.size) { "Aynı alerji iki kez yazılmış" }
    return SaveHealthCardRequest(
        bloodType = blood,
        doctorName = doctorName.clean("Doktor adı", 100),
        doctorPhone = doctorPhone?.trim()?.ifBlank { null }?.let { HealthCard.validPhone(it, "Doktor") },
        allergies = cleanAllergies,
        conditions = conditions.map { ChronicConditionDto(it.name.required("Durum adı", 100), it.note.clean("Durum notu")) },
        emergencyContacts = emergencyContacts.map {
            EmergencyContactDto(it.name.required("Acil durum kişisinin adı", 100), it.relation.required("Yakınlık", 50), HealthCard.validPhone(it.phone, "Acil durum kişisi"))
        },
    )
}

// =====================================================================================================
// Teslim alacak kişiler
// =====================================================================================================

object PickupList {

    /** Veliler önce, sonra etkin yetkili kişiler. */
    fun of(participantId: UUID, showPhone: Boolean): List<PickupPersonDto> {
        val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
            .selectAll()
            .where { (Guardianships.participantId eq participantId) and (Users.active eq true) }
            .orderBy(Users.displayName)
            .map {
                PickupPersonDto(
                    id = it[Users.id].toString(), kind = PickupPersonKind.GUARDIAN, name = it[Users.displayName],
                    relation = it[Guardianships.relation], phone = if (showPhone) it[Users.phone] else null,
                )
            }
        val others = PickupPeople.selectAll()
            .where { (PickupPeople.participantId eq participantId) and (PickupPeople.active eq true) }
            .orderBy(PickupPeople.createdAt)
            .map {
                PickupPersonDto(
                    id = it[PickupPeople.id].toString(), kind = PickupPersonKind.AUTHORIZED, name = it[PickupPeople.name],
                    relation = it[PickupPeople.relation], phone = if (showPhone) it[PickupPeople.phone] else null, note = it[PickupPeople.note],
                )
            }
        return guardians + others
    }

    /** Teslimde seçilen kişi: bu çocuğun velisi ya da etkin yetkili kişisi. Değilse 400. */
    fun resolve(participantId: UUID, personId: UUID): PickupPersonDto =
        of(participantId, showPhone = false).firstOrNull { it.id == personId.toString() }
            ?: badRequest("Seçilen kişi bu çocuğu teslim alabilecekler listesinde yok")
}

/** Anne ya da baba seçilince ad ve yakınlık tutulmaz; başka biri için ikisi de isteğe bağlı. */
private fun PickupPlanRequest.validated(): PickupPlanRequest {
    if (who != PickupPlanWho.OTHER) return PickupPlanRequest(who)
    return PickupPlanRequest(
        who = who,
        personName = personName.clean("Ad soyad", PickupPlanRequest.MAX_TEXT),
        relation = relation.clean("Yakınlık", PickupPlanRequest.MAX_TEXT),
    )
}

/** Velinin teslim planları: bir günün planları, çocuk başına en çok bir tane. */
object PickupPlan {
    fun of(participantIds: List<UUID>, day: LocalDate): List<PickupPlanDto> {
        if (participantIds.isEmpty()) return emptyList()
        val rows = PickupPlans.selectAll()
            .where { (PickupPlans.participantId inList participantIds) and (PickupPlans.day eq day) }
            .toList()
        val names = userNames(rows.map { it[PickupPlans.setBy] })
        return rows.map {
            PickupPlanDto(
                participantId = it[PickupPlans.participantId].toString(),
                date = it[PickupPlans.day],
                who = PickupPlanWho.valueOf(it[PickupPlans.who]),
                personName = it[PickupPlans.personName],
                relation = it[PickupPlans.relation],
                setByName = names[it[PickupPlans.setBy]].orEmpty(),
                setAt = it[PickupPlans.setAt],
            )
        }
    }
}

private fun SavePickupPersonRequest.validated() = SavePickupPersonRequest(
    name = name.required("Ad", 100),
    relation = relation.required("Yakınlık", 50),
    phone = phone?.trim()?.ifBlank { null }?.let { HealthCard.validPhone(it, "Yetkili kişi") },
    note = note.clean("Not"),
)

/** Yetkili kişi kaydı ve çocuğu: veli kendi çocuğununkini, sınıf personeli kapsamındakini düzenler. */
private fun requirePickupPerson(context: UserContext, id: UUID): ResultRow {
    val row = PickupPeople.selectAll().where { (PickupPeople.id eq id) and (PickupPeople.active eq true) }.singleOrNull()
        ?: notFound("Kişi bulunamadı")
    Access.requireActiveParticipant(context, row[PickupPeople.participantId])
    return row
}

// =====================================================================================================
// Uyku
// =====================================================================================================

object Sleep {
    const val MAX_NOTE = 300
    const val MAX_RANGE_DAYS = 92

    /** İstenen saat (verilmezse şimdi); ileri tarih olamaz, 24 saatten eski olamaz. */
    fun validTime(at: Instant?, now: Instant): Instant {
        val value = at ?: return now
        ensure(value <= now) { "İleri tarihli saat girilemez" }
        ensure(now.epochSeconds - value.epochSeconds <= 24 * 3600) { "En fazla 24 saat öncesi girilebilir" }
        return value
    }

    /** İstekteki çocuklar bu sınıfın, kişinin görebildiği aktif çocukları olmalı. */
    fun requireChildrenOf(context: UserContext, groupId: UUID, ids: List<String>): Set<UUID> {
        val requested = ids.map { parseUuid(it, "participantIds") }.toSet()
        ensure(requested.isNotEmpty()) { "En az bir çocuk seçin" }
        val visible = Access.visibleChildrenOf(context, groupId).map { it[Participants.id] }.toSet()
        ensure(visible.containsAll(requested)) { "Seçilen çocuklardan biri bu sınıfta değil" }
        return requested
    }

    fun openRecords(children: Collection<UUID>): Map<UUID, ResultRow> =
        if (children.isEmpty()) emptyMap()
        else SleepRecords.selectAll().where { (SleepRecords.participantId inList children) and SleepRecords.endedAt.isNull() }
            .associateBy { it[SleepRecords.participantId] }

    fun requireRecord(context: UserContext, id: UUID): ResultRow {
        val row = SleepRecords.selectAll().where { SleepRecords.id eq id }.singleOrNull() ?: notFound("Uyku kaydı bulunamadı")
        Access.requireActiveParticipant(context, row[SleepRecords.participantId])
        return row
    }

    fun records(children: Collection<UUID>, from: LocalDate, to: LocalDate): List<SleepRecordDto> =
        if (children.isEmpty()) emptyList()
        else toDtos(
            SleepRecords.selectAll()
                .where { (SleepRecords.participantId inList children) and (SleepRecords.day greaterEq from) and (SleepRecords.day lessEq to) }
                .orderBy(SleepRecords.startedAt).toList(),
        )

    fun recordsById(ids: List<UUID>): List<SleepRecordDto> =
        if (ids.isEmpty()) emptyList()
        else toDtos(SleepRecords.selectAll().where { SleepRecords.id inList ids }.orderBy(SleepRecords.startedAt).toList())

    private fun toDtos(rows: List<ResultRow>): List<SleepRecordDto> {
        val children = participantNames(rows.map { it[SleepRecords.participantId] })
        val users = userNames(rows.map { it[SleepRecords.recordedBy] })
        return rows.map {
            val start = it[SleepRecords.startedAt]
            val end = it[SleepRecords.endedAt]
            SleepRecordDto(
                id = it[SleepRecords.id].toString(),
                participantId = it[SleepRecords.participantId].toString(),
                participantName = children[it[SleepRecords.participantId]].orEmpty(),
                date = it[SleepRecords.day],
                startedAt = start,
                endedAt = end,
                minutes = end?.let { e -> ((e.epochSeconds - start.epochSeconds) / 60).toInt() },
                note = it[SleepRecords.note],
                recordedByName = users[it[SleepRecords.recordedBy]].orEmpty(),
            )
        }
    }
}
