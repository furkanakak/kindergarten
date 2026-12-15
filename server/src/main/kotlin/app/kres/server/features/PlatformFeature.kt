package app.kres.server.features

import app.kres.server.auth.LoginThrottle
import app.kres.server.auth.Passwords
import app.kres.server.auth.PlatformPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.api.PlatformApi
import app.kres.shared.model.*
import io.ktor.server.request.userAgent
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greaterEq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import java.util.UUID
import kotlin.time.Duration.Companion.days

/** Platform ekibinin "bugün"ü (ödeme dönemi, deneme süresi). */
private val PLATFORM_TIMEZONE = PlatformBilling.TZ
private val PLAN_CODE = Regex("^[a-z0-9-]{2,32}$")

/**
 * Platform Yönetimi. Buradaki hiçbir işleyici çocuk, veli, fotoğraf, rapor, sağlık ya da mesaj verisi okumaz;
 * kurum hakkında yalnızca ticari durum, sayılar ve kurum personelinin hesap bilgisi kullanılır.
 * Her değişiklik [audit] ile değişiklik kaydına yazılır.
 */
fun ApiRegistry.platformFeature(s: Services) {

    fun today(): LocalDate = s.clock.now().toLocalDateTime(PLATFORM_TIMEZONE).date

    // ---------- Oturum ----------

    handle(PlatformApi.login) {
        val email = body.email.trim().lowercase()
        val agent = call.request.userAgent()
        val throttleKey = LoginThrottle.platformKey(email)
        s.loginThrottle.ensureAllowed(throttleKey)
        dbQuery {
            val row = PlatformUsers.selectAll().where { (PlatformUsers.email.lowerCase() eq email) and (PlatformUsers.active eq true) }.singleOrNull()
            if (!Passwords.verifyOrBurn(body.password, row?.get(PlatformUsers.passwordHash))) {
                s.loginThrottle.failed(throttleKey)
                unauthorized("E-posta ya da şifre hatalı")
            }
            s.loginThrottle.succeeded(throttleKey)
            row!!
            val role = PlatformRole.valueOf(row[PlatformUsers.role])
            val issued = Sessions.open(s, { sid -> PlatformPrincipal(row[PlatformUsers.id], role, sid) }, agent)
            PlatformUsers.update({ PlatformUsers.id eq row[PlatformUsers.id] }) { it[lastLoginAt] = s.clock.now() }
            PlatformAuthResponse(issued.token, issued.expiresAt, row.toPlatformUserDto())
        }
    }

    handle(PlatformApi.logout) {
        dbQuery { Sessions.revoke(platform.principal.sessionId, s.clock.now()) }
        OkResponse()
    }

    handle(PlatformApi.me) {
        dbQuery { PlatformUsers.selectAll().where { PlatformUsers.id eq platform.principal.userId }.single().toPlatformUserDto() }
    }

    // ---------- Kurumlar ----------

    handle(PlatformApi.organizations) {
        val status = query("status")?.let { v -> OrganizationStatus.entries.firstOrNull { it.name == v } ?: badRequest("Bilinmeyen durum: $v") }
        dbQuery {
            val rows = Organizations.selectAll()
                .where { if (status != null) Organizations.status eq status.name else Op.TRUE }
                .orderBy(Organizations.name).toList()
            PlatformBilling.ensurePeriods(s.clock.now(), rows.map { it[Organizations.id] })
            platformOrganizationDtos(rows, s.clock.now(), today())
        }
    }

    handle(PlatformApi.organization) {
        val orgId = pathId("organizationId")
        dbQuery {
            PlatformBilling.ensurePeriods(s.clock.now(), listOf(orgId))
            organizationDetail(orgId, s.clock.now(), today())
        }
    }

    handle(PlatformApi.createOrganization) {
        val req = body
        val email = req.adminEmail.trim().lowercase()
        ensure(req.name.isNotBlank()) { "Kurum adı gerekli" }
        ensure(req.adminName.isNotBlank()) { "Yöneticinin adı gerekli" }
        ensure(EMAIL.matches(email)) { "Yönetici için geçerli bir e-posta yazın" }
        ensure(req.trialDays in 0..90) { "Deneme süresi 0-90 gün olmalı" }
        ensure(runCatching { TimeZone.of(req.timezone) }.isSuccess) { "Geçersiz saat dilimi" }
        dbQuery {
            val planId = req.planId?.let { requirePlan(parseUuid(it, "planId")) }
            if (AccountStore.emailTaken(email)) conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
            val orgId = UUID.randomUUID()
            val now = s.clock.now()
            Organizations.insert {
                it[id] = orgId
                it[name] = req.name.trim()
                it[kind] = "kindergarten"
                it[timezone] = req.timezone
                it[city] = req.city?.trim()?.ifBlank { null }
                it[createdAt] = now
                it[status] = if (req.trialDays > 0) OrganizationStatus.TRIAL.name else OrganizationStatus.ACTIVE.name
                it[Organizations.planId] = planId
                it[trialEndsAt] = if (req.trialDays > 0) today().plus(DatePeriod(days = req.trialDays)) else null
                it[billingPeriod] = req.billingPeriod.name
                it[billingStartsOn] = PlatformBilling.startFor(if (req.trialDays > 0) today().plus(DatePeriod(days = req.trialDays)) else null, today())
            }
            // Varsayılan modüller: paketin modülleri (paket yoksa hepsi).
            val defaults = planId?.let { Policy.planFeatures(it) } ?: Feature.entries.toSet()
            OrganizationFeatures.batchInsert(defaults) { f ->
                this[OrganizationFeatures.orgId] = orgId
                this[OrganizationFeatures.feature] = f.name
            }
            val adminId = insertInstitutionAdmin(s, orgId, req.adminName, email)
            // Şifre belirleme linki yalnızca yöneticinin e-postasına gider; platform ekibi linki görmez.
            val mail = PasswordLinks.mailToOwner(s, adminId, PasswordTokenPurpose.SETUP, createdByPlatform = platform.principal.userId)
            audit(s, platform, "organization.create", orgId, "Kurum açıldı: ${req.name.trim()} (${req.billingPeriod.title.lowercase()} ücretlendirme); şifre belirleme linki yöneticinin e-postasına gönderildi")
            PlatformBilling.ensurePeriods(now, listOf(orgId))
            val org = platformOrganizationDtos(Organizations.selectAll().where { Organizations.id eq orgId }.toList(), now, today()).single()
            CreateOrganizationResponse(org, mail)
        }
    }

    handle(PlatformApi.updateOrganization) {
        val orgId = pathId("organizationId")
        val req = body
        ensure(req.name.isNotBlank()) { "Kurum adı gerekli" }
        val role = platform.principal.role
        dbQuery {
            val before = Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull() ?: notFound("Kurum bulunamadı")
            val planId = req.planId?.let { requirePlan(parseUuid(it, "planId")) }
            // Kapatma ve geri açma kendi uç noktalarındadır: bekleme süresi ve silme tarihi orada yönetilir.
            val wasClosed = before[Organizations.status] == OrganizationStatus.CANCELLED.name
            if (req.status == OrganizationStatus.CANCELLED && !wasClosed) badRequest("Kurumu kapatmak için \"Kurumu kapat\" işlemini kullanın", "use_close")
            if (wasClosed && req.status != OrganizationStatus.CANCELLED) badRequest("Kapatılan kurumu açmak için \"Geri aç\" işlemini kullanın", "use_reopen")
            val changes = buildList {
                if (before[Organizations.name] != req.name.trim()) add("ad")
                if (before[Organizations.city] != req.city?.trim()?.ifBlank { null }) add("şehir")
                if (before[Organizations.status] != req.status.name) add("durum: ${OrganizationStatus.valueOf(before[Organizations.status]).title} → ${req.status.title}")
                if (before[Organizations.planId] != planId) add("paket")
                if (before[Organizations.trialEndsAt] != req.trialEndsAt) add("deneme bitişi: ${req.trialEndsAt ?: "-"}")
                if (before[Organizations.paidUntil] != req.paidUntil) add("abonelik bitişi: ${req.paidUntil ?: "-"}")
                val period = req.billingPeriod
                if (period != null && before[Organizations.billingPeriod] != period.name) {
                    add("ücretlendirme: ${BillingPeriod.valueOf(before[Organizations.billingPeriod]).title} → ${period.title}")
                }
            }
            // Görev ayrımı: kurum bilgisi ve durumunu destek, ticari tarihleri ve paketi finans değiştirir.
            val touchesAccount = changes.any { it == "ad" || it == "şehir" || it.startsWith("durum") }
            val touchesBilling = changes.any { it == "paket" || it.startsWith("deneme") || it.startsWith("abonelik") || it.startsWith("ücretlendirme") }
            if (touchesAccount && role == PlatformRole.FINANCE) forbidden("Kurum bilgisi ve durumu destek ekibindedir")
            if (touchesBilling && role == PlatformRole.SUPPORT) forbidden("Paket ve abonelik tarihleri finans ekibindedir")

            Organizations.update({ Organizations.id eq orgId }) {
                it[name] = req.name.trim()
                it[city] = req.city?.trim()?.ifBlank { null }
                it[status] = req.status.name
                it[Organizations.planId] = planId
                it[trialEndsAt] = req.trialEndsAt
                it[paidUntil] = req.paidUntil
            }
            val now = s.clock.now()
            if (before[Organizations.trialEndsAt] != req.trialEndsAt) PlatformBilling.trialChanged(orgId, req.trialEndsAt, now)
            req.billingPeriod?.let { PlatformBilling.changePeriod(orgId, it, now) }
            if (before[Organizations.planId] != planId) {
                PlatformBilling.planChanged(orgId, planId?.let { p -> Plans.select(Plans.monthlyPriceKurus).where { Plans.id eq p }.single()[Plans.monthlyPriceKurus] }, now)
            }
            PlatformBilling.ensurePeriods(now, listOf(orgId))
            val closing = req.status == OrganizationStatus.SUSPENDED || req.status == OrganizationStatus.CANCELLED
            if (closing && before[Organizations.status] != req.status.name) Sessions.revokeAllForOrganization(orgId, s.clock.now())
            if (changes.isNotEmpty()) {
                val action = when (req.status.name) {
                    before[Organizations.status] -> "organization.update"
                    OrganizationStatus.SUSPENDED.name -> "organization.suspend"
                    else -> "organization.status"
                }
                audit(s, platform, action, orgId, "Kurum güncellendi (${changes.joinToString()})")
            }
            platformOrganizationDtos(Organizations.selectAll().where { Organizations.id eq orgId }.toList(), s.clock.now(), today()).single()
        }
    }

    handle(PlatformApi.updateFeatureOverrides) {
        val orgId = pathId("organizationId")
        val overrides = body.overrides.associate { it.feature to it.enabled }
        dbQuery {
            requireOrganization(orgId)
            OrganizationFeatureOverrides.deleteWhere { OrganizationFeatureOverrides.orgId eq orgId }
            val explicit = overrides.filterValues { it != null }.mapValues { it.value!! }
            OrganizationFeatureOverrides.batchInsert(explicit.entries) { (feature, enabled) ->
                this[OrganizationFeatureOverrides.orgId] = orgId
                this[OrganizationFeatureOverrides.feature] = feature.name
                this[OrganizationFeatureOverrides.enabled] = enabled
            }
            // Kuruma özel açılan modül hemen çalışsın; kurum yöneticisi isterse kendi ayarından kapatır.
            val opened = explicit.filterValues { it }.keys
            OrganizationFeatures.batchInsert(opened, ignore = true) { f ->
                this[OrganizationFeatures.orgId] = orgId
                this[OrganizationFeatures.feature] = f.name
            }
            val summary = explicit.entries.joinToString { (f, on) -> "${f.title}: ${if (on) "açık" else "kapalı"}" }.ifBlank { "paket varsayılanına dönüldü" }
            audit(s, platform, "organization.features", orgId, "Kuruma özel modüller: $summary")
            organizationDetail(orgId, s.clock.now(), today())
        }
    }

    handle(PlatformApi.organizationBranding) {
        val orgId = pathId("organizationId")
        dbQuery {
            Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull()?.let { Branding.toDto(it, s.storage) }
                ?: notFound("Kurum bulunamadı")
        }
    }

    handle(PlatformApi.updateBranding) {
        val orgId = pathId("organizationId")
        dbQuery {
            requireOrganization(orgId)
            val dto = Branding.update(s, orgId, body)
            audit(s, platform, "organization.branding", orgId, "Marka: ${dto.displayName}, kısa ad ${dto.slug ?: "-"}")
            dto
        }
    }

    handle(PlatformApi.updateLogo) {
        val orgId = pathId("organizationId")
        dbQuery { requireOrganization(orgId) }
        val dto = Branding.replaceLogo(s, orgId, body.dataBase64)
        dbQuery { audit(s, platform, "organization.logo", orgId, if (body.dataBase64 == null) "Logo kaldırıldı" else "Logo değiştirildi") }
        dto
    }

    handle(PlatformApi.platformLanguages) { dbQuery { TextPacks.languages(includeDisabled = true) } }

    handle(PlatformApi.createLanguage) {
        dbQuery {
            val dto = TextPacks.create(body, s.clock.now())
            audit(s, platform, "language.create", null, "Dil eklendi: ${dto.name} (${dto.code})")
            dto
        }
    }

    handle(PlatformApi.updateLanguage) {
        val locale = pathString("locale")
        dbQuery {
            val dto = TextPacks.updateLanguage(locale, body, s.clock.now())
            audit(s, platform, "language.update", null, "${dto.name} (${dto.code}): ${if (dto.enabled) "açık" else "kapalı"}")
            dto
        }
    }

    handle(PlatformApi.texts) { dbQuery { TextPacks.entries(pathString("locale")) } }

    handle(PlatformApi.updateTexts) {
        val locale = pathString("locale")
        dbQuery {
            val (dto, count) = TextPacks.update(locale, body.changes, platform.principal.userId, s.clock.now())
            audit(s, platform, "texts.publish", null, "$locale dil paketi sürüm ${dto.version}: $count metin")
            dto
        }
    }

    handle(PlatformApi.addNote) {
        val orgId = pathId("organizationId")
        val text = body.body.trim()
        ensure(text.isNotBlank() && text.length <= 2000) { "Not 1-2000 karakter olmalı" }
        dbQuery {
            requireOrganization(orgId)
            val id = UUID.randomUUID()
            OrganizationNotes.insert {
                it[OrganizationNotes.id] = id
                it[OrganizationNotes.orgId] = orgId
                it[OrganizationNotes.body] = text
                it[authorId] = platform.principal.userId
                it[createdAt] = s.clock.now()
            }
            audit(s, platform, "organization.note", orgId, "Not eklendi")
            OrganizationNoteDto(id.toString(), text, platform.displayName, s.clock.now())
        }
    }

    // ---------- Destek ----------

    handle(PlatformApi.createInstitutionAdmin) {
        val orgId = pathId("organizationId")
        val req = body
        val email = req.email.trim().lowercase()
        ensure(req.displayName.isNotBlank()) { "Ad gerekli" }
        ensure(EMAIL.matches(email)) { "Geçerli bir e-posta yazın" }
        dbQuery {
            requireOrganization(orgId)
            if (AccountStore.emailTaken(email)) conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
            val id = insertInstitutionAdmin(s, orgId, req.displayName, email)
            // Şifre belirleme linki yalnızca verilen adrese e-postayla gider; platform ekibi linki görmez.
            val mail = PasswordLinks.mailToOwner(s, id, PasswordTokenPurpose.SETUP, createdByPlatform = platform.principal.userId)
            audit(s, platform, "support.admin_create", orgId, "Kurum yöneticisi hesabı açıldı; şifre belirleme linki kendi e-postasına gönderildi")
            InstitutionAdminResponse(institutionAdmins(orgId).single { it.id == id.toString() }, mail)
        }
    }

    // ---------- Kurum personeli ve yetkileri ----------
    // Kurum içi izin gerekmez; kurallar (son yönetici, rol / izin) Kurum Paneli ile aynı: StaffAccess.

    handle(PlatformApi.organizationStaff) {
        val orgId = pathId("organizationId")
        dbQuery {
            requireOrganization(orgId)
            platformStaffDtos(Users.selectAll().where { (Users.orgId eq orgId) and (Users.role neq Role.GUARDIAN.name) }.orderBy(Users.displayName).toList())
        }
    }

    handle(PlatformApi.organizationStaffLog) {
        val orgId = pathId("organizationId")
        dbQuery {
            requireOrganization(orgId)
            StaffAccess.history(orgId, AccessViewer.PLATFORM)
        }
    }

    handle(PlatformApi.deactivateStaff) {
        val orgId = pathId("organizationId")
        val userId = pathId("userId")
        val reason = StaffAccess.validReason(body.reason)
        dbQuery {
            requireOrganization(orgId)
            StaffAccess.deactivate(s, orgId, userId, platformActor(platform), reason)
            val member = platformStaffDtos(Users.selectAll().where { Users.id eq userId }.toList()).single()
            audit(s, platform, "staff.deactivate", orgId, "Personel sistemden çıkarıldı: ${member.displayName} (${member.role.title})" + (reason?.let { " — $it" } ?: ""))
            member
        }
    }

    handle(PlatformApi.reactivateStaff) {
        val orgId = pathId("organizationId")
        val userId = pathId("userId")
        val reason = StaffAccess.validReason(body.reason)
        dbQuery {
            requireOrganization(orgId)
            StaffAccess.reactivate(s, orgId, userId, platformActor(platform), reason)
            val member = platformStaffDtos(Users.selectAll().where { Users.id eq userId }.toList()).single()
            audit(s, platform, "staff.reactivate", orgId, "Personelin hesabı geri açıldı: ${member.displayName} (${member.role.title})" + (reason?.let { " — $it" } ?: ""))
            member
        }
    }

    handle(PlatformApi.updateStaffAccess) {
        val orgId = pathId("organizationId")
        val userId = pathId("userId")
        val req = body
        val reason = StaffAccess.validReason(req.reason)
        dbQuery {
            requireOrganization(orgId)
            val before = platformStaffDtos(listOf(StaffAccess.requireManageable(platformActor(platform), orgId, userId))).single()
            StaffAccess.changeAccess(s, orgId, userId, platformActor(platform), req.role, req.permissions.toSet(), reason)
            val after = platformStaffDtos(Users.selectAll().where { Users.id eq userId }.toList()).single()
            val changes = buildList {
                if (before.role != after.role) add("rol: ${before.role.title} → ${after.role.title}")
                (after.grantedPermissions - before.grantedPermissions.toSet()).forEach { add("+${it.title}") }
                (before.grantedPermissions - after.grantedPermissions.toSet()).forEach { add("-${it.title}") }
            }
            if (changes.isNotEmpty()) {
                audit(s, platform, "staff.access", orgId, "Personel yetkisi değişti: ${after.displayName} (${changes.joinToString()})" + (reason?.let { " — $it" } ?: ""))
            }
            after
        }
    }

    handle(PlatformApi.startPasswordReset) {
        val orgId = pathId("organizationId")
        val email = body.email.trim().lowercase()
        dbQuery {
            requireOrganization(orgId)
            // Veli hesapları kapsam dışı: platform ekibi velilerin hesabına dokunmaz.
            val user = Users.selectAll().where {
                (Users.orgId eq orgId) and (Users.email.lowerCase() eq email) and (Users.role neq Role.GUARDIAN.name) and (Users.active eq true)
            }.singleOrNull() ?: notFound("Bu kurumda bu e-postayla aktif bir personel hesabı yok")
            // KVKK: link yalnızca hesap sahibinin kendi e-postasına gider, yanıtta dönmez. Platform ekibi bir kurum
            // yöneticisinin hesabını devralıp çocuk verisini göremez. Başka kurumda da üyeliği olan hesaba dokunulmaz.
            val mail = PasswordLinks.mailToOwner(s, user[Users.id], PasswordTokenPurpose.RESET, createdByPlatform = platform.principal.userId)
            audit(s, platform, "support.password_reset", orgId, "Personelin şifre sıfırlama linki kendi e-postasına gönderildi (${Role.valueOf(user[Users.role]).title})")
            mail
        }
    }

    // ---------- Paketler ----------

    handle(PlatformApi.plans) { dbQuery { planDtos(Plans.selectAll().orderBy(Plans.monthlyPriceKurus).toList()) } }

    handle(PlatformApi.createPlan) {
        val req = body.validated()
        dbQuery {
            if (!Plans.selectAll().where { Plans.code eq req.code }.empty()) conflict("Bu kodla bir paket var", "plan_code_taken")
            val id = UUID.randomUUID()
            Plans.insert {
                it[Plans.id] = id
                it[code] = req.code
                it[name] = req.name
                it[monthlyPriceKurus] = req.monthlyPriceKurus
                it[maxParticipants] = req.maxParticipants
                it[active] = req.active
                it[createdAt] = s.clock.now()
            }
            writePlanFeatures(id, req.features)
            audit(s, platform, "plan.create", null, "Paket oluşturuldu: ${req.name}")
            planDtos(Plans.selectAll().where { Plans.id eq id }.toList()).single()
        }
    }

    handle(PlatformApi.updatePlan) {
        val id = pathId("planId")
        val req = body.validated()
        dbQuery {
            requirePlan(id)
            if (!Plans.selectAll().where { (Plans.code eq req.code) and (Plans.id neq id) }.empty()) conflict("Bu kodla başka bir paket var", "plan_code_taken")
            Plans.update({ Plans.id eq id }) {
                it[code] = req.code
                it[name] = req.name
                it[monthlyPriceKurus] = req.monthlyPriceKurus
                it[maxParticipants] = req.maxParticipants
                it[active] = req.active
            }
            writePlanFeatures(id, req.features)
            audit(s, platform, "plan.update", null, "Paket güncellendi: ${req.name}")
            planDtos(Plans.selectAll().where { Plans.id eq id }.toList()).single()
        }
    }

    // ---------- Duyurular ----------

    handle(PlatformApi.announcements) {
        dbQuery {
            val rows = PlatformAnnouncements.selectAll().orderBy(PlatformAnnouncements.publishedAt, SortOrder.DESC).limit(200).toList()
            val orgs = organizationNames(rows.mapNotNull { it[PlatformAnnouncements.orgId] })
            val authors = platformUserNames(rows.map { it[PlatformAnnouncements.authorId] })
            rows.map { it.toAnnouncementDto(orgs, authors) }
        }
    }

    handle(PlatformApi.createAnnouncement) {
        val req = body
        ensure(req.title.isNotBlank() && req.body.isNotBlank()) { "Başlık ve metin gerekli" }
        dbQuery {
            val orgId = req.organizationId?.let { requireOrganization(parseUuid(it, "organizationId")) }
            val id = UUID.randomUUID()
            PlatformAnnouncements.insert {
                it[PlatformAnnouncements.id] = id
                it[title] = req.title.trim()
                it[body] = req.body.trim()
                it[PlatformAnnouncements.orgId] = orgId
                it[authorId] = platform.principal.userId
                it[publishedAt] = s.clock.now()
            }
            audit(s, platform, "announcement.create", orgId, "Duyuru: ${req.title.trim()}")
            // Kuruma bildirim gitmez: kurum tarafının bildirim alanı yok (platform kurumla uygulama içi mesajlaşmayla konuşur).
            val row = PlatformAnnouncements.selectAll().where { PlatformAnnouncements.id eq id }.single()
            row.toAnnouncementDto(organizationNames(listOfNotNull(orgId)), mapOf(platform.principal.userId to platform.displayName))
        }
    }

    // ---------- Ödemeler ----------
    // Fatura kesilmez, ödeme entegrasyonu yoktur: kurum havale / EFT yapar, finans dönemi elle işaretler.

    handle(PlatformApi.payments) {
        val orgId = queryId("organizationId")
        val status = query("status")?.let { v -> PlatformPaymentStatus.entries.firstOrNull { it.name == v } ?: badRequest("Bilinmeyen durum: $v") }
        val year = queryInt("year")
        val month = queryInt("month")
        ensure(month == null || (month in 1..12 && year != null)) { "Ay 1-12 olmalı ve yılla birlikte verilmeli" }
        dbQuery {
            PlatformBilling.ensurePeriods(s.clock.now(), orgId?.let(::listOf))
            val rows = PlatformPayments.selectAll().where {
                var op: Op<Boolean> = Op.TRUE
                if (orgId != null) op = op and (PlatformPayments.orgId eq orgId)
                when (status) {
                    PlatformPaymentStatus.PAID -> op = op and PlatformPayments.paidAt.isNotNull()
                    PlatformPaymentStatus.UNPAID -> op = op and PlatformPayments.paidAt.isNull()
                    null -> {}
                }
                if (year != null) {
                    val from = LocalDate(year, month ?: 1, 1)
                    val until = if (month != null) from.plus(DatePeriod(months = 1)) else from.plus(DatePeriod(years = 1))
                    op = op and (PlatformPayments.periodStart greaterEq from) and (PlatformPayments.periodStart less until)
                }
                op
            }.orderBy(PlatformPayments.periodStart to SortOrder.DESC, PlatformPayments.orgName to SortOrder.ASC).toList()
            paymentDtos(rows, today())
        }
    }

    handle(PlatformApi.setPaymentStatus) {
        val id = pathId("paymentId")
        val req = body
        val note = req.note?.trim()
        ensure(note == null || note.length <= 500) { "Not en çok 500 karakter olabilir" }
        dbQuery {
            val row = PlatformPayments.selectAll().where { PlatformPayments.id eq id }.singleOrNull() ?: notFound("Ödeme dönemi bulunamadı")
            PlatformPayments.update({ PlatformPayments.id eq id }) {
                it[paidAt] = if (req.paid) (row[PlatformPayments.paidAt] ?: s.clock.now()) else null
                it[markedBy] = platform.principal.userId
                if (note != null) it[PlatformPayments.note] = note.ifBlank { null }
            }
            val label = periodLabel(BillingPeriod.valueOf(row[PlatformPayments.billingPeriod]), row[PlatformPayments.periodStart])
            audit(
                s, platform, if (req.paid) "payment.paid" else "payment.unpaid", row[PlatformPayments.orgId],
                "Ödeme dönemi $label: ${if (req.paid) "ödendi" else "ödenmedi"} işaretlendi",
            )
            paymentDtos(PlatformPayments.selectAll().where { PlatformPayments.id eq id }.toList(), today()).single()
        }
    }

    // ---------- Değişiklik kaydı ----------

    handle(PlatformApi.audit) {
        val orgId = queryId("organizationId")
        val limit = (queryInt("limit") ?: 200).coerceIn(1, 1000)
        dbQuery {
            val rows = PlatformAuditLog.selectAll()
                .where { if (orgId != null) PlatformAuditLog.orgId eq orgId else Op.TRUE }
                .orderBy(PlatformAuditLog.at, SortOrder.DESC).limit(limit).toList()
            val orgs = organizationNames(rows.mapNotNull { it[PlatformAuditLog.orgId] })
            val actors = platformUserNames(rows.mapNotNull { it[PlatformAuditLog.actorId] })
            rows.map {
                AuditEntryDto(
                    id = it[PlatformAuditLog.id].toString(),
                    at = it[PlatformAuditLog.at],
                    actorName = it[PlatformAuditLog.actorId]?.let(actors::get) ?: PlatformAudit.SYSTEM_NAME,
                    action = it[PlatformAuditLog.action],
                    organizationId = it[PlatformAuditLog.orgId]?.toString(),
                    organizationName = it[PlatformAuditLog.orgId]?.let(orgs::get) ?: it[PlatformAuditLog.orgName],
                    summary = it[PlatformAuditLog.summary],
                )
            }
        }
    }
}

