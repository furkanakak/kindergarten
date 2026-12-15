package app.kres.server.seed

import app.kres.server.auth.Passwords
import app.kres.server.core.AccountStore
import app.kres.server.core.PlatformBilling
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.features.FeeMonth
import app.kres.server.storage.StorageKeys
import app.kres.shared.model.*
import kotlinx.datetime.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes

/**
 * Yerel geliştirme için gerçekçi bir kreş kurar. Yalnızca SEED_DEMO_DATA=true iken ve veritabanı
 * boşken çalışır; canlıda AppConfig bu ayarın açılmasına izin vermez.
 *
 * Tarihler "bugüne" göre üretilir: uygulamayı hangi gün açarsan aç son iki haftanın yoklaması,
 * raporları, fotoğrafları ve bu ayın aidatı hazırdır. Sıfırdan kurmak için `.data` klasörünü sil.
 *
 * Giriş bilgileri (şifre hepsinde [DemoData.PASSWORD]):
 *  - mudur@papatya.test     Yönetici
 *  - elif@papatya.test      Öğretmen (Papatyalar)
 *  - muhasebe@papatya.test  Personel, muhasebe paketi (aidat ve kayıt bilgisi; sağlık ve bakım kapalı)
 *  - servis@papatya.test    Servis görevlisi: yalnızca "Sabah servisi" rotasındaki çocuklar
 *  - veli@papatya.test      Veli: Papatya'da iki çocuğu (farklı sınıflar), Lale Anaokulu'nda bir çocuğu var (iki kurum, tek hesap)
 *  - veli2@papatya.test     Veli: KVKK onayı bekliyor (onay ekranını görmek için)
 *
 * Platform Yönetimi (aynı şifre): platform@kres.test (yönetici), destek@kres.test, finans@kres.test.
 *
 * Her çocuğun 1–2 velisi vardır (bazılarında ikinci veli bir yakın); eski demo veritabanlarında velisiz kalan
 * çocuklar açılışta [DemoGuardians.topUp] ile tamamlanır.
 */
class DemoSeeder(private val s: Services) {
    private val log = LoggerFactory.getLogger(DemoSeeder::class.java)
    private val r = Random(2026)
    private val tz = TimeZone.of("Europe/Istanbul")

    private class Child(val id: UUID, val groupIndex: Int, val first: String, val last: String, var guardians: List<Guardian> = emptyList()) {
        val name get() = "$first $last"
    }
    private class Guardian(val id: UUID, val name: String, val relation: String, val email: String)

    suspend fun seedIfEmpty() {
        if (dbQuery { Organizations.selectAll().empty() }) {
            log.info("Veritabanı boş: demo verisi yükleniyor (yalnızca yerel geliştirme)")
            seed()
            log.info("Demo verisi hazır. Giriş: veli@papatya.test / mudur@papatya.test / elif@papatya.test, şifre: {}", DemoData.PASSWORD)
        }
        // Platform Yönetimi verisi ayrı yüklenir: V2 göçünden önce kurulmuş yerel veritabanlarında da görünsün.
        if (dbQuery { PlatformUsers.selectAll().empty() }) {
            seedPlatform()
            log.info("Platform Yönetimi demo hesabı: platform@kres.test, şifre: {}", DemoData.PASSWORD)
        }
        // Daha önce kurulmuş demo veritabanlarında velisi olmayan çocuklar tamamlanır (tekrar çalışınca bir şey eklemez).
        DemoGuardians.topUp(s)
        DemoAnnouncementReads(s.config.env, s.config.seedDemoData, s.clock::now).topUp() // Eski demo veritabanlarına da "gördü" kayıtları.
        DemoFees(s).topUp() // Önceden kurulmuş demo veritabanlarında da aidat planı ve geçmişi tamamlanır.
        DemoHomework(s).topUp() // Ödev takibi: yeni ve önceden kurulmuş demo veritabanlarına (bkz. DemoHomework).
        DemoMeetings.topUp(s)
        DemoLessonPlans.topUp(s)
        DemoEventConsents.topUp(s) // İzin listesi: ileride, kararları karışık kurum geneli izinli bir etkinlik.
    }

