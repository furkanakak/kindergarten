package app.kres.server.db

import app.kres.server.config.DatabaseConfig
import app.kres.server.config.DatabaseMode
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.coroutines.Dispatchers
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Transaction
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.nio.file.Files

/**
 * Veritabanı bağlantısını kurar ve şemayı Flyway ile günceller.
 *
 * - EMBEDDED: Yerel geliştirme. Gerçek bir PostgreSQL 16 süreci başlatılır, veri `.data/postgres` altında kalır.
 * - EXTERNAL: Canlı ya da başka bir sunucu. DATABASE_URL ile bağlanılır.
 *
 * İki modda da aynı göç dosyaları ve aynı SQL lehçesi kullanılır; canlıya geçişte kod değişmez.
 */
class DatabaseFactory(private val config: DatabaseConfig) : Closeable {
    private val log = LoggerFactory.getLogger(DatabaseFactory::class.java)
    private var embedded: EmbeddedPostgres? = null
    lateinit var dataSource: HikariDataSource
        private set

    fun start(): Database {
        val url = when (config.mode) {
            DatabaseMode.EMBEDDED -> {
                Files.createDirectories(config.embeddedDataDir)
                log.info("Gömülü PostgreSQL başlatılıyor: port {}, veri {}", config.embeddedPort, config.embeddedDataDir)
                embedded = EmbeddedPostgres.builder()
                    .setPort(config.embeddedPort)
                    .setDataDirectory(config.embeddedDataDir)
                    .setCleanDataDirectory(false)
                    // Windows'un yerel ayar adı ASCII olmayabilir (ör. "Turkish_Türkiye.1254") ve initdb bunu reddeder.
                    // Gömülü veritabanı bu yüzden "C" yerel ayarıyla kurulur; canlı veritabanı kendi ayarını kullanır.
                    .setLocaleConfig("locale", "C")
                    .start()
                "jdbc:postgresql://localhost:${config.embeddedPort}/postgres"
            }
            DatabaseMode.EXTERNAL -> config.url
        }

        dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = url
            username = config.user
            password = config.password
            maximumPoolSize = config.maxPoolSize
            isAutoCommit = false
            transactionIsolation = "TRANSACTION_READ_COMMITTED"
            validate()
        })

        val result = Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            // Canlı veritabanında "clean" (tüm tabloları silme) hiçbir koşulda çalışmasın.
            .cleanDisabled(true)
            .load()
            .migrate()
        log.info("Veritabanı şeması güncel: {} göç uygulandı", result.migrationsExecuted)

        return Database.connect(dataSource)
    }

    override fun close() {
        if (::dataSource.isInitialized) dataSource.close()
        embedded?.close()
    }
}

/** Tüm veritabanı erişimi bu fonksiyondan geçer; Ktor iş parçacıklarını bloklamaz. */
suspend fun <T> dbQuery(block: suspend Transaction.() -> T): T =
    newSuspendedTransaction(Dispatchers.IO) { block() }