// ---------- Yardımcılar (hepsi dbQuery içinde) ----------

private fun audit(s: Services, platform: PlatformContext, action: String, orgId: UUID?, summary: String) =
    PlatformAudit.record(s.clock.now(), platform.principal.userId, action, orgId, summary)

private fun requireOrganization(id: UUID): UUID {
    if (Organizations.select(Organizations.id).where { Organizations.id eq id }.empty()) notFound("Kurum bulunamadı")
    return id
}

private fun requirePlan(id: UUID): UUID {
    if (Plans.select(Plans.id).where { Plans.id eq id }.empty()) notFound("Paket bulunamadı")
    return id
}

/** Şifreyi kendisi belirler; platform ekibi bilmez. */
private fun insertInstitutionAdmin(s: Services, orgId: UUID, name: String, email: String): UUID =
    AccountStore.createWithMembership(orgId, Role.ADMIN, name.trim(), email, null, null, s.clock.now())

private fun SavePlanRequest.validated(): SavePlanRequest {
    val clean = copy(code = code.trim().lowercase(), name = name.trim())
    ensure(PLAN_CODE.matches(clean.code)) { "Paket kodu 2-32 karakter; küçük harf, rakam ve tire" }
    ensure(clean.name.isNotBlank()) { "Paket adı gerekli" }
    ensure(monthlyPriceKurus >= 0) { "Fiyat negatif olamaz" }
    ensure((maxParticipants ?: 1) > 0) { "Çocuk sınırı pozitif olmalı" }
    return clean
}

