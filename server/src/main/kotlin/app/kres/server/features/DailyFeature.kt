package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.core.Access.pickup
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

private val TIME_OF_DAY = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

/** Veli en fazla bu kadar gün sonrası için "gelmeyecek" bildirebilir. */
private const val ABSENCE_HORIZON_DAYS = 60

fun ApiRegistry.dailyFeature(s: Services) {

    fun ApiCall<*>.dayOrToday(): LocalDate = queryDate("date") ?: s.clock.today(orgTimezone(user))

    // ---------- Yoklama ----------

    handle(Api.groupAttendance) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            attendanceFor(Access.visibleChildrenOf(context, groupId), dayOrToday())
        }
    }

    /** "Tüm öğrenciler": yetkili olunan bütün sınıfların çocukları, sınıf sırasıyla. */
    handle(Api.allAttendance) {
        dbQuery {
            val day = dayOrToday()
            attendanceFor(allClassGroups(context).flatMap { Access.visibleChildrenOf(context, it) }, day)
        }
    }

    handle(Api.saveAttendance) {
        val groupId = pathId("groupId")
        val req = body
        dbQuery {
            // Yoklama yalnızca kendi gününde alınır ve düzeltilir; ertesi gün salt okunurdur.
            requireToday(req.date, s.clock.today(orgTimezone(user)))
            val children = AttendanceWriter.write(context, groupId, req.date, req.marks, at = s.clock.now(), notAfter = null).children
            // "Okula ulaştı" bildirimini teslim zinciri gönderir; yoklama yalnızca kaydeder.
            attendanceFor(children, req.date)
        }
    }

    /*
     * Çevrimdışı alınan yoklamalar. Her işlem kendi işleminde uygulanır: biri reddedilse de diğerleri yazılır.
     * Aynı opId ikinci kez gelirse (ör. yanıt cihaza ulaşmadan bağlantı koptu) yeniden uygulanmaz.
     */
    handle(Api.syncAttendance) {
        val req = body
        ensure(req.ops.size in 1..AttendanceSyncRequest.MAX_OPS) { "Tek istekte 1-${AttendanceSyncRequest.MAX_OPS} işlem gönderilebilir" }
        ensure(req.ops.all { it.opId.length in 1..AttendanceWriter.MAX_OP_ID && it.opId.all { c -> c.isLetterOrDigit() || c in "-_" } }) {
            "opId 1-${AttendanceWriter.MAX_OP_ID} karakter; harf, rakam, - ve _ olmalı"
        }
        ensure(req.ops.map { it.opId }.toSet().size == req.ops.size) { "Aynı opId iki kez gönderilmiş" }
        val now = s.clock.now()
        val today = dbQuery { s.clock.today(orgTimezone(user)) }
        req.ops.map { op ->
            val done = dbQuery {
                SyncOps.selectAll().where { (SyncOps.userId eq user.userId) and (SyncOps.opId eq op.opId) }.singleOrNull()
            }
            if (done != null) {
                return@map AttendanceSyncResultDto(op.opId, SyncOpStatus.DUPLICATE, done[SyncOps.conflicts].split(',').filter { it.isNotEmpty() })
            }
            val result = try {
                dbQuery {
                    // Cihaz dün kuyruğa aldıysa ve gece yarısından sonra eşitliyorsa o gün kilitlenmiştir.
                    requireToday(op.date, today)
                    ensure(op.recordedAt <= now + AttendanceWriter.CLOCK_SKEW) { "Cihaz saati ileride; yoklama zamanı geçersiz" }
                    val groupId = parseUuid(op.groupId, "groupId")
                    val skipped = AttendanceWriter.write(context, groupId, op.date, op.marks, at = op.recordedAt, notAfter = op.recordedAt).skipped
                    val status = if (skipped.isEmpty()) SyncOpStatus.APPLIED else SyncOpStatus.PARTIAL
                    AttendanceWriter.remember(user.userId, op.opId, status, skipped, now)
                    AttendanceSyncResultDto(op.opId, status, skipped.map { it.toString() })
                }
            } catch (e: ApiException) {
                // Yetki ya da doğrulama hatası kalıcıdır: kaydedilir, cihaz yeniden denese de aynı yanıtı alır.
                dbQuery { AttendanceWriter.remember(user.userId, op.opId, SyncOpStatus.REJECTED, emptyList(), now) }
                AttendanceSyncResultDto(op.opId, SyncOpStatus.REJECTED, error = e.message, errorCode = e.code)
            }
            result
        }
    }

    handle(Api.reportAbsence) {
        val participantId = pathId("participantId")
        val req = body
        val entry = dbQuery {
            val row = Access.requireActiveParticipant(context, participantId)
            val today = s.clock.today(orgTimezone(user))
            requireNotPastDay(req.date, today) // ileri günler için önceden bildirim serbest
            ensure(req.date.toEpochDays() - today.toEpochDays() <= ABSENCE_HORIZON_DAYS) { "En fazla $ABSENCE_HORIZON_DAYS gün sonrası için bildirim yapılabilir" }
            ensure((req.reason?.length ?: 0) <= 500) { "Açıklama en fazla 500 karakter olabilir" }
            Attendance.upsert {
                it[Attendance.participantId] = participantId
                it[day] = req.date
                it[status] = AttendanceStatus.REPORTED_ABSENT.name
                it[guardianNote] = req.reason?.trim()?.ifBlank { null }
                it[checkInAt] = null
                it[recordedBy] = user.userId
                it[updatedAt] = s.clock.now()
            }
            attendanceFor(listOf(row), req.date).single()
        }
        // Personele bildirim gitmez (kurum tarafının bildirim alanı yok); öğretmen yoklamada veli notunu görür.
        entry
    }

    // ---------- Günlük rapor ----------

    handle(Api.groupReports) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            reportsFor(Access.visibleChildrenOf(context, groupId), dayOrToday())
        }
    }

    handle(Api.saveGroupReports) {
        val groupId = pathId("groupId")
        val req = body
        req.overrides.forEach { validateFields(it.fields) }
        validateFields(req.defaults)
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val today = s.clock.today(orgTimezone(user))
            val children = Access.visibleChildrenOf(context, groupId)
            val ids = children.map { it[Participants.id] }.toSet()
            val present = Attendance.select(Attendance.participantId)
                .where { (Attendance.participantId inList ids) and (Attendance.day eq req.date) and (Attendance.status eq AttendanceStatus.PRESENT.name) }
                .map { it[Attendance.participantId] }.toSet()
            val targets = if (req.onlyPresent) ids intersect present else ids
            val overrides = req.overrides.associate { parseUuid(it.participantId, "participantId") to it.fields }
            ensure(overrides.keys.all { it in ids }) { "Çocuk bu sınıfta değil" }

            val existing = DailyReports.selectAll()
                .where { (DailyReports.participantId inList ids) and (DailyReports.day eq req.date) }
                .associate { it[DailyReports.participantId] to it.toFields() }

            val mergedByChild = (targets + overrides.keys).associateWith { pid ->
                (existing[pid] ?: DailyReportFields())
                    .mergedWith(req.defaults)
                    .mergedWith(overrides[pid] ?: DailyReportFields())
            }
            // Yemek (ne kadar yedi) yalnızca kendi gününde girilir ve değişir; uyku, ruh hâli ve not bu kurala girmez.
            // Uygulama formu değişmeyen yemek değerleriyle birlikte gönderdiği için yalnızca değişiklik reddedilir.
            if (mergedByChild.any { (pid, fields) -> fields.meals() != (existing[pid] ?: DailyReportFields()).meals() }) {
                requireToday(req.date, today)
            }
            mergedByChild.forEach { (pid, fields) ->
                DailyReports.upsert {
                    it[participantId] = pid
                    it[day] = req.date
                    it[breakfast] = fields.breakfast?.name
                    it[lunch] = fields.lunch?.name
                    it[snack] = fields.snack?.name
                    it[napMinutes] = fields.napMinutes
                    it[mood] = fields.mood?.name
                    it[note] = fields.note
                    it[updatedBy] = user.userId
                    it[updatedAt] = s.clock.now()
                }
            }
            reportsFor(children, req.date)
        }
    }

    handle(Api.participantReports) {
        val participantId = pathId("participantId")
        dbQuery {
            val row = Access.requireParticipant(context, participantId)
            val today = s.clock.today(orgTimezone(user))
            val to = queryDate("to") ?: today
            val from = queryDate("from") ?: LocalDate.fromEpochDays(to.toEpochDays() - 30)
            ensure(from <= to) { "Başlangıç tarihi bitişten sonra olamaz" }
            val names = mutableMapOf<UUID, String>()
            DailyReports.selectAll()
                .where { (DailyReports.participantId eq participantId) and (DailyReports.day greaterEq from) and (DailyReports.day lessEq to) }
                .orderBy(DailyReports.day, SortOrder.DESC)
                .toList()
                .also { rows -> names += userNames(rows.map { it[DailyReports.updatedBy] }) }
                .map { it.toReportDto(row.participantName, names) }
        }
    }

    // ---------- İlaç ----------

    handle(Api.participantMedications) {
        val participantId = pathId("participantId")
        dbQuery {
            val row = Access.requireHealthScope(context, participantId)
            medicationsQuery { Medications.participantId eq participantId }.map { it.toMedicationDto(row.participantName) }
        }
    }

    handle(Api.createMedication) {
        val participantId = pathId("participantId")
        val req = body
        ensure(req.name.isNotBlank() && req.dosage.isNotBlank()) { "İlaç adı ve dozu gerekli" }
        ensure(TIME_OF_DAY.matches(req.timeOfDay)) { "Saat SS:DD biçiminde olmalı (ör. 12:30)" }
        ensure(req.startDate <= req.endDate) { "Bitiş tarihi başlangıçtan önce olamaz" }
        val dto = dbQuery {
            val row = Access.requireActiveParticipant(context, participantId)
            Access.requireHealthConsent(user.orgId, participantId, row.participantName)
            val id = UUID.randomUUID()
            Medications.insert {
                it[Medications.id] = id
                it[Medications.participantId] = participantId
                it[name] = req.name.trim()
                it[dosage] = req.dosage.trim()
                it[instructions] = req.instructions?.trim()?.ifBlank { null }
                it[timeOfDay] = req.timeOfDay
                it[startDate] = req.startDate
                it[endDate] = req.endDate
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            RecordAuditLog.write(context, AuditEntity.MEDICATION, id, AuditAction.CREATED, s.clock.now(), participantId, "${req.name.trim()} ${req.dosage.trim()}, ${req.timeOfDay}")
            medicationsQuery { Medications.id eq id }.single().toMedicationDto(row.participantName)
        }
        // Personele bildirim gitmez; öğretmen talimatı günün ilaç listesinde görür.
        dto
    }

    handle(Api.updateMedication) {
        val medicationId = pathId("medicationId")
        val req = body
        ensure(req.dosage.isNotBlank()) { "Doz gerekli" }
        ensure(TIME_OF_DAY.matches(req.timeOfDay)) { "Saat SS:DD biçiminde olmalı (ör. 12:30)" }
        dbQuery {
            val (med, child) = requireOwnMedication(context, medicationId)
            if (med[Medications.cancelledAt] != null) conflict("İptal edilen talimat değiştirilemez; yeni talimat girin", "already_cancelled")
            ensure(req.endDate >= med[Medications.startDate]) { "Bitiş tarihi başlangıçtan önce olamaz" }
            Medications.update({ Medications.id eq medicationId }) {
                it[dosage] = req.dosage.trim()
                it[instructions] = req.instructions?.trim()?.ifBlank { null }
                it[timeOfDay] = req.timeOfDay
                it[endDate] = req.endDate
            }
            RecordAuditLog.write(
                context, AuditEntity.MEDICATION, medicationId, AuditAction.UPDATED, s.clock.now(), child[Participants.id],
                "${med[Medications.dosage]} ${med[Medications.timeOfDay]} → ${req.dosage.trim()} ${req.timeOfDay}, bitiş ${req.endDate}",
            )
            medicationsQuery { Medications.id eq medicationId }.single().toMedicationDto(child.participantName)
        }
    }

    /** Talimat silinmez: iptal edilir; doz listesinden çıkar, verilmiş dozlarla birlikte geçmişte kalır. */
    handle(Api.cancelMedication) {
        val medicationId = pathId("medicationId")
        val reason = RecordAuditLog.cancelReason(body)
        dbQuery {
            val (med, child) = requireOwnMedication(context, medicationId)
            if (med[Medications.cancelledAt] != null) conflict("Bu talimat zaten iptal edilmiş", "already_cancelled")
            val now = s.clock.now()
            Medications.update({ Medications.id eq medicationId }) {
                it[cancelledAt] = now
                it[cancelledBy] = user.userId
                it[cancelReason] = reason
            }
            RecordAuditLog.write(context, AuditEntity.MEDICATION, medicationId, AuditAction.CANCELLED, now, child[Participants.id], reason)
            medicationsQuery { Medications.id eq medicationId }.single().toMedicationDto(child.participantName)
        }
    }

    handle(Api.groupDoses) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val day = dayOrToday()
            val scope = Access.healthScope(context)
            val children = Access.visibleChildrenOf(context, groupId).filter { scope == null || it[Participants.id] in scope }
            dosesFor(children, day)
        }
    }

    handle(Api.recordDose) {
        val medicationId = pathId("medicationId")
        val req = body
        val dose = dbQuery {
            val med = Medications.selectAll().where { Medications.id eq medicationId }.singleOrNull() ?: notFound("İlaç talimatı bulunamadı")
            val child = Access.requireHealthScope(context, med[Medications.participantId]).also(Access::requireActive)
            Access.requireStaffGroup(context, child[Participants.groupId])
            if (med[Medications.cancelledAt] != null) conflict("Bu talimat iptal edilmiş; doz verilemez", "already_cancelled")
            requireToday(req.date, s.clock.today(orgTimezone(user)))
            ensure(req.date >= med[Medications.startDate] && req.date <= med[Medications.endDate]) { "Bu tarih ilacın kullanım aralığında değil" }
            RecordAuditLog.write(
                context, AuditEntity.MEDICATION_DOSE, medicationId, AuditAction.CREATED, s.clock.now(), child[Participants.id],
                "${med[Medications.name]}, ${req.date}",
            )
            MedicationDoses.upsert {
                it[MedicationDoses.medicationId] = medicationId
                it[day] = req.date
                it[givenAt] = s.clock.now()
                it[givenBy] = user.userId
                it[note] = req.note?.trim()?.ifBlank { null }
            }
            dosesFor(listOf(child), req.date).single { it.medication.id == medicationId.toString() }
        }
        val guardians = dbQuery { Access.guardianIdsOf(listOf(UUID.fromString(dose.medication.participantId))) }
        s.notifier.notify(
            guardians, NotificationType.MEDICATION_GIVEN, "İlaç verildi",
            "${dose.medication.participantName}: ${dose.medication.name} ${dose.medication.dosage}, ${dose.givenByName} tarafından verildi",
            mapOf("participantId" to dose.medication.participantId, "date" to req.date.toString()),
        )
        dose
    }

    // ---------- Teslim zinciri ----------

    handle(Api.groupHandovers) {
        val groupId = pathId("groupId")
        dbQuery {
            Access.requireStaffGroup(context.pickup, groupId)
            handoversFor(Access.visibleChildrenOf(context.pickup, groupId).map { it[Participants.id] }, dayOrToday())
        }
    }

    handle(Api.participantHandovers) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context.pickup, participantId)
            handoversFor(listOf(participantId), dayOrToday())
        }
    }

    handle(Api.recordHandover) {
        val participantId = pathId("participantId")
        val req = body
        val pickedUp = req.type == HandoverType.PICKED_UP
        // Teslimde kim aldığı bilinmeli: listeden seçilen kişi, yazılan ad ya da en azından yakınlık (ör. Anne).
        if (pickedUp && req.pickupPersonId == null) {
            ensure(!req.personName.isNullOrBlank() || !req.relation.isNullOrBlank()) { "Teslim alan kişiyi listeden seçin, yakınlığını seçin ya da adını yazın" }
        }
        ensure(pickedUp || req.pickupPersonId == null) { "Teslim alacak kişi yalnızca teslimde seçilir" }
        val dto = dbQuery {
            val child = Access.requireActiveParticipant(context.pickup, participantId)
            Access.requireStaffGroup(context.pickup, child[Participants.groupId])
            // Listeden seçilen kişi (veli ya da yetkili kişi) doğrulanmış sayılır; elle yazılan ad doğrulanmamış.
            val person = req.pickupPersonId?.let { PickupList.resolve(participantId, parseUuid(it, "pickupPersonId")) }
            val today = s.clock.today(orgTimezone(user))
            val id = UUID.randomUUID()
            Handovers.insert {
                it[Handovers.id] = id
                it[Handovers.participantId] = participantId
                it[day] = today
                it[type] = req.type.name
                it[at] = s.clock.now()
                it[personName] = person?.name ?: req.personName?.trim()?.ifBlank { null }
                it[relation] = person?.relation ?: req.relation?.trim()?.ifBlank { null }
                it[note] = req.note?.trim()?.ifBlank { null }
                it[recordedBy] = user.userId
                it[guardianUserId] = person?.takeIf { p -> p.kind == PickupPersonKind.GUARDIAN }?.let { p -> UUID.fromString(p.id) }
                it[pickupPersonId] = person?.takeIf { p -> p.kind == PickupPersonKind.AUTHORIZED }?.let { p -> UUID.fromString(p.id) }
                it[verified] = if (pickedUp) person != null else null
            }
            // Okula ulaşan çocuk yoklamada da "geldi" görünür; öğretmen ikinci kez işaretlemez.
            if (req.type == HandoverType.ARRIVED) {
                val current = Attendance.selectAll().where { (Attendance.participantId eq participantId) and (Attendance.day eq today) }.singleOrNull()
                if (current?.get(Attendance.status) != AttendanceStatus.PRESENT.name) {
                    Attendance.upsert(onUpdateExclude = listOf(Attendance.guardianNote)) {
                        it[Attendance.participantId] = participantId
                        it[day] = today
                        it[status] = AttendanceStatus.PRESENT.name
                        it[checkInAt] = s.clock.now()
                        it[recordedBy] = user.userId
                        it[updatedAt] = s.clock.now()
                    }
                }
            }
            handoversFor(listOf(participantId), today).single { it.id == id.toString() }
        }
        val guardians = dbQuery { Access.guardianIdsOf(listOf(participantId)) }
        val (title, text) = when (req.type) {
            HandoverType.ARRIVED -> "${dto.participantName} okula ulaştı" to "Teslim alan: ${dto.recordedByName}"
            HandoverType.PICKED_UP -> "${dto.participantName} teslim edildi" to
                "Teslim alan: " + (dto.personName?.let { name -> name + (dto.relation?.let { " ($it)" } ?: "") } ?: dto.relation.orEmpty()) +
                (if (dto.verified == false) ". Dikkat: bu kişi teslim alabilecekler listesinde yok." else "")
        }
        s.notifier.notify(guardians, NotificationType.HANDOVER, title, text, mapOf("participantId" to dto.participantId))
        dto
    }

    handle(Api.deleteHandover) {
        val handoverId = pathId("handoverId")
        dbQuery {
            val row = Handovers.selectAll().where { Handovers.id eq handoverId }.singleOrNull() ?: notFound("Teslim kaydı bulunamadı")
            val child = Access.requireParticipant(context.pickup, row[Handovers.participantId])
            Access.requireStaffGroup(context.pickup, child[Participants.groupId])
            Access.requireAuthorOrClassroom(user, row[Handovers.recordedBy])
            requireNotPastDay(row[Handovers.day], s.clock.today(orgTimezone(user)))
            Handovers.deleteWhere { Handovers.id eq handoverId }
        }
        OkResponse()
    }

    // ---------- Veli ana ekranı ----------

    handle(Api.childToday) {
        val participantId = pathId("participantId")
        dbQuery {
            val row = Access.requireParticipant(context, participantId)
            val day = dayOrToday()
            val menu = MenuDays.selectAll().where { (MenuDays.orgId eq user.orgId) and (MenuDays.day eq day) }.singleOrNull()
            // Kapalı modüllerin verisi gönderilmez; uygulama o bölümleri hiç göstermez. Kurumun özelliği ve kişinin
            // modülü birlikte açık olmalı (veli için modül denetimi yok). İlaç ayrıca sağlık kapsamına bağlı.
            fun on(feature: Feature) = context.has(feature) && feature.staffModule?.let { context.has(it) } != false
            val healthAllowed = Access.healthScope(context)?.contains(participantId) != false
            ChildTodayDto(
                participant = participantDtos(listOf(row), s.storage, context).single(),
                date = day,
                attendance = attendanceFor(listOf(row), day).single(),
                report = if (on(Feature.DAILY_REPORT)) reportsFor(listOf(row), day).single().takeIf { it.updatedAt != null } else null,
                handovers = if (on(Feature.HANDOVER)) handoversFor(listOf(participantId), day) else emptyList(),
                medications = if (on(Feature.MEDICATION) && healthAllowed) dosesFor(listOf(row), day) else emptyList(),
                menu = if (on(Feature.MENU)) menu?.toMenuDto() else null,
                latestMedia = if (on(Feature.MEDIA)) mediaPage(s, context, groupId = null, participantId = participantId, cursor = null, limit = 6).items else emptyList(),
                sleep = if (on(Feature.SLEEP)) Sleep.records(listOf(participantId), day, day) else emptyList(),
                pickupPlan = if (on(Feature.HANDOVER)) PickupPlan.of(listOf(participantId), day).singleOrNull() else null,
            )
        }
    }
}

