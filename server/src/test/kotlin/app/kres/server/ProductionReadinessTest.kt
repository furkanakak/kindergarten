package app.kres.server

import app.kres.server.config.AppConfig
import app.kres.server.core.LogRedaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Canlıya geçişte yanlış ayarın ve sızıntının önüne geçen kurallar. */
class ProductionReadinessTest {
    private val validProduction = mapOf(
        "APP_ENV" to "production",
        "PUBLIC_BASE_URL" to "https://api.ornek.test",
        "WEB_BASE_URL" to "https://ornek.test",
        "CORS_ORIGINS" to "https://ornek.test",
        "DATABASE_URL" to "jdbc:postgresql://db:5432/kres",
        "DATABASE_PASSWORD" to "x",
        "JWT_SECRET" to "a".repeat(48),
        "STORAGE_DRIVER" to "s3",
        "S3_ENDPOINT" to "https://r2.ornek.test",
        "S3_BUCKET" to "kres",
        "S3_ACCESS_KEY_ID" to "k",
        "S3_SECRET_ACCESS_KEY" to "s",
        "PUSH_DRIVER" to "fcm",
    )

    @Test
    fun `canlida web adresi ve CORS https olmali`() {
        // FCM dosyası testte yok; yalnızca bu uyarının dışındakilere bakılır.
        val error = assertFailsWith<IllegalArgumentException> {
            AppConfig.fromEnv(validProduction + mapOf("WEB_BASE_URL" to "http://ornek.test", "CORS_ORIGINS" to "http://ornek.test"))
        }.message.orEmpty()
        assertTrue("WEB_BASE_URL" in error, error)
        assertTrue("CORS_ORIGINS adresleri" in error, error)

        val empty = assertFailsWith<IllegalArgumentException> { AppConfig.fromEnv(validProduction - "CORS_ORIGINS") }.message.orEmpty()
        assertTrue("CORS_ORIGINS web adresini" in empty, empty)

        val ok = assertFailsWith<IllegalArgumentException> { AppConfig.fromEnv(validProduction) }.message.orEmpty()
        assertEquals(listOf("FCM_CREDENTIALS_FILE"), listOf("WEB_BASE_URL", "CORS_ORIGINS", "FCM_CREDENTIALS_FILE").filter { it in ok })
    }

    @Test
    fun `gunlukte sifre linki ve davet kodu gorunmez`() {
        assertEquals("/api/auth/password-tokens/***", LogRedaction.path("/api/auth/password-tokens/abcDEF123"))
        assertEquals("/api/auth/password-tokens/complete", LogRedaction.path("/api/auth/password-tokens/complete"))
        assertEquals("/api/auth/invites/***", LogRedaction.path("/api/auth/invites/K7Q2M9PX"))
        assertEquals("/api/auth/invites/redeem", LogRedaction.path("/api/auth/invites/redeem"))
        assertEquals("/api/children/42", LogRedaction.path("/api/children/42"))
    }
}