private fun writePlanFeatures(planId: UUID, features: List<Feature>) {
    PlanFeatures.deleteWhere { PlanFeatures.planId eq planId }
    PlanFeatures.batchInsert(features.toSet()) { f ->
        this[PlanFeatures.planId] = planId
        this[PlanFeatures.feature] = f.name
    }
}

private fun planDtos(rows: List<ResultRow>): List<PlanDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Plans.id] }
    val counts = Organizations.select(Organizations.planId, Organizations.id.count())
        .where { Organizations.planId inList ids }.groupBy(Organizations.planId)
        .associate { it[Organizations.planId] to it[Organizations.id.count()].toInt() }
    return rows.map {
        val id = it[Plans.id]
        PlanDto(
            id = id.toString(), code = it[Plans.code], name = it[Plans.name],
            monthlyPriceKurus = it[Plans.monthlyPriceKurus], features = Policy.planFeatures(id).sorted(),
            maxParticipants = it[Plans.maxParticipants], active = it[Plans.active], organizationCount = counts[id] ?: 0,
        )
    }
}

private fun ResultRow.toPlatformUserDto() = PlatformUserDto(
    this[PlatformUsers.id].toString(), this[PlatformUsers.displayName], this[PlatformUsers.email], PlatformRole.valueOf(this[PlatformUsers.role]),
)

