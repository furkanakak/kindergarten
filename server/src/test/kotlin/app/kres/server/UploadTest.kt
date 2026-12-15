package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/** Medya yükleme: süreli link boyutu sınırlamadığı için gerçek boyut yükleme bitince denetlenir. */
class UploadTest {
    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    @Test
    fun `bildirilenden farkli boyutta dosya kabul edilmez ve silinir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val group = json(get("/api/groups", elif)).jsonArray.first().str("id")
        suspend fun ticket(size: Int): JsonElement {
            val response = send("POST", "/api/posts", elif, """{"groupIds":["$group"],"items":[{"kind":"PHOTO","contentType":"image/png","sizeBytes":$size}]}""")
            assertEquals(200, response.status.value)
            return json(response)
        }
        suspend fun put(t: JsonElement, bytes: ByteArray) = t.jsonObject.getValue("uploads").jsonArray.single().let { u ->
            upload(u.str("uploadUrl"), u.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }, bytes)
        }

        val oversized = ticket(10)
        assertTrue(put(oversized, ByteArray(500)).status.value in 200..299)
        val mismatch = send("POST", "/api/posts/${oversized.str("postId")}/complete", elif, "{}")
        assertEquals(400, mismatch.status.value)
        assertEquals("upload_size_mismatch", json(mismatch).str("code"))
        // Dosya silindi: yeniden tamamlamaya çalışmak "yüklenmemiş" der.
        assertEquals("upload_missing", json(send("POST", "/api/posts/${oversized.str("postId")}/complete", elif, "{}")).str("code"))

        val exact = ticket(10)
        assertTrue(put(exact, ByteArray(10)).status.value in 200..299)
        assertEquals(200, send("POST", "/api/posts/${exact.str("postId")}/complete", elif, "{}").status.value)
    }
}
