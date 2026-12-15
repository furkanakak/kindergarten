package app.kres.server

import org.flywaydb.core.Flyway
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.*

/**
 * Veri dönüştüren göçlerin doğrudan testi: boş bir veritabanı eski şemaya (V8) kurulur, eski biçimde veri yazılır,
 * sonra bütün göçler uygulanıp verinin yeni yerine doğru taşındığı denetlenir. Canlıdaki kurumların verisi bu
 * adımlardan geçer; yalnızca yeni şemayla yazılan testler bunları hiç çalıştırmaz.
 */
class MigrationsTest {

    private val config = TestServer.services.config.database
    private val baseUrl = "jdbc:postgresql://localhost:${config.embeddedPort}"

    private fun <T> withFreshDatabase(block: (url: String) -> T): T {
        val name = "goc_${System.nanoTime()}"
        DriverManager.getConnection("$baseUrl/postgres", config.user, config.password).use { it.createStatement().execute("CREATE DATABASE $name") }
        try {
            return block("$baseUrl/$name")
        } finally {
            DriverManager.getConnection("$baseUrl/postgres", config.user, config.password).use {
                it.createStatement().execute("DROP DATABASE IF EXISTS $name WITH (FORCE)")
            }
        }
    }

    private fun migrate(url: String, target: String? = null) {
        Flyway.configure()
            .dataSource(url, config.user, config.password)
            .locations("classpath:db/migration")
            .apply { if (target != null) target(target) }
            .load()
            .migrate()
    }

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.rows(sql: String): List<List<Any?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val n = rs.metaData.columnCount
            buildList { while (rs.next()) add((1..n).map { rs.getObject(it) }) }
        }
    }

    @Test
    fun `eski alerji metni, odeme isaretleri ve anket tipi yeni yerine tasinir`() = withFreshDatabase { url ->
        migrate(url, target = "8")
        val org = UUID.randomUUID(); val group = UUID.randomUUID(); val teacher = UUID.randomUUID()
        val withAllergies = UUID.randomUUID(); val blankAllergies = UUID.randomUUID(); val noAllergies = UUID.randomUUID()
        val period = UUID.randomUUID(); val paidCharge = UUID.randomUUID(); val openCharge = UUID.randomUUID()
        val single = UUID.randomUUID(); val multiple = UUID.randomUUID()

        DriverManager.getConnection(url, config.user, config.password).use { c ->
            c.exec("INSERT INTO organizations (id, name, timezone) VALUES ('$org', 'Eski Kreş', 'Europe/Istanbul')")
            c.exec("INSERT INTO groups (id, org_id, name) VALUES ('$group', '$org', 'Papatyalar')")
            c.exec("INSERT INTO users (id, org_id, role, display_name, email, password_hash) VALUES ('$teacher', '$org', 'TEACHER', 'Öğretmen', 'ogretmen@eski.test', 'hash-1')")
            // Serbest metin alerji: virgülle ayrılmış, boşluklu ve boş parçalı.
            c.exec(
                """INSERT INTO participants (id, org_id, group_id, first_name, last_name, allergies) VALUES
                   ('$withAllergies', '$org', '$group', 'Ela', 'Kaya', ' Fıstık ,süt,, yumurta '),
                   ('$blankAllergies', '$org', '$group', 'Can', 'Ak', '  '),
                   ('$noAllergies', '$org', '$group', 'Ali', 'Er', NULL)""",
            )
            c.exec("INSERT INTO fee_periods (id, org_id, name, amount_kurus, due_date) VALUES ('$period', '$org', 'Ocak', 500000, '2026-01-10')")
            // 2026-01-05 22:30 UTC = İstanbul'da 6 Ocak: ödeme günü kurumun saat dilimine göre yazılmalı.
            c.exec(
                """INSERT INTO fee_charges (id, period_id, participant_id, amount_kurus, paid_at, payment_note, recorded_by) VALUES
                   ('$paidCharge', '$period', '$withAllergies', 500000, '2026-01-05T22:30:00Z', 'Elden alındı', '$teacher'),
                   ('$openCharge', '$period', '$noAllergies', 500000, NULL, NULL, NULL)""",
            )
            c.exec(
                """INSERT INTO polls (id, org_id, group_id, question, multiple_choice, created_by) VALUES
                   ('$single', '$org', '$group', 'Tek seçim?', FALSE, '$teacher'),
                   ('$multiple', '$org', '$group', 'Çok seçim?', TRUE, '$teacher')""",
            )
        }

        migrate(url)

        DriverManager.getConnection(url, config.user, config.password).use { c ->
            // Alerjiler: her dolu parça sırasıyla ayrı bir kayıt, kırpılmış; boş metin kayıt üretmez.
            val allergies = c.rows("SELECT participant_id, position, name, severity FROM health_allergies ORDER BY participant_id, position")
            assertEquals(
                listOf(listOf(0, "Fıstık"), listOf(1, "süt"), listOf(3, "yumurta")),
                allergies.filter { it[0] == withAllergies }.map { listOf(it[1], it[2]) },
            )
            assertTrue(allergies.all { it[3] == "MODERATE" })
            assertTrue(allergies.none { it[0] == blankAllergies || it[0] == noAllergies })
            assertEquals(listOf(listOf<Any?>(withAllergies)), c.rows("SELECT participant_id FROM health_cards"))
            assertTrue(c.rows("SELECT 1 FROM information_schema.columns WHERE table_name = 'participants' AND column_name = 'allergies'").isEmpty())

            // Ödeme: "ödendi" işareti tam tutarlı tek ödeme olur; not ve kaydeden korunur; açık borç ödeme üretmez.
            val payments = c.rows("SELECT charge_id, amount_kurus, paid_on::text, method, note, recorded_by, cancelled_at FROM fee_payments")
            assertEquals(1, payments.size)
            val (charge, amount, paidOn, method, note, by, cancelled) = payments.single()
            assertEquals(paidCharge, charge)
            assertEquals(500000L, amount)
            assertEquals("2026-01-06", paidOn)
            assertNull(method)
            assertEquals("Elden alındı", note)
            assertEquals(teacher, by)
            assertNull(cancelled)

            // Hesap: her eski kullanıcı kendi hesabını alır; e-posta ve şifre hesaba taşınır, üyelikte şifre kalmaz.
            assertEquals(listOf(listOf<Any?>(teacher, "ogretmen@eski.test", "hash-1")), c.rows("SELECT id, email, password_hash FROM accounts"))
            assertEquals(listOf(listOf<Any?>(teacher)), c.rows("SELECT account_id FROM users"))
            assertTrue(c.rows("SELECT 1 FROM information_schema.columns WHERE table_name = 'users' AND column_name = 'password_hash'").isEmpty())

            // Anket: eski çoklu seçim bayrağı türe dönüşür; yeni alanlar güvenli varsayılanda.
            val polls = c.rows("SELECT id, kind, anonymous FROM polls").associate { it[0] to (it[1] to it[2]) }
            assertEquals("SINGLE" to false, polls[single])
            assertEquals("MULTIPLE" to false, polls[multiple])
        }
    }

    @Test
    fun `cocuk basina davetler veli basina davete toplanir`() = withFreshDatabase { url ->
        migrate(url, target = "16")
        val org = UUID.randomUUID(); val group = UUID.randomUUID(); val admin = UUID.randomUUID()
        val defne = UUID.randomUUID(); val can = UUID.randomUUID(); val ela = UUID.randomUUID()
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            c.exec("INSERT INTO organizations (id, name, timezone) VALUES ('$org', 'Eski Kreş', 'Europe/Istanbul')")
            c.exec("INSERT INTO groups (id, org_id, name) VALUES ('$group', '$org', 'Papatyalar')")
            c.exec("INSERT INTO accounts (id, display_name, email, password_hash) VALUES ('$admin', 'Müdür', 'mudur@eski.test', 'h')")
            c.exec("INSERT INTO users (id, org_id, account_id, role, display_name, email) VALUES ('$admin', '$org', '$admin', 'ADMIN', 'Müdür', 'mudur@eski.test')")
            c.exec(
                """INSERT INTO participants (id, org_id, group_id, first_name, last_name) VALUES
                   ('$defne', '$org', '$group', 'Defne', 'A'), ('$can', '$org', '$group', 'Can', 'A'), ('$ela', '$org', '$group', 'Ela', 'B')""",
            )
            // Eski kural: aynı annenin iki çocuğuna iki ayrı açık davet; başka bir velinin kullanılmış daveti.
            c.exec(
                """INSERT INTO invites (code, org_id, participant_id, relation, created_by, created_at, expires_at, phone, used_at) VALUES
                   ('ESKI0001', '$org', '$defne', 'Anne', '$admin', now() - interval '2 days', now() + interval '5 days', '+905551112233', NULL),
                   ('ESKI0002', '$org', '$can', 'Anne', '$admin', now() - interval '1 day', now() + interval '5 days', '+905551112233', NULL),
                   ('ESKI0003', '$org', '$ela', 'Baba', '$admin', now() - interval '3 days', now() + interval '5 days', '+905559998877', now())""",
            )
        }
        migrate(url)
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            val children = c.rows("SELECT code, participant_id::text, relation FROM invite_children ORDER BY code, relation")
                .groupBy({ it[0] as String }) { (it[1] as String) to (it[2] as String) }
            // En yeni davet iki kardeşi de kapsar; eski davet iptal olur ama geçmişi kalır.
            assertEquals(setOf(defne.toString() to "Anne", can.toString() to "Anne"), children.getValue("ESKI0002").toSet())
            assertEquals(listOf(defne.toString() to "Anne"), children.getValue("ESKI0001"))
            assertEquals(listOf(ela.toString() to "Baba"), children.getValue("ESKI0003"))
            val canceled = c.rows("SELECT code FROM invites WHERE canceled_at IS NOT NULL").map { it[0] }
            assertEquals(listOf<Any?>("ESKI0001"), canceled)
        }
    }

    @Test
    fun `bos veritabanina butun gocler hatasiz uygulanir`() = withFreshDatabase { url ->
        migrate(url)
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            val version = c.rows("SELECT max(installed_rank), bool_and(success) FROM flyway_schema_history").single()
            assertEquals(true, version[1])
        }
    }

    @Test
    fun `platform faturalari odeme donemlerine tasinir, ucretlendirme denemeden sonra baslar`() = withFreshDatabase { url ->
        migrate(url, target = "33")
        val trial = UUID.randomUUID(); val billed = UUID.randomUUID(); val paid = UUID.randomUUID(); val open = UUID.randomUUID()
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            c.exec("INSERT INTO organizations (id, name, timezone, status, trial_ends_at) VALUES ('$trial', 'Deneme Kreş', 'Europe/Istanbul', 'TRIAL', '2027-01-10')")
            c.exec("INSERT INTO organizations (id, name, timezone, status, created_at) VALUES ('$billed', 'Eski Kreş', 'Europe/Istanbul', 'ACTIVE', '2026-09-30T22:00:00Z')")
            c.exec(
                """INSERT INTO platform_invoices (id, org_id, org_name, number, period_label, amount_kurus, issued_on, due_on, paid_at, note) VALUES
                   ('$paid', '$billed', 'Eski Kreş', 'F-1', 'Kasım 2026', 150000, '2026-11-01', '2026-11-10', '2026-11-05T09:00:00Z', 'havale'),
                   ('$open', '$billed', 'Eski Kreş', 'F-2', 'Aralık 2026', 150000, '2026-12-01', '2026-12-10', NULL, NULL)""",
            )
        }
        migrate(url)
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            val starts = c.rows("SELECT id::text, billing_period, billing_starts_on::text FROM organizations").associate { it[0] to (it[1] to it[2]) }
            assertEquals("MONTHLY" to "2027-01-11", starts[trial.toString()], "deneme bitişinin ertesi günü")
            assertEquals("MONTHLY" to "2027-01-01", starts[billed.toString()], "taşınan son dönemden sonra")
            val payments = c.rows("SELECT id::text, period_start::text, period_end::text, amount_kurus, paid_at IS NOT NULL, note FROM platform_payments")
                .associateBy { it[0] }
            assertEquals(listOf<Any?>(paid.toString(), "2026-11-01", "2026-11-30", 150000L, true, "havale"), payments[paid.toString()])
            assertEquals(listOf<Any?>(open.toString(), "2026-12-01", "2026-12-31", 150000L, false, null), payments[open.toString()])
            assertTrue(c.rows("SELECT to_regclass('platform_invoices')").single()[0] == null, "fatura tablosu kalktı")
        }
    }

    @Test
    fun `eski tek medyali paylasimlar gonderiye donusur, kitlesi genislemez`() = withFreshDatabase { url ->
        migrate(url, target = "33")
        val org = UUID.randomUUID(); val papatya = UUID.randomUUID(); val lale = UUID.randomUUID(); val teacher = UUID.randomUUID()
        val defne = UUID.randomUUID(); val can = UUID.randomUUID(); val photo = UUID.randomUUID(); val video = UUID.randomUUID()
        DriverManager.getConnection(url, config.user, config.password).use { c ->
            c.exec("INSERT INTO organizations (id, name, timezone) VALUES ('$org', 'Eski Kreş', 'Europe/Istanbul')")
            c.exec("INSERT INTO groups (id, org_id, name) VALUES ('$papatya', '$org', 'Papatyalar'), ('$lale', '$org', 'Laleler')")
            c.exec("INSERT INTO accounts (id, display_name, email, password_hash) VALUES ('$teacher', 'Öğretmen', 'ogretmen@eski.test', 'h')")
            c.exec("INSERT INTO users (id, org_id, account_id, role, display_name, email) VALUES ('$teacher', '$org', '$teacher', 'TEACHER', 'Öğretmen', 'ogretmen@eski.test')")
            // Defne sonradan Laleler'e geçmiş: eski fotoğraf yine de Laleler'e açılmaz (kitle genişlemez).
            c.exec("INSERT INTO participants (id, org_id, group_id, first_name, last_name) VALUES ('$defne', '$org', '$lale', 'Defne', 'A'), ('$can', '$org', '$papatya', 'Can', 'B')")
            c.exec(
                """INSERT INTO media (id, org_id, group_id, kind, storage_key, content_type, size_bytes, caption, status, uploaded_by) VALUES
                   ('$photo', '$org', '$papatya', 'PHOTO', 'k/$photo.jpg', 'image/jpeg', 10, 'Bahçe', 'READY', '$teacher'),
                   ('$video', '$org', '$papatya', 'VIDEO', 'k/$video.mp4', 'video/mp4', 10, NULL, 'PENDING', '$teacher')""",
            )
            c.exec("INSERT INTO media_tags (media_id, participant_id) VALUES ('$photo', '$defne'), ('$photo', '$can'), ('$video', '$can')")
        }

        migrate(url)

        DriverManager.getConnection(url, config.user, config.password).use { c ->
            // KVKK: eski paylaşım veliye yine yalnızca etiketli çocuğunun velisi olarak görünür (tagged_only).
            val posts = c.rows("SELECT id, caption, whole_school, tagged_only, status FROM posts").associate { it[0] to it.drop(1) }
            assertEquals(listOf<Any?>("Bahçe", false, true, "READY"), posts[photo])
            assertEquals(listOf<Any?>(null, false, true, "PENDING"), posts[video])
            val groups = c.rows("SELECT post_id, group_id FROM post_groups").groupBy({ it[0] }, { it[1] })
            assertEquals(listOf<Any?>(papatya), groups.getValue(photo))
            assertEquals(listOf<Any?>(papatya), groups.getValue(video))
            assertEquals(setOf(listOf<Any?>(photo, photo, 0), listOf<Any?>(video, video, 0)), c.rows("SELECT id, post_id, position FROM media").toSet())
            assertEquals(3, c.rows("SELECT 1 FROM media_tags").size, "Etiketler korunur")
        }
    }

    private operator fun <T> List<T>.component6() = this[5]
    private operator fun <T> List<T>.component7() = this[6]
}