private fun organizationNames(ids: Collection<UUID>): Map<UUID, String> =
    if (ids.isEmpty()) emptyMap()
    else Organizations.select(Organizations.id, Organizations.name).where { Organizations.id inList ids.toSet() }
        .associate { it[Organizations.id] to it[Organizations.name] }

private fun platformUserNames(ids: Collection<UUID>): Map<UUID, String> =
    if (ids.isEmpty()) emptyMap()
    else PlatformUsers.select(PlatformUsers.id, PlatformUsers.displayName).where { PlatformUsers.id inList ids.toSet() }
        .associate { it[PlatformUsers.id] to it[PlatformUsers.displayName] }

private fun ResultRow.toAnnouncementDto(orgs: Map<UUID, String>, authors: Map<UUID, String>) = PlatformAnnouncementDto(
    id = this[PlatformAnnouncements.id].toString(),
    title = this[PlatformAnnouncements.title],
    body = this[PlatformAnnouncements.body],
    organizationId = this[PlatformAnnouncements.orgId]?.toString(),
    organizationName = this[PlatformAnnouncements.orgId]?.let(orgs::get),
    publishedAt = this[PlatformAnnouncements.publishedAt],
    authorName = authors[this[PlatformAnnouncements.authorId]].orEmpty(),
)