// ---------- Ortak sorgular ----------

/** İlaç talimatı + çocuğu; yalnızca talimatı giren veli ya da müdür / öğretmen (sağlık kapsamında). */
private fun requireOwnMedication(context: UserContext, medicationId: UUID): Pair<ResultRow, ResultRow> {
    val med = Medications.selectAll().where { Medications.id eq medicationId }.singleOrNull() ?: notFound("İlaç talimatı bulunamadı")
    val child = Access.requireHealthScope(context, med[Medications.participantId])
    Access.requireAuthorOrClassroom(context.principal, med[Medications.createdBy])
    return med to child
}

/**
 * "Tüm öğrenciler" listesinin sınıfları (ada göre): öğretmen yalnız atandığı sınıfları görür (ataması yoksa
 * görebildiği hepsini; uygulamanın sınıf seçicisiyle aynı kural), diğer personel görebildiği bütün sınıfları.
 */
private fun allClassGroups(context: UserContext): List<UUID> {
    val user = context.principal
    var ids = Access.groupIds(context)
    if (user.role == Role.TEACHER) {
        val own = Access.assignedGroupIds(user.userId)
        if (own.isNotEmpty()) ids = ids intersect own
    }
    if (ids.isEmpty()) return emptyList()
    return Groups.select(Groups.id).where { (Groups.id inList ids) and (Groups.orgId eq user.orgId) }
        .orderBy(Groups.name).map { it[Groups.id] }
}