    /** Paketler, ikinci (deneme) kurum, ödeme dönemleri ve platform ekibi. Demo kurum "Tam" pakete bağlanır. */
    private suspend fun seedPlatform() {
        val now = s.clock.now()
        val today = now.toLocalDateTime(tz).date
        val hash = Passwords.hash(DemoData.PASSWORD)
        dbQuery {
            val platformAdmin = UUID.randomUUID()
            listOf(
                Triple(platformAdmin, PlatformRole.ADMIN, "Deniz Kaya" to "platform@kres.test"),
                Triple(UUID.randomUUID(), PlatformRole.SUPPORT, "Ece Yıldız" to "destek@kres.test"),
                Triple(UUID.randomUUID(), PlatformRole.FINANCE, "Okan Er" to "finans@kres.test"),
            ).forEach { (id, role, person) ->
                PlatformUsers.insert {
                    it[PlatformUsers.id] = id; it[email] = person.second; it[displayName] = person.first; it[PlatformUsers.role] = role.name
                    it[passwordHash] = hash; it[active] = true; it[createdAt] = now
                }
            }

            fun plan(code: String, name: String, price: Long, features: Collection<Feature>, max: Int?): UUID {
                val id = UUID.randomUUID()
                Plans.insert {
                    it[Plans.id] = id; it[Plans.code] = code; it[Plans.name] = name; it[monthlyPriceKurus] = price
                    it[maxParticipants] = max; it[active] = true; it[createdAt] = now
                }
                PlanFeatures.batchInsert(features) { f -> this[PlanFeatures.planId] = id; this[PlanFeatures.feature] = f.name }
                return id
            }
            val starterFeatures = listOf(Feature.ATTENDANCE, Feature.DAILY_REPORT, Feature.SLEEP, Feature.ANNOUNCEMENTS, Feature.EVENTS, Feature.MENU, Feature.MEDICATION, Feature.HEALTH_CARD)
            val starter = plan("baslangic", "Başlangıç", 150_000, starterFeatures, 40)
            plan("standart", "Standart", 290_000, starterFeatures + listOf(Feature.MEDIA, Feature.HANDOVER, Feature.POLLS, Feature.MESSAGES, Feature.VACCINATION), 120)
            val full = plan("tam", "Tam", 450_000, Feature.entries, null)

            val demoOrg = Organizations.selectAll().where { Organizations.name eq DemoData.ORG_NAME }.singleOrNull()?.get(Organizations.id)
            if (demoOrg != null) {
                val monthEnd = LocalDate(today.year, today.monthNumber, 1).plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
                // Aylık ücretlendirme, 5 ay önce başladı: geçmiş aylar ödendi, geçen ay ve bu ay ödenmedi.
                val anchor = LocalDate(today.year, today.monthNumber, 1).minus(DatePeriod(months = 5))
                Organizations.update({ Organizations.id eq demoOrg }) {
                    it[status] = OrganizationStatus.ACTIVE.name; it[planId] = full; it[paidUntil] = monthEnd
                    it[billingPeriod] = BillingPeriod.MONTHLY.name; it[billingStartsOn] = anchor
                }
                (0..5).forEach { i ->
                    val start = PlatformBilling.periodStart(anchor, BillingPeriod.MONTHLY, i)
                    PlatformPayments.insert {
                        it[id] = UUID.randomUUID(); it[orgId] = demoOrg; it[orgName] = DemoData.ORG_NAME; it[billingPeriod] = BillingPeriod.MONTHLY.name
                        it[periodStart] = start; it[periodEnd] = PlatformBilling.periodEnd(anchor, BillingPeriod.MONTHLY, i); it[amountKurus] = 450_000
                        if (i < 4) {
                            it[paidAt] = start.plus(DatePeriod(days = 5)).atStartOfDayIn(tz); it[markedBy] = platformAdmin
                            if (i == 0) it[note] = "İlk ay; havale açıklamasında kurum adı yazıyordu."
                        }
                        it[createdAt] = now
                    }
                }
                OrganizationNotes.insert {
                    it[id] = UUID.randomUUID(); it[orgId] = demoOrg; it[authorId] = platformAdmin; it[createdAt] = now
                    it[body] = "Pilot kurum. Müdür Selin Hanım aylık geri bildirim toplantısı istiyor."
                }
            }

            // İkinci kurum: denemede, Başlangıç paketi. Platform listesinde farklı durumları göstermek için.
            val trialOrg = UUID.randomUUID()
            Organizations.insert {
                it[id] = trialOrg; it[name] = "Lale Anaokulu"; it[kind] = "kindergarten"; it[timezone] = tz.id; it[city] = "İzmir, Bornova"
                it[slug] = "lale"; it[createdAt] = now; it[status] = OrganizationStatus.TRIAL.name; it[planId] = starter
                it[trialEndsAt] = today.plus(DatePeriod(days = 9))
                // Yıllık ücretlendirme: ilk dönem deneme bitince başlar (Ödemeler'de "deneme" satırı).
                it[billingPeriod] = BillingPeriod.YEARLY.name; it[billingStartsOn] = today.plus(DatePeriod(days = 10))
            }
            OrganizationFeatures.batchInsert(starterFeatures) { f -> this[OrganizationFeatures.orgId] = trialOrg; this[OrganizationFeatures.feature] = f.name }
            AccountStore.createWithMembership(trialOrg, Role.ADMIN, "Burcu Tan", "mudur@lale.test", null, hash, now)
            // Ayşe Çelik'in küçük kızı Lale Anaokulu'nda: aynı hesapla iki kurum (uygulamada kurumlar arası geçiş).
            AccountStore.byEmail("veli@papatya.test")?.let { ayse ->
                val group = UUID.randomUUID()
                val child = UUID.randomUUID()
                Groups.insert { it[id] = group; it[Groups.orgId] = trialOrg; it[name] = "Minikler"; it[ageRange] = "2-3 yaş"; it[color] = "#F2557F"; it[createdAt] = now }
                Participants.insert {
                    it[id] = child; it[Participants.orgId] = trialOrg; it[groupId] = group; it[firstName] = "Ece"; it[lastName] = "Çelik"
                    it[birthDate] = LocalDate(today.year - 2, 4, 9); it[active] = true; it[createdAt] = now
                }
                // İlk açılışta Papatya bağlamı gelsin diye üyelik bir dakika sonra açılmış sayılır.
                val membership = AccountStore.addMembership(ayse[Accounts.id], trialOrg, Role.GUARDIAN, "Ayşe Çelik", "veli@papatya.test", null, now + 1.minutes)
                Guardianships.insert { it[userId] = membership; it[participantId] = child; it[relation] = "Anne" }
            }
            PlatformAnnouncements.insert {
                it[id] = UUID.randomUUID(); it[title] = "Aşı takibi modülü yayında"; it[authorId] = platformAdmin; it[publishedAt] = now
                it[body] = "Veliler çocuklarının aşı kartını uygulamadan girebilir. Modülü Ayarlar › Modüller bölümünden açıp kapatabilirsiniz."
            }
            PlatformBilling.ensurePeriods(now)
        }
    }

    /** O günün yerel saatinde bir an. Dakika 59'u aşarsa sonraki saate taşar (rastgele saatler için). */
    private fun at(day: LocalDate, hour: Int, minute: Int): Instant =
        LocalDateTime(day, LocalTime(hour, 0)).toInstant(tz).plus(minute, DateTimeUnit.MINUTE)