private val MONTH_NAMES = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

/** Değişiklik kaydındaki dönem adı: "Aralık 2026" ya da "Aralık 2026 (yıllık)". */
private fun periodLabel(period: BillingPeriod, start: LocalDate): String =
    "${MONTH_NAMES[start.monthNumber - 1]} ${start.year}" + if (period == BillingPeriod.YEARLY) " (yıllık)" else ""

private fun paymentDtos(rows: List<ResultRow>, today: LocalDate): List<PlatformPaymentDto> {
    val orgIds = rows.mapNotNull { it[PlatformPayments.orgId] }.toSet()
    val orgs = if (orgIds.isEmpty()) emptyMap() else Organizations.select(Organizations.id, Organizations.name, Organizations.status)
        .where { Organizations.id inList orgIds }
        .associate { it[Organizations.id] to (it[Organizations.name] to OrganizationStatus.valueOf(it[Organizations.status])) }
    val markers = platformUserNames(rows.mapNotNull { it[PlatformPayments.markedBy] })
    return rows.map {
        val paidAt = it[PlatformPayments.paidAt]
        val org = it[PlatformPayments.orgId]?.let(orgs::get)
        PlatformPaymentDto(
            id = it[PlatformPayments.id].toString(),
            organizationId = it[PlatformPayments.orgId]?.toString(),
            organizationName = org?.first ?: it[PlatformPayments.orgName],
            organizationStatus = org?.second,
            billingPeriod = BillingPeriod.valueOf(it[PlatformPayments.billingPeriod]),
            periodStart = it[PlatformPayments.periodStart],
            periodEnd = it[PlatformPayments.periodEnd],
            amountKurus = it[PlatformPayments.amountKurus],
            status = if (paidAt != null) PlatformPaymentStatus.PAID else PlatformPaymentStatus.UNPAID,
            paidAt = paidAt,
            markedByName = it[PlatformPayments.markedBy]?.let(markers::get),
            note = it[PlatformPayments.note],
            upcoming = it[PlatformPayments.periodStart] > today,
        )
    }
}