fun orgTimezone(user: UserPrincipal): String = Access.organizationTimezone(user.orgId)

fun attendanceFor(children: List<ResultRow>, day: LocalDate): List<AttendanceEntryDto> {
    val ids = children.map { it[Participants.id] }
    val rows = Attendance.selectAll().where { (Attendance.participantId inList ids) and (Attendance.day eq day) }
        .associateBy { it[Attendance.participantId] }
    return children.map { child ->
        val a = rows[child[Participants.id]]
        AttendanceEntryDto(
            participantId = child[Participants.id].toString(),
            participantName = child.participantName,
            date = day,
            status = a?.let { AttendanceStatus.valueOf(it[Attendance.status]) } ?: AttendanceStatus.UNKNOWN,
            checkInAt = a?.get(Attendance.checkInAt),
            note = a?.get(Attendance.note),
            guardianNote = a?.get(Attendance.guardianNote),
            groupId = child[Participants.groupId].toString(),
        )
    }
}

private fun ResultRow.toFields() = DailyReportFields(
    breakfast = this[DailyReports.breakfast]?.let { MealAmount.valueOf(it) },
    lunch = this[DailyReports.lunch]?.let { MealAmount.valueOf(it) },
    snack = this[DailyReports.snack]?.let { MealAmount.valueOf(it) },
    napMinutes = this[DailyReports.napMinutes],
    mood = this[DailyReports.mood]?.let { Mood.valueOf(it) },
    note = this[DailyReports.note],
)