    private suspend fun seed() {
        val now = s.clock.now()
        val today = now.toLocalDateTime(tz).date
        val schoolDays = generateSequence(today.minus(DatePeriod(days = 1))) { it.minus(DatePeriod(days = 1)) }
            .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
            .take(10).toList().reversed()
        val todayIsSchoolDay = today.dayOfWeek != DayOfWeek.SATURDAY && today.dayOfWeek != DayOfWeek.SUNDAY
        val demoPasswordHash = Passwords.hash(DemoData.PASSWORD) // Her kullanıcı için bcrypt çalıştırmamak için bir kez.

        val orgId = UUID.randomUUID()
        val adminId = UUID.randomUUID()
        val accountantId = UUID.randomUUID()
        val driverId = UUID.randomUUID()
        val groupIds = DemoData.groups.map { UUID.randomUUID() }
        val teacherIds = DemoData.groups.map { UUID.randomUUID() }

        // ---------- Çocuklar ve veliler (önce bellekte planla) ----------
        val children = buildChildren()
        // Servisle gelen çocuklar: her üç çocuktan biri (veli@'nin ilk çocuğu dahil, rota ekranı boş kalmasın).
        val busChildren = children.filterIndexed { i, _ -> i % 3 == 0 }
        val busChildIds = busChildren.map { it.id }.toSet()
        val ayse = Guardian(UUID.randomUUID(), "Ayşe Çelik", "Anne", "veli@papatya.test")
        val tolga = Guardian(UUID.randomUUID(), "Tolga Çelik", "Baba", "tolga.celik@ornek.test")
        val murat = Guardian(UUID.randomUUID(), "Murat Arslan", "Baba", "veli2@papatya.test")
        val usedEmails = mutableSetOf(ayse.email, tolga.email, murat.email)
        children.forEach { c ->
            c.guardians = when {
                c.last == "Çelik" -> listOf(ayse, tolga)
                c.last == "Arslan" -> listOf(murat, newGuardian(DemoData.motherNames.random(r), c.last, "Anne", usedEmails))
                else -> buildList {
                    add(newGuardian(DemoData.motherNames.random(r), c.last, "Anne", usedEmails))
                    if (r.nextInt(100) < 60) add(newGuardian(DemoData.fatherNames.random(r), c.last, "Baba", usedEmails))
                }
            }
        }
        // Kardeşler aynı veli nesnesini paylaşır; tekilleştir.
        val guardians = children.flatMap { it.guardians }.distinctBy { it.id }
        // İki aile fotoğraf rızası vermedi: uygulamada "fotoğraf izni yok" rozeti ve etiketleme engeli görünür.
        val mediaDeclined = children.filter { it.last != "Çelik" && it.last != "Arslan" }.shuffled(r).take(2).flatMap { it.guardians }.map { it.id }.toSet()

        // ---------- Görseller (veritabanı işleminden önce) ----------
        val avatarKeys = children.associate { c ->
            val key = StorageKeys.participantPhoto(orgId.toString(), c.id.toString())
            s.storage.put(key, DemoImages.avatar("${c.first.first()}${c.last.first()}", DemoData.groups[c.groupIndex].color), "image/png")
            c.id to key
        }
        // Gönderiler: bazıları birden fazla fotoğraflı; sonuncusu müdürden tüm okula. (Demo video yok: geçerli bir
        // video dosyası üretmek için ek kütüphane gerekir; video akışı testlerde denenir.)
        data class PostPhoto(val id: UUID, val key: String)
        data class PostPlan(val id: UUID, val photos: List<PostPhoto>, val groupIndex: Int, val caption: String, val day: LocalDate, val wholeSchool: Boolean)
        val photoDays = schoolDays.takeLast(8) + listOfNotNull(today.takeIf { todayIsSchoolDay })
        val photos = DemoData.photoCaptions.mapIndexed { i, caption ->
            val groupIndex = i % DemoData.groups.size
            val day = photoDays[(i * photoDays.size) / DemoData.photoCaptions.size]
            val eligible = children.filter { it.groupIndex == groupIndex && it.guardians.none { g -> g.id in mediaDeclined } }
            // Eski etiket seçimi artık kullanılmıyor; rastgele dizisi (sonraki demo verisi) değişmesin diye çekilir.
            eligible.shuffled(r).take(2 + r.nextInt(4))
            val count = when (i % 4) { 0 -> 3; 2 -> 2; else -> 1 }
            val items = (0 until count).map { k ->
                val id = UUID.randomUUID()
                val key = StorageKeys.media(orgId.toString(), id.toString(), "image/jpeg", day.year, day.monthNumber)
                s.storage.put(key, DemoImages.activityPhoto(caption, seed = i * 7 + 3 + k * 101), "image/jpeg")
                PostPhoto(id, key)
            }
            PostPlan(UUID.randomUUID(), items, groupIndex, caption, day, wholeSchool = i == DemoData.photoCaptions.lastIndex)
        }

        val documentId = UUID.randomUUID()
        val documentKey = StorageKeys.document(orgId.toString(), documentId.toString(), "application/pdf")
        val documentBytes = DemoData.samplePdf("Kurum yonetmeligi 2026-2027")
        s.storage.put(documentKey, documentBytes, "application/pdf")

        dbQuery {
            // ---------- Kurum ----------
            Organizations.insert {
                it[id] = orgId; it[name] = DemoData.ORG_NAME; it[kind] = "kindergarten"; it[timezone] = tz.id
                it[city] = DemoData.ORG_CITY; it[slug] = DemoData.ORG_SLUG; it[createdAt] = now
                it[billingStartsOn] = now.toLocalDateTime(tz).date
            }
            OrganizationFeatures.batchInsert(Feature.entries) { f -> this[OrganizationFeatures.orgId] = orgId; this[OrganizationFeatures.feature] = f.name }
            DemoData.groups.forEachIndexed { i, g ->
                Groups.insert { it[id] = groupIds[i]; it[Groups.orgId] = orgId; it[name] = g.name; it[ageRange] = g.ageRange; it[color] = g.color; it[createdAt] = now }
            }

            // ---------- Kullanıcılar ----------
            // Demo kişileri: her biri kendi hesabı ve bu kurumdaki üyeliği (hesap kimliği üyelikle aynı, okunur olsun diye).
            fun user(id: UUID, role: Role, name: String, email: String, phone: String?) {
                Accounts.insert {
                    it[Accounts.id] = id; it[displayName] = name; it[Accounts.email] = email; it[Accounts.phone] = phone
                    it[passwordHash] = demoPasswordHash; it[createdAt] = now
                }
                Users.insert {
                    it[Users.id] = id; it[accountId] = id; it[Users.orgId] = orgId; it[Users.role] = role.name; it[displayName] = name
                    it[Users.email] = email; it[Users.phone] = phone; it[active] = true; it[createdAt] = now
                }
            }
            user(adminId, Role.ADMIN, DemoData.admin.name, DemoData.admin.email, DemoData.admin.phone)
            user(accountantId, Role.STAFF, DemoData.accountant.name, DemoData.accountant.email, DemoData.accountant.phone)
            user(driverId, Role.DRIVER, DemoData.driver.name, DemoData.driver.email, DemoData.driver.phone)
            DemoData.groups.forEachIndexed { i, g -> user(teacherIds[i], Role.TEACHER, g.teacher.name, g.teacher.email, g.teacher.phone) }
            guardians.forEach { g -> user(g.id, Role.GUARDIAN, g.name, g.email, "05${30 + r.nextInt(20)} ${100 + r.nextInt(900)} ${10 + r.nextInt(90)} ${10 + r.nextInt(90)}") }

            UserPermissions.insert { it[userId] = accountantId; it[permission] = Permission.FEES.name }
            groupIds.forEachIndexed { i, gid ->
                StaffGroups.insert { it[userId] = teacherIds[i]; it[groupId] = gid }
            }

            // ---------- Çocuklar ----------
            val allergyOf = mutableMapOf<UUID, String>()
            Participants.batchInsert(children) { c ->
                this[Participants.id] = c.id
                this[Participants.orgId] = orgId
                this[Participants.groupId] = groupIds[c.groupIndex]
                this[Participants.firstName] = c.first
                this[Participants.lastName] = c.last
                this[Participants.birthDate] = LocalDate(DemoData.groups[c.groupIndex].birthYear, 1 + r.nextInt(12), 1 + r.nextInt(28))
                if (r.nextInt(100) < 15) allergyOf[c.id] = DemoData.allergies.random(r)
                this[Participants.notes] = if (r.nextInt(100) < 12) DemoData.childNotes.random(r) else null
                this[Participants.photoKey] = avatarKeys[c.id]
                this[Participants.active] = true
                this[Participants.createdAt] = now
            }
            Guardianships.batchInsert(children.flatMap { c -> c.guardians.map { c to it } }) { (c, g) ->
                this[Guardianships.userId] = g.id; this[Guardianships.participantId] = c.id; this[Guardianships.relation] = g.relation
            }

            // ---------- Sağlık kartı ve teslim alacak kişiler ----------
            // Yeni modüllerin verisi ayrı bir rastgele kaynaktan gelir: mevcut demo verisinin sırası bozulmasın.
            val extra = Random(4242)
            HealthAllergies.batchInsert(allergyOf.entries) { (child, name) ->
                this[HealthAllergies.id] = UUID.randomUUID(); this[HealthAllergies.participantId] = child; this[HealthAllergies.position] = 0
                this[HealthAllergies.name] = name
                this[HealthAllergies.severity] = (if (name.startsWith("Fıstık")) AllergySeverity.SEVERE else AllergySeverity.MODERATE).name
                this[HealthAllergies.reaction] = if (name.startsWith("Fıstık")) "Yüzde şişme; adrenalin kalemi çantasında" else null
            }
            fun phone() = "05${30 + extra.nextInt(20)} ${100 + extra.nextInt(900)} ${10 + extra.nextInt(90)} ${10 + extra.nextInt(90)}"
            HealthCards.batchInsert(children) { c ->
                this[HealthCards.participantId] = c.id
                this[HealthCards.bloodType] = if (extra.nextInt(100) < 60) SaveHealthCardRequest.BLOOD_TYPES.random(extra) else null
                this[HealthCards.doctorName] = null; this[HealthCards.doctorPhone] = null
                this[HealthCards.updatedBy] = c.guardians.first().id; this[HealthCards.updatedAt] = now
            }
            EmergencyContacts.batchInsert(children.flatMap { c -> c.guardians.take(2).mapIndexed { i, g -> Triple(c, i, g) } }) { (c, i, g) ->
                this[EmergencyContacts.id] = UUID.randomUUID(); this[EmergencyContacts.participantId] = c.id; this[EmergencyContacts.position] = i
                this[EmergencyContacts.name] = g.name; this[EmergencyContacts.relation] = g.relation; this[EmergencyContacts.phone] = phone()
            }
            val conditions = listOf("Astım" to "Efor sonrası nefes darlığında inhaler", "Epilepsi" to "Nöbette yan yatırın, 112'yi arayın")
            children.filterIndexed { i, _ -> i % 17 == 5 }.forEachIndexed { i, c ->
                val (name, note) = conditions[i % conditions.size]
                HealthConditions.insert {
                    it[id] = UUID.randomUUID(); it[participantId] = c.id; it[position] = 0; it[HealthConditions.name] = name; it[HealthConditions.note] = note
                }
            }
            val grandparents = listOf("Nermin Yıldız" to "Anneanne", "Hasan Demir" to "Dede", "Gülay Kaya" to "Babaanne", "Selma Öz" to "Bakıcı")
            PickupPeople.batchInsert(children.filterIndexed { i, _ -> i % 4 == 0 }.withIndex()) { (i, c) ->
                val (name, relation) = grandparents[i % grandparents.size]
                this[PickupPeople.id] = UUID.randomUUID(); this[PickupPeople.participantId] = c.id
                this[PickupPeople.name] = name; this[PickupPeople.relation] = relation; this[PickupPeople.phone] = phone()
                this[PickupPeople.note] = if (relation == "Bakıcı") "Kimlikle teslim" else null
                this[PickupPeople.active] = true; this[PickupPeople.createdBy] = c.guardians.first().id; this[PickupPeople.createdAt] = now
            }

            // ---------- Ön kayıt başvuruları ----------
            listOf(
                Triple("Ela", "Kurt", "Zehra Kurt") to (0 to PreRegistrationStatus.PENDING),
                Triple("Kerem", "Aydemir", "Onur Aydemir") to (1 to PreRegistrationStatus.PENDING),
                Triple("Nehir", "Şahin", "Derya Şahin") to (2 to PreRegistrationStatus.PENDING),
                Triple("Aras", "Polat", "Emre Polat") to (1 to PreRegistrationStatus.REJECTED),
            ).forEachIndexed { i, (who, plan) ->
                val (first, last, guardian) = who
                val (groupIndex, status) = plan
                val created = at(schoolDays[schoolDays.size - 1 - i], 10 + i, 15)
                PreRegistrations.insert {
                    it[id] = UUID.randomUUID(); it[PreRegistrations.orgId] = orgId; it[PreRegistrations.status] = status.name
                    it[childFirstName] = first; it[childLastName] = last
                    it[childBirthDate] = LocalDate(DemoData.groups[groupIndex].birthYear, 3 + i, 10 + i)
                    it[desiredGroupId] = groupIds[groupIndex]; it[desiredStartDate] = today.plus(DatePeriod(months = 1))
                    it[guardianName] = guardian; it[guardianRelation] = if (guardian.startsWith("Zehra") || guardian.startsWith("Derya")) "Anne" else "Baba"
                    it[guardianPhone] = phone(); it[guardianEmail] = "${first.lowercase()}.aile@ornek.test"
                    it[note] = if (i == 0) "Öğle sonrası kalabilir mi?" else null
                    it[privacyAcceptedAt] = created; it[createdAt] = created
                    if (status == PreRegistrationStatus.REJECTED) {
                        it[decidedBy] = adminId; it[decidedAt] = created.plus(1, DateTimeUnit.HOUR); it[decisionNote] = "Sınıf kontenjanı dolu"
                    }
                }
            }

            // ---------- Servis rotası: her sınıftan birkaç çocuk ----------
            val routeId = UUID.randomUUID()
            TransportRoutes.insert { it[id] = routeId; it[TransportRoutes.orgId] = orgId; it[name] = "Sabah servisi"; it[createdAt] = now }
            RouteDrivers.insert { it[RouteDrivers.routeId] = routeId; it[userId] = driverId }
            RouteStops.batchInsert(busChildren.withIndex()) { (i, c) ->
                this[RouteStops.routeId] = routeId; this[RouteStops.participantId] = c.id
                this[RouteStops.position] = i; this[RouteStops.stopName] = DemoData.busStops[i % DemoData.busStops.size]
            }

            // ---------- KVKK ----------
            val privacyId = UUID.randomUUID(); val mediaDocId = UUID.randomUUID(); val healthDocId = UUID.randomUUID()
            val published = at(schoolDays.first(), 9, 0)
            listOf(
                Triple(privacyId, LegalDocumentKind.PRIVACY_NOTICE to ConsentPurpose.GENERAL, "KVKK Aydınlatma Metni" to DemoData.privacyNotice(DemoData.ORG_NAME)),
                Triple(mediaDocId, LegalDocumentKind.EXPLICIT_CONSENT to ConsentPurpose.MEDIA, "Fotoğraf ve Video Açık Rıza Metni" to DemoData.mediaConsent(DemoData.ORG_NAME)),
                Triple(healthDocId, LegalDocumentKind.EXPLICIT_CONSENT to ConsentPurpose.HEALTH, "Sağlık Verisi Açık Rıza Metni" to DemoData.healthConsent(DemoData.ORG_NAME)),
            ).forEach { (id, kp, text) ->
                LegalDocuments.insert {
                    it[LegalDocuments.id] = id; it[LegalDocuments.orgId] = orgId; it[kind] = kp.first.name; it[purpose] = kp.second.name
                    it[version] = 1; it[title] = text.first; it[body] = text.second; it[publishedBy] = adminId; it[publishedAt] = published
                }
            }
            data class Decision(val doc: UUID, val user: UUID, val accepted: Boolean)
            val decisions = buildList {
                (listOf(adminId, accountantId, driverId) + teacherIds).forEach { add(Decision(privacyId, it, true)) }
                guardians.filter { it.id != murat.id }.forEach { g ->
                    add(Decision(privacyId, g.id, true))
                    add(Decision(healthDocId, g.id, true))
                    add(Decision(mediaDocId, g.id, g.id !in mediaDeclined))
                }
            }
            ConsentDecisions.batchInsert(decisions) { d ->
                this[ConsentDecisions.id] = UUID.randomUUID(); this[ConsentDecisions.documentId] = d.doc; this[ConsentDecisions.userId] = d.user
                this[ConsentDecisions.accepted] = d.accepted; this[ConsentDecisions.decidedAt] = published.plus(r.nextInt(1, 72), DateTimeUnit.HOUR)
                this[ConsentDecisions.userAgent] = "demo"
            }

            // ---------- Yakın veliler ----------
            // Yalnızca annesi bağlı çocukların bir kısmında ikinci veli bir büyükanne/büyükbaba ya da başka bir yakın
            // (uygulama hesabıyla). Ayrı rastgele kaynak: yukarıdaki demo verisinin sırası bozulmasın.
            val kin = Random(1907)
            val consentDocs = listOf(privacyId, healthDocId, mediaDocId)
            children.filter { it.guardians.size == 1 && it.last != "Çelik" && it.last != "Arslan" }.forEach { c ->
                if (kin.nextInt(100) >= 40) return@forEach
                val p = DemoGuardians.relative(c.last, kin)
                val relative = newGuardian(p.first, p.last, p.relation, usedEmails)
                val phone = DemoGuardians.phone(kin)
                user(relative.id, Role.GUARDIAN, relative.name, relative.email, phone)
                Guardianships.insert { it[Guardianships.userId] = relative.id; it[Guardianships.participantId] = c.id; it[Guardianships.relation] = relative.relation }
                EmergencyContacts.insert {
                    it[EmergencyContacts.id] = UUID.randomUUID(); it[EmergencyContacts.participantId] = c.id; it[EmergencyContacts.position] = 1
                    it[EmergencyContacts.name] = relative.name; it[EmergencyContacts.relation] = relative.relation; it[EmergencyContacts.phone] = phone
                }
                // Fotoğraf rızası vermeyen ailenin yakını da vermez (aile kararı).
                val familyDeclinedMedia = c.guardians.any { it.id in mediaDeclined }
                consentDocs.forEach { doc ->
                    ConsentDecisions.insert {
                        it[ConsentDecisions.id] = UUID.randomUUID(); it[ConsentDecisions.documentId] = doc; it[ConsentDecisions.userId] = relative.id
                        it[ConsentDecisions.accepted] = !(doc == mediaDocId && familyDeclinedMedia)
                        it[ConsentDecisions.decidedAt] = published.plus(kin.nextInt(1, 72), DateTimeUnit.HOUR); it[ConsentDecisions.userAgent] = "demo"
                    }
                }
            }

            // ---------- Yoklama, rapor, teslim ----------
            val absenceReasons = listOf("Ateşi var, evde dinlenecek", "Doktor randevusu", "Aile ziyaretindeyiz", "Hafif soğuk algınlığı")
            val presentDays = mutableMapOf<UUID, MutableSet<LocalDate>>()
            val meals = listOf(MealAmount.ALL, MealAmount.ALL, MealAmount.ALL, MealAmount.MOST, MealAmount.MOST, MealAmount.HALF, MealAmount.LITTLE)
            val moods = listOf(Mood.HAPPY, Mood.HAPPY, Mood.HAPPY, Mood.CALM, Mood.CALM, Mood.TIRED, Mood.UPSET)

            for (day in schoolDays + listOfNotNull(today.takeIf { todayIsSchoolDay })) {
                val isToday = day == today
                for (c in children) {
                    val roll = r.nextInt(100)
                    val teacher = teacherIds[c.groupIndex]
                    val status = when {
                        roll < 5 -> AttendanceStatus.REPORTED_ABSENT
                        roll < 9 -> AttendanceStatus.ABSENT
                        isToday && roll < 22 -> AttendanceStatus.UNKNOWN // Bugün henüz gelmeyenler
                        else -> AttendanceStatus.PRESENT
                    }
                    if (status == AttendanceStatus.UNKNOWN) continue
                    val arrival = at(day, 8, 10 + r.nextInt(55))
                    Attendance.insert {
                        it[participantId] = c.id; it[Attendance.day] = day; it[Attendance.status] = status.name
                        it[checkInAt] = if (status == AttendanceStatus.PRESENT) arrival else null
                        it[guardianNote] = if (status == AttendanceStatus.REPORTED_ABSENT) absenceReasons.random(r) else null
                        it[recordedBy] = if (status == AttendanceStatus.REPORTED_ABSENT) c.guardians.first().id else teacher
                        it[updatedAt] = arrival
                    }
                    if (status != AttendanceStatus.PRESENT) continue
                    presentDays.getOrPut(c.id) { mutableSetOf() } += day

                    val byBus = c.id in busChildIds
                    Handovers.insert {
                        it[id] = UUID.randomUUID(); it[participantId] = c.id; it[Handovers.day] = day; it[type] = HandoverType.ARRIVED.name
                        it[at] = arrival; it[recordedBy] = if (byBus) driverId else teacher
                        it[note] = if (byBus) "Servisle geldi" else null
                    }
                    // Değerler eski sırayla çekilir (demo verisi değişmesin); uyku süresi uyku kaydında da kullanılır.
                    val breakfast = meals.random(r)
                    val lunch = if (!isToday) meals.random(r) else null
                    val snack = if (!isToday) meals.random(r) else null
                    val nap = if (!isToday) listOf(45, 60, 75, 90, 90, 105, 0).random(r) else null
                    val mood = if (!isToday) moods.random(r) else null
                    val teacherNote = if (!isToday && r.nextInt(100) < 45) DemoData.teacherNotes.random(r) else null
                    DailyReports.insert {
                        it[participantId] = c.id; it[DailyReports.day] = day
                        it[DailyReports.breakfast] = breakfast.name
                        if (!isToday) {
                            it[DailyReports.lunch] = lunch?.name
                            it[DailyReports.snack] = snack?.name
                            it[napMinutes] = nap
                            it[DailyReports.mood] = mood?.name
                            it[note] = teacherNote
                        }
                        it[updatedBy] = teacher
                        it[updatedAt] = if (isToday) arrival.plus(70, DateTimeUnit.MINUTE) else at(day, 16, 0)
                    }
                    if (nap != null && nap > 0) {
                        val asleep = at(day, 13, extra.nextInt(20))
                        SleepRecords.insert {
                            it[id] = UUID.randomUUID(); it[participantId] = c.id; it[SleepRecords.day] = day
                            it[startedAt] = asleep; it[endedAt] = asleep.plus(nap, DateTimeUnit.MINUTE)
                            it[recordedBy] = teacher; it[updatedAt] = asleep.plus(nap, DateTimeUnit.MINUTE)
                        }
                    }
                    if (!isToday) {
                        val pickup = c.guardians.random(r)
                        Handovers.insert {
                            it[id] = UUID.randomUUID(); it[participantId] = c.id; it[Handovers.day] = day; it[type] = HandoverType.PICKED_UP.name
                            it[at] = at(day, 16, 30 + r.nextInt(29)); it[personName] = pickup.name; it[relation] = pickup.relation; it[recordedBy] = teacher
                            it[guardianUserId] = pickup.id; it[verified] = true
                        }
                    }
                }
            }

            // ---------- İlaç ----------
            val medPlans = listOf(
                Triple(children.first { it.last == "Çelik" }, "Augmentin şurup", "5 ml") to ("12:30" to "Yemekten sonra verilsin."),
                Triple(children.filter { it.groupIndex == 1 }[3], "Calpol şurup", "5 ml") to ("14:00" to "Ateşi 38°C üzerindeyse."),
                Triple(children.filter { it.groupIndex == 2 }[5], "Ventolin inhaler", "2 puf") to ("10:00" to "Aparatla birlikte uygulanır."),
                Triple(children.filter { it.groupIndex == 0 }[6], "D vitamini damla", "3 damla") to ("09:30" to null),
            )
            medPlans.forEach { (who, when_) ->
                val (child, medName, dosage) = who
                val medId = UUID.randomUUID()
                val start = schoolDays[schoolDays.size - 5]
                Medications.insert {
                    it[id] = medId; it[participantId] = child.id; it[name] = medName; it[Medications.dosage] = dosage
                    it[timeOfDay] = when_.first; it[instructions] = when_.second
                    it[startDate] = start; it[endDate] = today.plus(DatePeriod(days = 5))
                    it[createdBy] = child.guardians.first().id; it[createdAt] = at(start, 7, 45)
                }
                schoolDays.filter { it >= start && it in presentDays[child.id].orEmpty() }.forEach { day ->
                    val (h, m) = when_.first.split(":").map(String::toInt)
                    MedicationDoses.insert {
                        it[medicationId] = medId; it[MedicationDoses.day] = day; it[givenAt] = at(day, h, m + r.nextInt(10))
                        it[givenBy] = teacherIds[child.groupIndex]
                    }
                }
            }

            // ---------- Fotoğraflar ----------
            photos.forEach { p ->
                val created = at(p.day, 10 + r.nextInt(6), r.nextInt(60))
                val author = if (p.wholeSchool) adminId else teacherIds[p.groupIndex]
                Posts.insert {
                    it[id] = p.id; it[Posts.orgId] = orgId; it[caption] = p.caption; it[wholeSchool] = p.wholeSchool
                    it[status] = "READY"; it[uploadedBy] = author; it[createdAt] = created
                }
                if (!p.wholeSchool) PostGroups.insert { it[postId] = p.id; it[groupId] = groupIds[p.groupIndex] }
                p.photos.forEachIndexed { index, photo ->
                    Media.insert {
                        it[id] = photo.id; it[Media.orgId] = orgId; it[postId] = p.id; it[position] = index
                        it[groupId] = if (p.wholeSchool) null else groupIds[p.groupIndex]; it[kind] = MediaKind.PHOTO.name
                        it[storageKey] = photo.key; it[contentType] = "image/jpeg"; it[sizeBytes] = 250_000
                        it[status] = "READY"; it[uploadedBy] = author; it[createdAt] = created
                    }
                }
            }

            // ---------- Duyuru, etkinlik, yemek, anket ----------
            DemoData.announcements.forEachIndexed { i, a ->
                Announcements.insert {
                    it[id] = UUID.randomUUID(); it[Announcements.orgId] = orgId
                    it[groupId] = if (a.orgWide) null else groupIds[i % groupIds.size]
                    it[title] = a.title; it[body] = a.body
                    it[createdBy] = if (a.orgWide) adminId else teacherIds[i % groupIds.size]
                    it[createdAt] = now.minus(a.daysAgo * 24L, DateTimeUnit.HOUR)
                }
            }
            DemoData.events.forEachIndexed { i, e ->
                val eventId = UUID.randomUUID()
                val groupIndex = i % groupIds.size
                val day = today.plus(DatePeriod(days = e.inDays))
                Events.insert {
                    it[id] = eventId; it[Events.orgId] = orgId; it[groupId] = if (e.orgWide) null else groupIds[groupIndex]
                    it[title] = e.title; it[description] = e.description
                    it[startsAt] = at(day, e.hour, 0); it[endsAt] = at(day, e.hour + e.durationHours, 0)
                    it[location] = e.location; it[requiresConsent] = e.consent; it[coverPreset] = e.cover?.name
                    it[createdBy] = if (e.orgWide) adminId else teacherIds[groupIndex]; it[createdAt] = now.minus(48, DateTimeUnit.HOUR)
                }
                if (e.consent) {
                    children.filter { e.orgWide || it.groupIndex == groupIndex }.filter { r.nextInt(100) < 65 }.forEach { c ->
                        EventConsents.insert {
                            it[EventConsents.eventId] = eventId; it[participantId] = c.id
                            it[decision] = (if (r.nextInt(100) < 90) ConsentDecision.APPROVED else ConsentDecision.DECLINED).name
                            it[decidedBy] = c.guardians.first().id; it[decidedAt] = now.minus(r.nextLong(1, 40), DateTimeUnit.HOUR)
                        }
                    }
                }
            }
            val monthStart = LocalDate(today.year, today.month, 1)
            val menuDays = generateSequence(monthStart) { it.plus(DatePeriod(days = 1)) }
                .takeWhile { it < monthStart.plus(DatePeriod(months = 2)) }
                .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }.toList()
            MenuDays.batchInsert(menuDays.withIndex()) { (i, day) ->
                val m = DemoData.menus[i % DemoData.menus.size]
                this[MenuDays.orgId] = orgId; this[MenuDays.day] = day
                this[MenuDays.breakfast] = m.breakfast; this[MenuDays.lunch] = m.lunch; this[MenuDays.snack] = m.snack
            }
            DemoData.polls.forEachIndexed { i, p ->
                val pollId = UUID.randomUUID()
                Polls.insert {
                    it[id] = pollId; it[Polls.orgId] = orgId; it[groupId] = if (p.orgWide) null else groupIds[0]
                    it[question] = p.question; it[kind] = (if (p.multiple) PollKind.MULTIPLE else PollKind.SINGLE).name; it[allowComment] = !p.orgWide
                    it[closesAt] = now.plus((7 + i * 3) * 24L, DateTimeUnit.HOUR)
                    it[createdBy] = if (p.orgWide) adminId else teacherIds[0]; it[createdAt] = now.minus((i + 1) * 30L, DateTimeUnit.HOUR)
                }
                val optionIds = p.options.map { UUID.randomUUID() }
                PollOptions.batchInsert(p.options.indices.toList()) { j ->
                    this[PollOptions.id] = optionIds[j]; this[PollOptions.pollId] = pollId; this[PollOptions.text] = p.options[j]; this[PollOptions.position] = j
                }
                val voters = guardians.filter { g -> p.orgWide || children.any { it.groupIndex == 0 && g in it.guardians } }
                    .filter { it.id != ayse.id && r.nextInt(100) < 60 }
                PollVotes.batchInsert(voters.flatMap { v ->
                    val picks = if (p.multiple) optionIds.shuffled(r).take(1 + r.nextInt(2)) else listOf(optionIds[(r.nextInt(100) / 40).coerceAtMost(optionIds.size - 1)])
                    picks.map { v.id to it }
                }) { (voter, option) ->
                    this[PollVotes.pollId] = pollId; this[PollVotes.optionId] = option; this[PollVotes.userId] = voter
                    this[PollVotes.votedAt] = now.minus(r.nextLong(1, 30), DateTimeUnit.HOUR)
                }
            }

            // ---------- Mesajlar ----------
            val threadChildren = listOf(
                children.first { it.last == "Çelik" && it.groupIndex == 0 },
                children.first { it.groupIndex == 1 && it.last != "Arslan" },
                children.first { it.groupIndex == 2 && it.last != "Çelik" },
                children.first { it.last == "Çelik" && it.groupIndex == 2 },
            )
            DemoData.conversations.forEachIndexed { i, lines ->
                val child = threadChildren[i]
                val guardian = child.guardians.first()
                val teacher = teacherIds[child.groupIndex]
                val threadId = UUID.randomUUID()
                var t = now.minus((i * 20L + 30), DateTimeUnit.HOUR)
                Threads.insert { it[id] = threadId; it[Threads.orgId] = orgId; it[participantId] = child.id; it[guardianId] = guardian.id; it[createdAt] = t }
                lines.forEach { (who, text) ->
                    t = t.plus(r.nextLong(8, 95), DateTimeUnit.MINUTE)
                    val at = t
                    Messages.insert {
                        it[id] = UUID.randomUUID(); it[Messages.threadId] = threadId; it[senderId] = if (who == "G") guardian.id else teacher
                        it[body] = text; it[createdAt] = at
                    }
                }
                // Öğretmen hepsini okudu; velinin son mesajı (varsa) okunmamış görünsün diye veli bir önceki mesaja kadar okudu.
                ThreadReads.insert { it[ThreadReads.threadId] = threadId; it[userId] = teacher; it[lastReadAt] = t }
                ThreadReads.insert { it[ThreadReads.threadId] = threadId; it[userId] = guardian.id; it[lastReadAt] = t.minus(1, DateTimeUnit.MINUTE) }
            }

            // ---------- Aidat: aylık plan, son dört ayın borçları ve ödemeleri ----------
            val fees = Random(777)
            val planOf = children.associate { c ->
                // Kardeş indirimi ve farklı ödeme günleri, özet ekranlarında çeşitlilik olsun diye.
                c.id to ((if (fees.nextInt(100) < 15) 1_300_000L else 1_450_000L) to listOf(5, 5, 5, 10, 15).random(fees))
            }
            FeePlans.batchInsert(children) { c ->
                val (amount, dueDay) = planOf.getValue(c.id)
                this[FeePlans.participantId] = c.id; this[FeePlans.amountKurus] = amount; this[FeePlans.dueDay] = dueDay
                this[FeePlans.startMonth] = monthStart.minus(DatePeriod(months = 3)); this[FeePlans.updatedBy] = accountantId
                this[FeePlans.updatedAt] = at(monthStart.minus(DatePeriod(months = 3)), 9, 0)
            }
            val payments = mutableListOf<Triple<UUID, Long, LocalDate>>()
            for (back in 3 downTo 0) {
                val month = monthStart.minus(DatePeriod(months = back))
                val periodId = UUID.randomUUID()
                FeePeriods.insert {
                    it[id] = periodId; it[FeePeriods.orgId] = orgId; it[name] = "${FeeMonth.title(month)} aidatı"
                    it[amountKurus] = 0; it[dueDate] = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
                    it[createdAt] = at(month, 9, 0); it[FeePeriods.month] = month
                }
                val paidRatio = when (back) { 0 -> 55; 1 -> 82; else -> 97 }
                children.forEach { c ->
                    val (amount, dueDay) = planOf.getValue(c.id)
                    val due = LocalDate(month.year, month.month, dueDay)
                    val chargeId = UUID.randomUUID()
                    FeeCharges.insert {
                        it[id] = chargeId; it[FeeCharges.periodId] = periodId; it[participantId] = c.id
                        it[amountKurus] = amount; it[dueDate] = due
                    }
                    val forcedUnpaid = back == 1 && c.last == "Çelik" && c.groupIndex == 2 // Veli ekranında gecikmiş aidat görünsün
                    val roll = fees.nextInt(100)
                    val paidOn = due.minus(DatePeriod(days = fees.nextInt(0, 6))).coerceAtMost(today)
                    when {
                        forcedUnpaid -> Unit
                        roll < paidRatio -> payments += Triple(chargeId, amount, paidOn)
                        // Bir kısmı yarısını ödemiş olsun (kısmi ödeme).
                        roll < paidRatio + 8 -> payments += Triple(chargeId, amount / 2, paidOn)
                    }
                }
            }
            FeePayments.batchInsert(payments) { (chargeId, amount, paidOn) ->
                this[FeePayments.id] = UUID.randomUUID(); this[FeePayments.chargeId] = chargeId
                this[FeePayments.amountKurus] = amount; this[FeePayments.paidOn] = paidOn
                this[FeePayments.method] = listOf(PaymentMethod.TRANSFER, PaymentMethod.TRANSFER, PaymentMethod.CARD, PaymentMethod.CASH).random(fees).name
                this[FeePayments.recordedBy] = accountantId; this[FeePayments.recordedAt] = at(paidOn, 11, fees.nextInt(60)).coerceAtMost(now)
            }

            // ---------- Gelişim: geçen ay her çocuk için bir değerlendirme ----------
            val development = Random(99)
            val assessedOn = generateSequence(monthStart.minus(DatePeriod(months = 1)).plus(DatePeriod(days = 14))) { it.plus(DatePeriod(days = 1)) }
                .first { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
            children.forEach { c ->
                val id = UUID.randomUUID()
                DevelopmentAssessments.insert {
                    it[DevelopmentAssessments.id] = id; it[participantId] = c.id; it[DevelopmentAssessments.assessedOn] = assessedOn
                    it[assessedBy] = teacherIds[c.groupIndex]; it[updatedAt] = at(assessedOn, 15, 30)
                }
                DevelopmentItems.batchInsert(DevelopmentDomain.entries) { domain ->
                    val level = DevelopmentLevel.entries[(development.nextInt(100)).let { r -> when { r < 10 -> 0; r < 45 -> 1; r < 90 -> 2; else -> 3 } }]
                    this[DevelopmentItems.assessmentId] = id; this[DevelopmentItems.domain] = domain.name; this[DevelopmentItems.level] = level.name
                    this[DevelopmentItems.note] = if (level == DevelopmentLevel.EMERGING) "Evde de birlikte çalışabiliriz" else null
                }
            }
            MessageTemplates.batchInsert(DemoData.feeTemplates) { t ->
                this[MessageTemplates.id] = UUID.randomUUID(); this[MessageTemplates.orgId] = orgId
                this[MessageTemplates.title] = t.title; this[MessageTemplates.body] = t.body
                this[MessageTemplates.category] = TemplateCategory.FEE.name; this[MessageTemplates.createdBy] = accountantId
            }
            MessageTemplates.batchInsert(DemoData.generalTemplates) { t ->
                this[MessageTemplates.id] = UUID.randomUUID(); this[MessageTemplates.orgId] = orgId
                this[MessageTemplates.title] = t.title; this[MessageTemplates.body] = t.body
                this[MessageTemplates.category] = TemplateCategory.GENERAL.name; this[MessageTemplates.createdBy] = teacherIds[0]
            }

            // ---------- Bülten, belge, veli onayı, yazılı anket ----------
            val monthTitle = FeeMonth.title(monthStart)
            listOf(BulletinStatus.PUBLISHED, BulletinStatus.DRAFT).forEachIndexed { i, status ->
                val created = now.minus((i + 2) * 24L, DateTimeUnit.HOUR)
                Bulletins.insert {
                    it[id] = UUID.randomUUID(); it[Bulletins.orgId] = orgId; it[groupId] = null
                    it[title] = if (i == 0) "$monthTitle bülteni" else "Yılbaşı özel sayısı"
                    it[periodLabel] = monthTitle; it[summary] = if (i == 0) "Kış teması, ritim çalışmaları ve yeni yıl kutlaması" else null
                    it[body] = DemoData.bulletinBody; it[Bulletins.status] = status.name
                    it[publishedAt] = if (status == BulletinStatus.PUBLISHED) created else null
                    it[createdBy] = adminId; it[createdAt] = created; it[updatedAt] = created
                }
            }
            Documents.insert {
                it[id] = documentId; it[Documents.orgId] = orgId; it[title] = "Kurum yönetmeliği 2026-2027"
                it[description] = "Giriş-çıkış saatleri, hastalık durumunda yapılacaklar ve iletişim kuralları"
                it[fileName] = "kurum-yonetmeligi.pdf"; it[contentType] = "application/pdf"; it[sizeBytes] = documentBytes.size.toLong()
                it[storageKey] = documentKey; it[status] = "READY"; it[createdBy] = adminId; it[createdAt] = now.minus(10 * 24L, DateTimeUnit.HOUR)
            }
            val approvalId = UUID.randomUUID()
            ApprovalRequests.insert {
                it[id] = approvalId; it[ApprovalRequests.orgId] = orgId; it[groupId] = groupIds[0]; it[kind] = ApprovalKind.TRIP.name
                it[title] = "Bilim merkezi gezisi"; it[description] = "Sınıfımızla servisle bilim merkezine gideceğiz. Öğle yemeği okulda yenecek."
                it[dueDate] = today.plus(DatePeriod(days = 10)); it[createdBy] = teacherIds[0]; it[createdAt] = now.minus(30, DateTimeUnit.HOUR)
            }
            val firstGroup = children.filter { it.groupIndex == 0 }
            ApprovalResponses.batchInsert(firstGroup.filter { it.last != "Çelik" }.shuffled(r).take(firstGroup.size / 2)) { c ->
                this[ApprovalResponses.approvalId] = approvalId; this[ApprovalResponses.participantId] = c.id
                this[ApprovalResponses.decision] = if (r.nextInt(10) == 0) ConsentDecision.DECLINED.name else ConsentDecision.APPROVED.name
                this[ApprovalResponses.decidedBy] = c.guardians.first().id; this[ApprovalResponses.decidedAt] = now.minus(r.nextLong(1, 24), DateTimeUnit.HOUR)
            }
            val textPoll = UUID.randomUUID()
            Polls.insert {
                it[id] = textPoll; it[Polls.orgId] = orgId; it[groupId] = groupIds[1]
                it[question] = "Çocuğunuzun en sevdiği şarkı hangisi? Sınıf listemize ekleyelim."
                it[kind] = PollKind.TEXT.name; it[allowComment] = false; it[closesAt] = now.plus(14 * 24L, DateTimeUnit.HOUR)
                it[createdBy] = teacherIds[1]; it[createdAt] = now.minus(20, DateTimeUnit.HOUR)
            }
            PollComments.batchInsert(children.filter { it.groupIndex == 1 }.distinctBy { it.guardians.first().id }.take(3)) { c ->
                this[PollComments.pollId] = textPoll; this[PollComments.userId] = c.guardians.first().id
                this[PollComments.body] = listOf("Mini mini bir kuş", "Daha dün annemizin", "Arı vız vız").random(r)
                this[PollComments.createdAt] = now.minus(r.nextLong(1, 18), DateTimeUnit.HOUR)
            }

            // ---------- Velinin bildirim kutusu ----------
            val defne = children.first { it.last == "Çelik" && it.groupIndex == 0 }
            listOf(
                Triple("handover", "${defne.first} okula ulaştı", "Teslim alan: ${DemoData.groups[0].teacher.name}") to 2L,
                Triple("media", "Yeni fotoğraf", "${defne.first} için yeni bir fotoğraf paylaşıldı") to 5L,
                Triple("medication_given", "İlaç verildi", "${defne.name}: Augmentin şurup 5 ml, ${DemoData.groups[0].teacher.name} tarafından verildi") to 26L,
                Triple("announcement", DemoData.announcements[0].title, DemoData.announcements[0].body.take(140)) to 24L,
                Triple("event", "Yeni etkinlik: ${DemoData.events[0].title}", "İzin formunu onaylamayı unutmayın.") to 48L,
            ).forEachIndexed { i, (n, hoursAgo) ->
                Notifications.insert {
                    it[id] = UUID.randomUUID(); it[userId] = ayse.id; it[type] = n.first; it[title] = n.second; it[body] = n.third
                    it[data] = """{"participantId":"${defne.id}"}"""; it[createdAt] = now.minus(hoursAgo, DateTimeUnit.HOUR)
                    it[readAt] = if (i >= 3) now.minus(hoursAgo - 1, DateTimeUnit.HOUR) else null
                }
            }
        }
    }

