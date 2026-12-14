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
        val children = json(get("/api/groups/$group/participants", elif)).jsonArray.map { it.str("id") }
        // Fotoğraf izni veren bir çocuk etiketlenir (izinsiz çocuk 409 döner).
        suspend fun ticket(size: Int): JsonElement = children.firstNotNullOf { child ->
            val response = send("POST", "/api/media/uploads", elif, """{"groupId":"$group","kind":"PHOTO","contentType":"image/png","sizeBytes":$size,"participantIds":["$child"]}""")
            if (response.status.value == 200) json(response) else null
        }
        suspend fun put(t: JsonElement, bytes: ByteArray) = upload(
            t.str("uploadUrl"),
            t.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content },
            bytes,
        )

        val oversized = ticket(10)
        assertTrue(put(oversized, ByteArray(500)).status.value in 200..299)
        val mismatch = send("POST", "/api/media/${oversized.str("mediaId")}/complete", elif, "{}")
        assertEquals(400, mismatch.status.value)
        assertEquals("upload_size_mismatch", json(mismatch).str("code"))
        // Dosya silindi: yeniden tamamlamaya çalışmak "yüklenmemiş" der.
        assertEquals("upload_missing", json(send("POST", "/api/media/${oversized.str("mediaId")}/complete", elif, "{}")).str("code"))

        val exact = ticket(10)
        assertTrue(put(exact, ByteArray(10)).status.value in 200..299)
        assertEquals(200, send("POST", "/api/media/${exact.str("mediaId")}/complete", elif, "{}").status.value)
    }
}