/** Kahvaltı, öğle ve ikindi: geçmiş gün kilidine giren alanlar. */
private fun DailyReportFields.meals() = Triple(breakfast, lunch, snack)

/** Yalnızca dolu alanları üzerine yazar: toplu girişte boş bırakılan alan önceki değeri silmez. */
private fun DailyReportFields.mergedWith(other: DailyReportFields) = DailyReportFields(
    breakfast = other.breakfast ?: breakfast,
    lunch = other.lunch ?: lunch,
    snack = other.snack ?: snack,
    napMinutes = other.napMinutes ?: napMinutes,
    mood = other.mood ?: mood,
    note = other.note?.trim()?.ifBlank { null } ?: note,
)

private fun validateFields(f: DailyReportFields) {
    f.napMinutes?.let { ensure(it in 0..300) { "Uyku süresi 0-300 dakika arasında olmalı" } }
    f.note?.let { ensure(it.length <= 1000) { "Not en fazla 1000 karakter olabilir" } }
}

private fun ResultRow.toReportDto(name: String, users: Map<UUID, String>) = DailyReportDto(
    participantId = this[DailyReports.participantId].toString(),
    participantName = name,
    date = this[DailyReports.day],
    fields = toFields(),
    updatedAt = this[DailyReports.updatedAt],
    updatedBy = this[DailyReports.updatedBy]?.let { users[it] },
)

