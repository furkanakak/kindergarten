package app.kres.server

import app.kres.server.core.ApiJson
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hesap başına başarısız giriş sınırı: şifre denemeye karşı. */
class LoginThrottleTest {

    private fun body(email: String, password: String) = """{"email":"$email","password":"$password"}"""

    @Test
    fun `on hatali denemeden sonra hesap gecici olarak kilitlenir`() = TestServer.run {
        // Kayıtlı olmayan adres de aynı davranır: yanıt, e-postanın kayıtlı olup olmadığını ele vermez.
        val email = "deneme.${System.nanoTime()}@papatya.test"
        repeat(10) { assertEquals(401, send("POST", "/api/auth/login", "", body(email, "yanlis")).status.value) }
        val locked = send("POST", "/api/auth/login", "", body(email, "yanlis"))
        assertEquals(429, locked.status.value)
        assertEquals("too_many_attempts", json(locked).jsonObject.getValue("code").jsonPrimitive.content)
    }

    @Test
    fun `dogru sifre sayaci sifirlar ve platform girisi ayri sayilir`() = TestServer.run {
        repeat(9) { send("POST", "/api/auth/login", "", body("veli2@papatya.test", "yanlis")) }
        login("veli2@papatya.test")
        repeat(9) { assertEquals(401, send("POST", "/api/auth/login", "", body("veli2@papatya.test", "yanlis")).status.value) }
        login("veli2@papatya.test")

        val email = "kimse.${System.nanoTime()}@kres.test"
        repeat(10) { send("POST", "/api/platform/auth/login", "", body(email, "yanlis")) }
        assertEquals(429, send("POST", "/api/platform/auth/login", "", body(email, "yanlis")).status.value)
        // Aynı adresle kurum girişi etkilenmez.
        assertEquals(401, send("POST", "/api/auth/login", "", body(email, "yanlis")).status.value)
    }
}