/**
 * Kurum listesi, kullanım sayılarıyla. Sorgular kurum başına değil, toplu yapılır (kurum sayısı artsa da
 * istek sayısı sabit kalır). Kişi listesi değil, yalnızca sayı döner.
 */
private fun platformOrganizationDtos(rows: List<ResultRow>, now: kotlinx.datetime.Instant, today: LocalDate): List<PlatformOrganizationDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Organizations.id] }

    val participants = Participants.select(Participants.orgId, Participants.id.count())
        .where { (Participants.orgId inList ids) and (Participants.active eq true) }.groupBy(Participants.orgId)
        .associate { it[Participants.orgId] to it[Participants.id.count()].toInt() }

    val isGuardian = Users.role eq Role.GUARDIAN.name
    val userCount = Users.id.count()
    fun countUsers(where: Op<Boolean>) = Users.select(Users.orgId, userCount).where { (Users.orgId inList ids) and where }
        .groupBy(Users.orgId).associate { it[Users.orgId] to it[userCount].toInt() }
    val guardians = countUsers(isGuardian)
    val activeGuardians = countUsers(isGuardian and (Users.lastLoginAt greaterEq (now - 30.days)))
    val staff = countUsers(Users.role neq Role.GUARDIAN.name)

    val lastLoginMax = Users.lastLoginAt.max()
    val lastLogin = Users.select(Users.orgId, lastLoginMax).where { Users.orgId inList ids }.groupBy(Users.orgId)
        .associate { it[Users.orgId] to it[lastLoginMax] }

    val sizeSum = Media.sizeBytes.sum()
    val storage = Media.select(Media.orgId, sizeSum).where { (Media.orgId inList ids) and (Media.status eq "READY") }.groupBy(Media.orgId)
        .associate { it[Media.orgId] to (it[sizeSum] ?: 0L) }

    // Başlamış ama ödendi işaretlenmemiş dönemler (deneme sürerken açılan ilk dönem sayılmaz).
    val unpaidCount = PlatformPayments.id.count()
    val unpaid = PlatformPayments.select(PlatformPayments.orgId, unpaidCount)
        .where { (PlatformPayments.orgId inList ids) and PlatformPayments.paidAt.isNull() and (PlatformPayments.periodStart lessEq today) }
        .groupBy(PlatformPayments.orgId).associate { it[PlatformPayments.orgId] to it[unpaidCount].toInt() }

    val planNames = Plans.select(Plans.id, Plans.name).where { Plans.id inList rows.mapNotNull { it[Organizations.planId] } }
        .associate { it[Plans.id] to it[Plans.name] }

    return rows.map {
        val id = it[Organizations.id]
        PlatformOrganizationDto(
            id = id.toString(),
            name = it[Organizations.name],
            city = it[Organizations.city],
            status = OrganizationStatus.valueOf(it[Organizations.status]),
            planId = it[Organizations.planId]?.toString(),
            planName = it[Organizations.planId]?.let(planNames::get),
            trialEndsAt = it[Organizations.trialEndsAt],
            paidUntil = it[Organizations.paidUntil],
            createdAt = it[Organizations.createdAt],
            usage = OrganizationUsageDto(
                participants = participants[id] ?: 0,
                activeGuardians30d = activeGuardians[id] ?: 0,
                guardians = guardians[id] ?: 0,
                staff = staff[id] ?: 0,
                storageBytes = storage[id] ?: 0L,
                lastLoginAt = lastLogin[id],
            ),
            billingPeriod = BillingPeriod.valueOf(it[Organizations.billingPeriod]),
            billingStartsOn = it[Organizations.billingStartsOn],
            unpaidPeriods = unpaid[id] ?: 0,
            closedAt = it[Organizations.closedAt],
            closedReason = it[Organizations.closedReason],
            deletionDueAt = it[Organizations.deletionDueAt],
        )
    }
}