fun reportsFor(children: List<ResultRow>, day: LocalDate): List<DailyReportDto> {
    val ids = children.map { it[Participants.id] }
    val rows = DailyReports.selectAll().where { (DailyReports.participantId inList ids) and (DailyReports.day eq day) }
        .associateBy { it[DailyReports.participantId] }
    val users = userNames(rows.values.map { it[DailyReports.updatedBy] })
    return children.map { child ->
        rows[child[Participants.id]]?.toReportDto(child.participantName, users)
            ?: DailyReportDto(child[Participants.id].toString(), child.participantName, day, DailyReportFields())
    }
}

private fun medicationsQuery(where: SqlExpressionBuilder.() -> Op<Boolean>) =
    Medications.join(Users, JoinType.INNER, Medications.createdBy, Users.id)
        .selectAll().where(where).orderBy(Medications.timeOfDay)

private fun ResultRow.toMedicationDto(participantName: String) = MedicationDto(
    id = this[Medications.id].toString(),
    participantId = this[Medications.participantId].toString(),
    participantName = participantName,
    name = this[Medications.name],
    dosage = this[Medications.dosage],
    instructions = this[Medications.instructions],
    timeOfDay = this[Medications.timeOfDay],
    startDate = this[Medications.startDate],
    endDate = this[Medications.endDate],
    createdByName = this[Users.displayName],
    cancelledAt = this[Medications.cancelledAt],
    cancelledByName = this[Medications.cancelledBy]?.let { userNames(listOf(it))[it] },
    cancelReason = this[Medications.cancelReason],
)

