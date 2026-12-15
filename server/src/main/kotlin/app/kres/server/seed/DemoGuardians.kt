package app.kres.server.seed

import app.kres.server.auth.Passwords
import app.kres.server.config.AppConfig
import app.kres.server.config.AppEnv
import app.kres.server.core.AccountStore
import app.kres.server.core.Policy
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.shared.model.Role
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.plus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.lowerCase
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.random.Random

/**
 * Demo kurumlarındaki çocukların velileri ve yakınları (yalnızca yerel geliştirme).
 *
 * - Veli: uygulama hesabı olan, çocuğa bağlı kişi (anne, baba, bazen büyükanne/büyükbaba ya da başka bir yakın).
 *   Personelin "Veliler" sayfasında görünür, çocuğu teslim alabilir. Şifre [DemoData.PASSWORD].
 * - Yalnızca iletişim kişisi: hesabı olmayan yakın; "teslim alabilecek kişiler" listesinde durur (alma yetkisi).
 * - Acil durum kişileri: çocuğun velileri; ilk sıradaki birincil iletişim kişisidir.
 *
 * [topUp] daha önce kurulmuş yerel demo veritabanlarını tamamlar: velisi hiç olmayan çocuklara veli ekler.
 * Yalnızca LOCAL + SEED_DEMO_DATA=true iken ve yalnızca iki demo kurumunda (kısa adı ve demo müdür hesabıyla
 * tanınır) çalışır; tekrar çalışınca bir şey eklemez. Velisi müdür tarafından ayrılmış çocuğa dokunmaz.
 */
object DemoGuardians {
    private val log = LoggerFactory.getLogger(DemoGuardians::class.java)

    /** Demo kurumlar: kısa ad → o kurumun demo müdür hesabı. Kurum ancak ikisi birlikte tutarsa demo sayılır. */
    val DEMO_ORGS = mapOf(DemoData.ORG_SLUG to DemoData.admin.email, "lale" to "mudur@lale.test")

    /**
     * Hayali cep numarası: "0500" öneki Türkiye'de bir operatöre tahsis edilmemiştir, gerçek bir hatta denk gelmez.
     * Biçim mevcut demo verisiyle aynıdır (05xx xxx xx xx).
     */
    fun phone(r: Random) = "0500 ${100 + r.nextInt(900)} ${10 + r.nextInt(90)} ${10 + r.nextInt(90)}"

    data class Person(val first: String, val last: String, val relation: String) {
        val name get() = "$first $last"
    }

    private val grandmothers = listOf("Nermin", "Gülay", "Sevim", "Hatice", "Emine", "Saadet", "Nurten", "Fadime", "Şükran", "Leman")
    private val grandfathers = listOf("Hasan", "Ali", "Mustafa", "Yaşar", "Kemal", "İsmail", "Rıza", "Nihat")
    private val pickupNotes = listOf("Kimlikle teslim", "Salı ve perşembe günleri alır", "Okul servisi olmayan günlerde alır", null, null)

    /**
     * Çocuğun bir yakını. Babaanne, dede ve amca çocuğun soyadını taşır; anneanne ve teyze anne tarafındandır,
     * soyadı farklıdır.
     */
    fun relative(childLast: String, r: Random): Person {
        val otherSurname = DemoData.surnames.filter { it != childLast }.random(r)
        return when (r.nextInt(6)) {
            0 -> Person(grandmothers.random(r), otherSurname, "Anneanne")
            1 -> Person(grandmothers.random(r), childLast, "Babaanne")
            2 -> Person(grandfathers.random(r), childLast, "Dede")
            3 -> Person(DemoData.motherNames.random(r), otherSurname, "Teyze")
            4 -> Person(DemoData.motherNames.random(r), otherSurname, "Hala")
            else -> Person(DemoData.fatherNames.random(r), childLast, "Amca")
        }
    }

    /** Velisi olmayan bir çocuk için 1–2 veli ve (bazen) hesabı olmayan bir teslim kişisi. */
    data class Plan(val guardians: List<Person>, val pickup: Person?, val pickupNote: String?)

    fun plan(childLast: String, r: Random): Plan {
        val mother = Person(DemoData.motherNames.random(r), childLast, "Anne")
        val father = Person(DemoData.fatherNames.random(r), childLast, "Baba")
        val roll = r.nextInt(100)
        val guardians = when {
            roll < 55 -> listOf(mother, father)
            roll < 72 -> listOf(mother)
            roll < 88 -> listOf(mother, relative(childLast, r))
            else -> listOf(father)
        }
        val pickup = if (r.nextInt(100) < 40) relative(childLast, r).takeIf { p -> guardians.none { it.relation == p.relation } } else null
        return Plan(guardians, pickup, pickup?.let { pickupNotes.random(r) })
    }

    /** "ayse.kaya@ornek.test"; doluysa sonuna sayı eklenir. */
    fun freeEmail(first: String, last: String, taken: (String) -> Boolean): String {
        val base = "${slug(first)}.${slug(last)}"
        return generateSequence(1) { it + 1 }.map { n -> if (n == 1) "$base@ornek.test" else "$base$n@ornek.test" }.first { !taken(it) }
    }

    private fun slug(text: String) = text.lowercase()
        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i').replace('ö', 'o').replace('ş', 's').replace('ü', 'u').replace("i̇", "i")