private fun institutionAdmins(orgId: UUID): List<InstitutionAdminDto> {
    val rows = Users.selectAll().where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) }.orderBy(Users.displayName).toList()
    val withPassword = AccountStore.passwordSet(rows.map { it[Users.id] })
    return rows.map {
        InstitutionAdminDto(
            id = it[Users.id].toString(),
            displayName = it[Users.displayName],
            email = it[Users.email],
            active = it[Users.active],
            passwordSet = it[Users.id] in withPassword,
            lastLoginAt = it[Users.lastLoginAt],
        )
    }
}

private fun organizationDetail(orgId: UUID, now: kotlinx.datetime.Instant, today: LocalDate): PlatformOrganizationDetailDto {
    val row = Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull() ?: notFound("Kurum bulunamadı")
    val overrides = OrganizationFeatureOverrides.selectAll().where { OrganizationFeatureOverrides.orgId eq orgId }
        .associate { r -> r[OrganizationFeatureOverrides.feature] to r[OrganizationFeatureOverrides.enabled] }
    val notes = OrganizationNotes.selectAll().where { OrganizationNotes.orgId eq orgId }
        .orderBy(OrganizationNotes.createdAt, SortOrder.DESC).limit(100).toList()
    val authors = platformUserNames(notes.map { it[OrganizationNotes.authorId] })
    return PlatformOrganizationDetailDto(
        organization = platformOrganizationDtos(listOf(row), now, today).single(),
        entitledFeatures = Policy.entitledFeatures(orgId).sorted(),
        enabledFeatures = Policy.enabledFeatures(orgId).sorted(),
        overrides = Feature.entries.map { f -> FeatureOverrideDto(f, overrides[f.name]) },
        notes = notes.map { OrganizationNoteDto(it[OrganizationNotes.id].toString(), it[OrganizationNotes.body], authors[it[OrganizationNotes.authorId]].orEmpty(), it[OrganizationNotes.createdAt]) },
        admins = institutionAdmins(orgId),
    )
}