fun dosesFor(children: List<ResultRow>, day: LocalDate): List<MedicationDoseDto> {
    val names = children.associate { it[Participants.id] to it.participantName }
    if (names.isEmpty()) return emptyList()
    val meds = medicationsQuery {
        (Medications.participantId inList names.keys) and (Medications.startDate lessEq day) and (Medications.endDate greaterEq day) and
            Medications.cancelledAt.isNull()
    }.map { it.toMedicationDto(names.getValue(it[Medications.participantId])) }
    if (meds.isEmpty()) return emptyList()
    val doses = MedicationDoses.selectAll()
        .where { (MedicationDoses.medicationId inList meds.map { UUID.fromString(it.id) }) and (MedicationDoses.day eq day) }
        .associateBy { it[MedicationDoses.medicationId].toString() }
    val givers = userNames(doses.values.map { it[MedicationDoses.givenBy] })
    return meds.map { m ->
        val d = doses[m.id]
        MedicationDoseDto(m, day, d?.get(MedicationDoses.givenAt), d?.let { givers[it[MedicationDoses.givenBy]] }, d?.get(MedicationDoses.note))
    }
}

fun handoversFor(participantIds: List<UUID>, day: LocalDate): List<HandoverDto> {
    if (participantIds.isEmpty()) return emptyList()
    val rows = Handovers.selectAll()
        .where { (Handovers.participantId inList participantIds) and (Handovers.day eq day) }
        .orderBy(Handovers.at).toList()
    val children = participantNames(rows.map { it[Handovers.participantId] })
    val users = userNames(rows.map { it[Handovers.recordedBy] })
    return rows.map {
        HandoverDto(
            id = it[Handovers.id].toString(),
            participantId = it[Handovers.participantId].toString(),
            participantName = children[it[Handovers.participantId]].orEmpty(),
            type = HandoverType.valueOf(it[Handovers.type]),
            at = it[Handovers.at],
            personName = it[Handovers.personName],
            relation = it[Handovers.relation],
            recordedByName = users[it[Handovers.recordedBy]].orEmpty(),
            note = it[Handovers.note],
            verified = it[Handovers.verified],
        )
    }
}