    /** Top-up yalnızca yerelde ve demo verisi açıkken çalışabilir (canlıda AppConfig bu ayarı zaten reddeder). */
    fun allowed(config: AppConfig): Boolean = config.env == AppEnv.LOCAL && config.seedDemoData

    /** Demo kurumların kimlikleri: kısa adı tutan ve demo müdür hesabı o kurumda yönetici olan kurumlar. */
    fun demoOrgIds(): List<UUID> = DEMO_ORGS.mapNotNull { (slug, adminEmail) ->
        val orgId = Organizations.select(Organizations.id).where { Organizations.slug eq slug }.singleOrNull()?.get(Organizations.id)
            ?: return@mapNotNull null
        val hasDemoAdmin = !Users.join(Accounts, org.jetbrains.exposed.sql.JoinType.INNER, Users.accountId, Accounts.id)
            .selectAll()
            .where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) and (Accounts.email.lowerCase() eq adminEmail.lowercase()) }
            .empty()
        orgId.takeIf { hasDemoAdmin }
    }

    /**
     * Demo kurumlarında velisi olmayan çocuklara veli ekler; eklenen veli sayısını döner. Yerel/demo modu dışında
     * hiçbir şey yapmaz. Aynı çocuk ikinci çalıştırmada velili olduğu için atlanır.
     */
    suspend fun topUp(s: Services): Int {
        if (!allowed(s.config)) {
            log.debug("Demo veli tamamlama atlandı: yalnızca yerel ortamda SEED_DEMO_DATA=true iken çalışır")
            return 0
        }
        val hash by lazy { Passwords.hash(DemoData.PASSWORD) }
        val added = dbQuery {
            val now = s.clock.now()
            demoOrgIds().sumOf { orgId -> topUpOrg(orgId, { hash }, now) }
        }
        if (added > 0) log.info("Demo verisi tamamlandı: velisi olmayan çocuklara {} veli eklendi", added)
        return added
    }

    private fun topUpOrg(orgId: UUID, hash: () -> String, now: Instant): Int {
        val slug = Organizations.select(Organizations.slug).where { Organizations.id eq orgId }.single()[Organizations.slug].orEmpty()
        val children = Participants.selectAll()
            .where { (Participants.orgId eq orgId) and Participants.deletedAt.isNull() }
            .toList()
        if (children.isEmpty()) return 0
        val ids = children.map { it[Participants.id] }
        val linked = Guardianships.select(Guardianships.participantId).where { Guardianships.participantId inList ids }
            .map { it[Guardianships.participantId] }.toSet()
        // Velisi müdür tarafından ayrılmış çocuk bilinçli olarak velisizdir: ona dokunulmaz.
        val ended = EndedGuardianships.select(EndedGuardianships.participantId).where { EndedGuardianships.participantId inList ids }
            .map { it[EndedGuardianships.participantId] }.toSet()
        val missing = children
            .filter { it[Participants.id] !in linked && it[Participants.id] !in ended }
            .sortedWith(compareBy({ it[Participants.firstName] }, { it[Participants.lastName] }))
        if (missing.isEmpty()) return 0
        val documents = Policy.currentDocuments(orgId).map { it[LegalDocuments.id] }
        var added = 0
        missing.forEach { child ->
            val childId = child[Participants.id]
            val last = child[Participants.lastName]
            // Aynı çocuk her veritabanında aynı velileri alır (ad, yakınlık, numara).
            val r = Random("$slug/${child[Participants.firstName]} $last".hashCode())
            val plan = plan(last, r)
            val guardianIds = plan.guardians.map { p ->
                val phone = phone(r)
                val email = freeEmail(p.first, p.last) { AccountStore.emailTaken(it) }
                val userId = AccountStore.createWithMembership(orgId, Role.GUARDIAN, p.name, email, phone, hash(), now)
                Guardianships.insert { it[Guardianships.userId] = userId; it[participantId] = childId; it[relation] = p.relation }
                // KVKK metinleri onaylı: demo velisi girişte onay ekranına takılmasın.
                documents.forEach { doc ->
                    ConsentDecisions.insert {
                        it[id] = UUID.randomUUID(); it[documentId] = doc; it[ConsentDecisions.userId] = userId; it[accepted] = true
                        it[decidedAt] = now.plus(r.nextInt(1, 60), DateTimeUnit.MINUTE); it[userAgent] = "demo"
                    }
                }
                added++
                Triple(userId, p, phone)
            }
            if (EmergencyContacts.selectAll().where { EmergencyContacts.participantId eq childId }.empty()) {
                guardianIds.forEachIndexed { i, (_, p, phone) ->
                    EmergencyContacts.insert {
                        it[id] = UUID.randomUUID(); it[participantId] = childId; it[position] = i
                        it[name] = p.name; it[relation] = p.relation; it[EmergencyContacts.phone] = phone
                    }
                }
            }
            val pickup = plan.pickup
            if (pickup != null && PickupPeople.selectAll().where { PickupPeople.participantId eq childId }.empty()) {
                PickupPeople.insert {
                    it[id] = UUID.randomUUID(); it[participantId] = childId; it[name] = pickup.name; it[relation] = pickup.relation
                    it[PickupPeople.phone] = phone(r); it[note] = plan.pickupNote; it[active] = true
                    it[createdBy] = guardianIds.first().first; it[createdAt] = now
                }
            }
        }
        return added
    }
}