    /** Her sınıfa 14 çocuk. Çelik kardeşler Papatyalar ve Laleler'de, Arslan ailesi Gelincikler'de. */
    private fun buildChildren(): List<Child> {
        val surnames = ArrayDeque(DemoData.surnames.filter { it != "Çelik" && it != "Arslan" }.shuffled(r))
        return DemoData.groups.indices.flatMap { gi ->
            val girls = DemoData.girlNames.shuffled(r).iterator()
            val boys = DemoData.boyNames.shuffled(r).iterator()
            (0 until 14).map { i ->
                val (first, last) = when {
                    gi == 0 && i == 0 -> "Defne" to "Çelik"
                    gi == 2 && i == 0 -> "Can" to "Çelik"
                    gi == 1 && i == 0 -> "Kerem" to "Arslan"
                    else -> (if (i % 2 == 0) girls.next() else boys.next()) to surnames.removeFirst()
                }
                Child(UUID.randomUUID(), gi, first, last)
            }.distinctBy { it.first }
        }
    }

    private fun newGuardian(first: String, last: String, relation: String, used: MutableSet<String>): Guardian {
        val base = "${slug(first)}.${slug(last)}"
        val email = generateSequence(1) { it + 1 }.map { n -> if (n == 1) "$base@ornek.test" else "$base$n@ornek.test" }.first { it !in used }
        used += email
        return Guardian(UUID.randomUUID(), "$first $last", relation, email)
    }

    private fun slug(text: String) = text.lowercase()
        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i').replace('ö', 'o').replace('ş', 's').replace('ü', 'u').replace("i̇", "i")
}