fun ResultRow.toMenuDto() = MenuDayDto(this[MenuDays.day], this[MenuDays.breakfast], this[MenuDays.lunch], this[MenuDays.snack])

/** Yoklama işaretlerinin tek yazım yolu: çevrimiçi kayıt ve çevrimdışı eşitleme bunu kullanır. */
private object AttendanceWriter {
    const val MAX_OP_ID = 100
    /** Cihaz saatinin sunucudan ileride olabileceği pay. */
    val CLOCK_SKEW = 5.minutes

    data class Result(val children: List<ResultRow>, val skipped: List<UUID>)

    /**
     * [at]: kaydın zamanı (çevrimdışında cihazdaki an). [notAfter] verilirse sunucudaki kayıt o andan sonra
     * değişmişse o çocuğun işareti yazılmaz ve [Result.skipped] içinde döner (sonra yapılan değişiklik ezilmez).
     */
    fun write(ctx: UserContext, groupId: UUID, date: LocalDate, marks: List<AttendanceMark>, at: Instant, notAfter: Instant?): Result {
        Access.requireStaffGroup(ctx, groupId)
        val children = Access.visibleChildrenOf(ctx, groupId)
        val inGroup = children.map { it[Participants.id] }.toSet()
        val previous = Attendance.selectAll()
            .where { (Attendance.participantId inList inGroup) and (Attendance.day eq date) }
            .associate { it[Attendance.participantId] to it }
        val skipped = mutableListOf<UUID>()
        marks.forEach { mark ->
            val pid = parseUuid(mark.participantId, "participantId")
            ensure(pid in inGroup) { "Çocuk bu sınıfta değil" }
            val before = previous[pid]
            if (notAfter != null && before != null && before[Attendance.updatedAt] > notAfter) {
                skipped += pid
                return@forEach
            }
            val previousStatus = before?.get(Attendance.status)
            if (previousStatus != null && previousStatus != mark.status.name) {
                // İlk kayıt satırın kendisinde (kim, ne zaman) durur; sonradan yapılan değişiklik işlem kaydına yazılır.
                val from = AttendanceStatus.valueOf(previousStatus).title
                RecordAuditLog.write(ctx, AuditEntity.ATTENDANCE, pid, AuditAction.UPDATED, at, pid, "$date: $from → ${mark.status.title}")
            }
            Attendance.upsert(onUpdateExclude = listOf(Attendance.guardianNote)) {
                it[participantId] = pid
                it[day] = date
                it[status] = mark.status.name
                it[checkInAt] = if (mark.status == AttendanceStatus.PRESENT) (before?.get(Attendance.checkInAt) ?: at) else null
                it[note] = mark.note
                it[recordedBy] = ctx.principal.userId
                it[updatedAt] = at
            }
        }
        return Result(children, skipped)
    }

    fun remember(userId: UUID, opId: String, status: SyncOpStatus, conflicts: List<UUID>, now: Instant) {
        SyncOps.insert {
            it[SyncOps.userId] = userId
            it[SyncOps.opId] = opId
            it[SyncOps.status] = status.name
            it[SyncOps.conflicts] = conflicts.joinToString(",")
            it[appliedAt] = now
        }
    }
}