private fun platformActor(platform: PlatformContext) = AccessActor.Platform(platform.principal.userId, platform.displayName)

/** Platform Yönetimi'ndeki personel satırı: yalnızca hesap ve yetki bilgisi (e-posta, telefon, sınıf, çocuk yok). */
private fun platformStaffDtos(rows: List<ResultRow>): List<PlatformStaffMemberDto> {
    val ids = rows.map { it[Users.id] }
    val changes = StaffAccess.lastStatusChanges(ids, AccessViewer.PLATFORM)
    val withPassword = AccountStore.passwordSet(ids)
    return rows.map {
        PlatformStaffMemberDto(
            id = it[Users.id].toString(),
            displayName = it[Users.displayName],
            role = Role.valueOf(it[Users.role]),
            grantedPermissions = StaffAccess.permissionsOf(it[Users.id]).sorted(),
            active = it[Users.active],
            passwordSet = it[Users.id] in withPassword,
            lastLoginAt = it[Users.lastLoginAt],
            lastStatusChange = changes[it[Users.id]],
        )
    }
}

/**
 * Kurum yaşam döngüsü: kapatma, geri açma, hemen silme, KVKK silme kayıtları ve kurum tarafında verileri
 * dışa aktarma. Deneme bitişi ve zamanlı silme [LifecycleJob] ile otomatik yürür.
 */
fun ApiRegistry.lifecycleFeature(s: Services) {
    fun PlatformContext.actor() = OrganizationLifecycle.Actor(principal.userId, displayName)
    suspend fun organizationDto(orgId: UUID) = dbQuery {
        val today = s.clock.now().toLocalDateTime(PLATFORM_TIMEZONE).date
        platformOrganizationDtos(Organizations.selectAll().where { Organizations.id eq orgId }.toList(), s.clock.now(), today).single()
    }

    handle(PlatformApi.closeOrganization) {
        val orgId = pathId("organizationId")
        dbQuery { OrganizationLifecycle.close(s, orgId, body.reason, platform.actor()) }
        organizationDto(orgId)
    }

    handle(PlatformApi.reopenOrganization) {
        val orgId = pathId("organizationId")
        dbQuery { OrganizationLifecycle.reopen(s, orgId, platform.actor()) }
        organizationDto(orgId)
    }

    handle(PlatformApi.deleteOrganization) {
        val orgId = pathId("organizationId")
        dbQuery { OrganizationLifecycle.checkDeleteConfirmation(orgId, body.confirmName) }
        val record = OrganizationLifecycle.purge(s, orgId, DeletionMode.IMMEDIATE, platform.actor())
            ?: dbQuery { OrganizationLifecycle.deletionRecord(orgId) }?.let { conflict("Kurum zaten silindi ya da siliniyor", "already_deleted") }
            ?: notFound("Kurum bulunamadı")
        record.toDto()
    }

    handle(PlatformApi.deletions) {
        dbQuery {
            OrganizationDeletions.selectAll().orderBy(OrganizationDeletions.deletedAt, SortOrder.DESC)
                .map { OrganizationLifecycle.deletionRecord(it).toDto() }
        }
    }

    handle(Api.exportOrganization) {
        OrganizationExport.build(s, user.orgId)
    }
}

private fun OrganizationLifecycle.DeletionRecord.toDto() = OrganizationDeletionDto(
    id = id.toString(),
    organizationId = orgId.toString(),
    organizationName = orgName,
    mode = mode,
    closedAt = closedAt,
    closedReason = closedReason,
    deletedBy = deletedBy,
    deletedAt = deletedAt,
    summary = summary,
)
