package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Personel yetkileri: "personel yönetimi" izni, sistemden çıkarma / geri açma, son yönetici kuralı,
 * Platform Yönetimi'nden rol ve izin değişikliği ve değişiklik kaydı. Her denetim sunucuda yapılır;
 * testler doğrudan API'yi çağırır (arayüzde gizlemek yetmez).
 *
 * Demo kişileri (müdür, Elif) değiştirilmez; her test kendi personelini açar.
 */
class StaffAccessTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean

    private data class Staff(val id: String, val email: String)

    /** Kurum yöneticisiyle personel açar ve şifresini belirler. */
    private suspend fun ApiClient.newStaff(creator: String, role: String, permissions: String = "[]"): Staff {
        val email = "personel.${System.nanoTime()}@papatya.test"
        val created = send("POST", "/api/staff", creator, """{"displayName":"Test $role","email":"$email","role":"$role","permissions":$permissions}""")
        assertEquals(200, created.status.value, created.toString())
        val body = json(created).jsonObject
        val token = body.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""").status.value)
        return Staff(body.getValue("member").str("id"), email)
    }

    /** Yeni hesap KVKK metinlerini onaylamadan kurum uçlarını çağıramaz; testte hepsini onaylar. */
    private suspend fun ApiClient.acceptAll(token: String) {
        json(get("/api/legal/documents", token)).jsonArray.forEach {
            assertEquals(200, send("POST", "/api/legal/decisions", token, """{"documentId":"${it.str("id")}","accepted":true}""").status.value)
        }
    }

    private suspend fun ApiClient.adminId(admin: String): String =
        json(get("/api/staff", admin)).jsonArray.first { it.str("role") == "ADMIN" && it.bool("active") }.str("id")

    private suspend fun ApiClient.papatyaId(platform: String): String =
        json(get("/api/platform/organizations", platform)).jsonArray.first { it.str("name") == "Papatya Çocuk Evi" }.str("id")

    @Test
    fun `izinsiz ogretmen personel ekranini goremez ve kimseyi cikaramaz`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val target = newStaff(admin, "STAFF")
        val teacher = login("elif@papatya.test")
        assertEquals(403, get("/api/staff", teacher).status.value)
        assertEquals(403, get("/api/staff/access-log", teacher).status.value)
        assertEquals(403, send("POST", "/api/staff/${target.id}/deactivate", teacher, "{}").status.value)
        assertEquals(403, send("PUT", "/api/staff/${target.id}", teacher, """{"displayName":"X","role":"STAFF"}""").status.value)
        assertEquals(403, send("POST", "/api/staff", teacher, """{"displayName":"X","email":"x.${System.nanoTime()}@papatya.test","role":"STAFF"}""").status.value)
    }

    @Test
    fun `personel yonetimi izni verilen ogretmen personeli yonetir ama yoneticiye dokunamaz`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val managerAccount = newStaff(admin, "TEACHER", """["STAFF"]""")
        val manager = loginWith(managerAccount.email, "GizliSifre1")
        acceptAll(manager)
        assertEquals(200, get("/api/staff", manager).status.value)

        // Yönetici açamaz, sahip olmadığı izni veremez.
        assertEquals(403, send("POST", "/api/staff", manager, """{"displayName":"X","email":"x.${System.nanoTime()}@papatya.test","role":"ADMIN"}""").status.value)
        assertEquals(403, send("POST", "/api/staff", manager, """{"displayName":"X","email":"x.${System.nanoTime()}@papatya.test","role":"STAFF","permissions":["FEES"]}""").status.value)

        // Yönetici hesabına dokunamaz.
        val adminId = adminId(admin)
        assertEquals(403, send("POST", "/api/staff/$adminId/deactivate", manager, "{}").status.value)
        assertEquals(403, send("PUT", "/api/staff/$adminId", manager, """{"displayName":"X","role":"ADMIN"}""").status.value)
        assertEquals(403, send("POST", "/api/staff/$adminId/password-reset", manager, "{}").status.value)

        // Kendini yönetici yapamaz.
        assertEquals(403, send("PUT", "/api/staff/${managerAccount.id}", manager, """{"displayName":"X","role":"ADMIN"}""").status.value)

        // Yetkisi olmadığı izin, düzenlediği kişide olduğu gibi kalır.
        val accountant = newStaff(admin, "STAFF", """["FEES"]""")
        val edited = send("PUT", "/api/staff/${accountant.id}", manager, """{"displayName":"Muhasebe 2","role":"STAFF","permissions":[]}""")
        assertEquals(200, edited.status.value, edited.toString())
        assertEquals(listOf("FEES"), json(edited).jsonObject.getValue("grantedPermissions").jsonArray.map { it.jsonPrimitive.content })

        // Personeli sistemden çıkarır.
        val out = send("POST", "/api/staff/${accountant.id}/deactivate", manager, """{"reason":"İşten ayrıldı"}""")
        assertEquals(200, out.status.value, out.toString())
        assertFalse(json(out).bool("active"))
    }

    @Test
    fun `cikarilan hesap pasife alinir, oturumu duser, kayda duser ve geri acilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val account = newStaff(admin, "TEACHER")
        val session = loginWith(account.email, "GizliSifre1")
        assertEquals(200, get("/api/me", session).status.value)

        val out = json(send("POST", "/api/staff/${account.id}/deactivate", admin, """{"reason":"İşten ayrıldı"}""")).jsonObject
        assertFalse(out.getValue("active").jsonPrimitive.boolean)
        val change = out.getValue("lastStatusChange").jsonObject
        assertEquals("Selin Aydın", change.getValue("by").jsonPrimitive.content)
        assertEquals("İşten ayrıldı", change.getValue("reason").jsonPrimitive.content)

        // Açık oturum hemen düşer, yeniden giriş ve şifre linki çalışmaz, hesap silinmez.
        assertEquals(401, get("/api/me", session).status.value)
        assertFailsWith<IllegalStateException> { loginWith(account.email, "GizliSifre1") }
        assertEquals(409, send("POST", "/api/staff/${account.id}/password-reset", admin, "{}").status.value)
        assertTrue(json(get("/api/staff", admin)).jsonArray.any { it.str("id") == account.id })
        assertEquals(409, send("POST", "/api/staff/${account.id}/deactivate", admin, "{}").status.value)

        val log = json(get("/api/staff/access-log", admin)).jsonArray.filter { it.str("userId") == account.id }
        assertEquals(listOf("DEACTIVATED", "CREATED"), log.map { it.str("action") })
        assertTrue(log.all { it.str("by") == "Selin Aydın" })

        assertEquals(200, send("POST", "/api/staff/${account.id}/reactivate", admin, "{}").status.value)
        assertEquals(200, get("/api/me", loginWith(account.email, "GizliSifre1")).status.value)
    }

    @Test
    fun `son yonetici kaldirilamaz, kimse kendini cikaramaz`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val adminId = adminId(admin)
        assertEquals(409, send("POST", "/api/staff/$adminId/deactivate", admin, "{}").status.value)
        assertEquals(409, send("PUT", "/api/staff/$adminId", admin, """{"displayName":"Selin Aydın","role":"TEACHER"}""").status.value)

        // Platform da son yöneticiyi kaldıramaz: önce yeni yönetici atanmalı.
        val platform = platformLogin("platform@kres.test")
        val org = papatyaId(platform)
        val demote = send("PUT", "/api/platform/organizations/$org/staff/$adminId/access", platform, """{"role":"TEACHER"}""")
        assertEquals(409, demote.status.value)
        assertEquals(409, send("POST", "/api/platform/organizations/$org/staff/$adminId/deactivate", platform, "{}").status.value)
        assertEquals(200, get("/api/me", admin).status.value)
    }

    @Test
    fun `platform yoneticisi yetkileri gorur ve degistirir, her degisiklik kayda duser`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val account = newStaff(admin, "TEACHER")
        val session = loginWith(account.email, "GizliSifre1")
        val platform = platformLogin("platform@kres.test")
        val org = papatyaId(platform)

        // Liste yalnızca hesap ve yetki bilgisi taşır.
        val staff = json(get("/api/platform/organizations/$org/staff", platform)).jsonArray
        val expected = setOf("id", "displayName", "role", "grantedPermissions", "active", "passwordSet", "lastLoginAt", "lastStatusChange")
        staff.forEach { assertTrue(expected.containsAll(it.jsonObject.keys), it.jsonObject.keys.toString()) }
        assertTrue(staff.any { it.str("id") == account.id })

        // Müdür ayrıldı senaryosu: platform yeni yönetici atar.
        val promoted = send("PUT", "/api/platform/organizations/$org/staff/${account.id}/access", platform, """{"role":"ADMIN","reason":"Müdür ayrıldı"}""")
        assertEquals(200, promoted.status.value, promoted.toString())
        assertEquals("ADMIN", json(promoted).str("role"))
        assertEquals(401, get("/api/me", session).status.value) // rol değişince oturum düşer

        // İzin verme ve geri alma.
        val granted = send("PUT", "/api/platform/organizations/$org/staff/${account.id}/access", platform, """{"role":"TEACHER","permissions":["STAFF","FEES"]}""")
        assertEquals(listOf("FEES", "STAFF"), json(granted).jsonObject.getValue("grantedPermissions").jsonArray.map { it.jsonPrimitive.content })
        send("PUT", "/api/platform/organizations/$org/staff/${account.id}/access", platform, """{"role":"TEACHER","permissions":["STAFF"]}""")

        // Çıkarma ve geri açma, ek izin gerekmeden.
        assertEquals(200, send("POST", "/api/platform/organizations/$org/staff/${account.id}/deactivate", platform, """{"reason":"Kurumun isteği"}""").status.value)
        assertEquals(200, send("POST", "/api/platform/organizations/$org/staff/${account.id}/reactivate", platform, "{}").status.value)

        // Kurum tarafı kaydı: platform çalışanının adı yerine "Platform Yönetimi".
        val institutionLog = json(get("/api/staff/access-log", admin)).jsonArray.filter { it.str("userId") == account.id }
        val platformRows = institutionLog.filter { it.str("action") != "CREATED" }
        assertTrue(platformRows.isNotEmpty())
        assertTrue(platformRows.all { it.str("by") == "Platform Yönetimi" }, platformRows.toString())
        val actions = institutionLog.map { it.str("action") }.toSet()
        assertTrue(actions.containsAll(setOf("ROLE_CHANGED", "PERMISSION_GRANTED", "PERMISSION_REVOKED", "DEACTIVATED", "REACTIVATED")), actions.toString())
        val roleRow = institutionLog.first { it.str("action") == "ROLE_CHANGED" && it.str("detail").endsWith("Yönetici") }
        assertEquals("Müdür ayrıldı", roleRow.str("reason"))

        // Platform kaydı kişinin adını gösterir ve platform değişiklik kaydına da düşer.
        val platformLog = json(get("/api/platform/organizations/$org/staff-log", platform)).jsonArray.filter { it.str("userId") == account.id }
        assertTrue(platformLog.filter { it.str("action") == "DEACTIVATED" }.all { it.str("by") == "Deniz Kaya" })
        val audit = json(get("/api/platform/audit?organizationId=$org", platform)).jsonArray.map { it.str("action") }
        assertTrue(audit.containsAll(listOf("staff.access", "staff.deactivate", "staff.reactivate")), audit.toString())
    }

    @Test
    fun `destek ve finans personel yetkisi degistiremez, cocuk verisi gormez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val account = newStaff(admin, "TEACHER")
        val support = platformLogin("destek@kres.test")
        val finance = platformLogin("finans@kres.test")
        val org = papatyaId(support)

        assertEquals(200, get("/api/platform/organizations/$org/staff", support).status.value)
        assertEquals(403, get("/api/platform/organizations/$org/staff", finance).status.value)
        assertEquals(403, send("PUT", "/api/platform/organizations/$org/staff/${account.id}/access", support, """{"role":"ADMIN"}""").status.value)
        assertEquals(403, send("POST", "/api/platform/organizations/$org/staff/${account.id}/deactivate", support, "{}").status.value)
        // Kurum uçları platform oturumunu tanımaz.
        assertEquals(401, get("/api/staff", support).status.value)
        assertEquals(401, get("/api/groups", platformLogin("platform@kres.test")).status.value)
    }
}
