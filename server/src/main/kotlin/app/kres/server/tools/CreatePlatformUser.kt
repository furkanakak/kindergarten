package app.kres.server.tools

import app.kres.server.auth.Passwords
import app.kres.server.config.AppConfig
import app.kres.server.db.DatabaseFactory
import app.kres.server.db.PlatformUsers
import app.kres.server.db.dbQuery
import app.kres.shared.model.PASSWORD_MIN_LENGTH
import app.kres.shared.model.PlatformRole
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.lowerCase
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID
import kotlin.system.exitProcess

/**
 * Platform Yönetimi'ne ilk hesabı açar. Platform hesapları uygulamadan açılamaz (kimse kendini
 * platform yöneticisi yapamasın diye); bu araç sunucunun veritabanı ayarlarıyla çalıştırılır:
 *
 *   PLATFORM_USER_PASSWORD='...' ./gradlew :server:createPlatformUser --args="ad@firma.com 'Ad Soyad' ADMIN"
 *
 * Şifre komut satırında değil ortam değişkeninde verilir (kabuk geçmişine düşmesin).
 */
fun main(args: Array<String>) {
    if (args.size != 3) fail("Kullanım: createPlatformUser <e-posta> <ad> <ADMIN|SUPPORT|FINANCE>")
    val (email, name, roleName) = args
    val role = PlatformRole.entries.firstOrNull { it.name == roleName } ?: fail("Rol ADMIN, SUPPORT ya da FINANCE olmalı")
    val password = System.getenv("PLATFORM_USER_PASSWORD") ?: fail("PLATFORM_USER_PASSWORD ortam değişkenini verin")
    if (password.length < PASSWORD_MIN_LENGTH) fail("Şifre en az $PASSWORD_MIN_LENGTH karakter olmalı")

    val database = DatabaseFactory(AppConfig.fromEnv().database)
    database.start()
    try {
        runBlocking {
            dbQuery {
                if (!PlatformUsers.selectAll().where { PlatformUsers.email.lowerCase() eq email.lowercase() }.empty()) fail("Bu e-postayla platform hesabı var")
                PlatformUsers.insert {
                    it[id] = UUID.randomUUID()
                    it[PlatformUsers.email] = email.lowercase()
                    it[displayName] = name
                    it[PlatformUsers.role] = role.name
                    it[passwordHash] = Passwords.hash(password)
                    it[active] = true
                    it[createdAt] = Clock.System.now()
                }
            }
        }
        println("Platform hesabı açıldı: $email (${role.title})")
    } finally {
        database.close()
    }
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}
