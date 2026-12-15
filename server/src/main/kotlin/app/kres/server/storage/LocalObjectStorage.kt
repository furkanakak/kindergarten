package app.kres.server.storage

import app.kres.server.core.AppClock
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.seconds

/**
 * Yerel geliştirme için S3 benzeri depolama: dosyalar diskte durur, yükleme ve indirme linkleri
 * sunucunun `/storage/...` uç noktasına HMAC imzalı ve süreli olarak verilir. İstemci tarafı,
 * S3'teki süreli linklerle birebir aynı akışı izler; canlıya geçişte istemci kodu değişmez.
 */
class LocalObjectStorage(
    private val root: Path,
    private val publicBaseUrl: String,
    secret: String,
    private val ttlSeconds: Long,
    private val maxUploadBytes: Long,
    private val clock: AppClock,
) : ObjectStorage {
    private val key = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest("storage:$secret".toByteArray()), "HmacSHA256")

    init { Files.createDirectories(root) }

    private fun sign(op: String, objectKey: String, exp: Long, contentType: String = ""): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(key) }
        return mac.doFinal("$op\n$objectKey\n$exp\n$contentType".toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun url(op: String, objectKey: String, contentType: String = ""): Pair<String, Long> {
        val exp = (clock.now() + ttlSeconds.seconds).epochSeconds
        val sig = sign(op, objectKey, exp, contentType)
        return "$publicBaseUrl/storage/$objectKey?exp=$exp&sig=$sig" to exp
    }

    override fun presignUpload(key: String, contentType: String, sizeBytes: Long): PresignedUpload {
        val (base, exp) = url("put", key, contentType)
        return PresignedUpload(
            url = "$base&ct=${URLEncoder.encode(contentType, Charsets.UTF_8)}",
            method = "PUT",
            headers = mapOf("Content-Type" to contentType),
            expiresAt = kotlinx.datetime.Instant.fromEpochSeconds(exp),
        )
    }

    override fun presignDownload(key: String): String = url("get", key).first

    private fun file(objectKey: String): Path {
        require(StorageKeys.isSafe(objectKey)) { "Geçersiz depolama anahtarı" }
        return root.resolve(objectKey).normalize().also { require(it.startsWith(root)) }
    }

    override suspend fun sizeOf(key: String): Long? = withContext(Dispatchers.IO) {
        file(key).takeIf { Files.exists(it) }?.let(Files::size)
    }

    override suspend fun put(key: String, bytes: ByteArray, contentType: String) = withContext(Dispatchers.IO) {
        val target = file(key)
        Files.createDirectories(target.parent)
        Files.write(target, bytes)
        Unit
    }

    override suspend fun putFile(key: String, file: Path, contentType: String) = withContext(Dispatchers.IO) {
        val target = file(key)
        Files.createDirectories(target.parent)
        Files.copy(file, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        Unit
    }

    override suspend fun get(key: String): ByteArray? = withContext(Dispatchers.IO) {
        file(key).takeIf { Files.exists(it) }?.let(Files::readAllBytes)
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) { Files.deleteIfExists(file(key)); Unit }

    override suspend fun deletePrefix(prefix: String): Int = withContext(Dispatchers.IO) {
        val dir = file(prefix.trimEnd('/'))
        var deleted = 0
        // Aynı klasörü aynı anda silen başka bir tur (ör. ikinci sunucu) dosyaları gezinti sırasında kaldırabilir:
        // kaybolan yol hata değildir. Yalnızca bu çağrının gerçekten sildiği dosyalar sayılır.
        Files.walkFileTree(dir, object : java.nio.file.SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                if (deleteWithRetry(file)) deleted++
                return java.nio.file.FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: java.io.IOException): java.nio.file.FileVisitResult =
                if (exc is java.nio.file.NoSuchFileException) java.nio.file.FileVisitResult.CONTINUE else throw exc

            override fun postVisitDirectory(dir: Path, exc: java.io.IOException?): java.nio.file.FileVisitResult {
                if (exc != null && exc !is java.nio.file.NoSuchFileException) throw exc
                deleteWithRetry(dir)
                return java.nio.file.FileVisitResult.CONTINUE
            }
        })
        deleted
    }

    /**
     * Windows'ta yeni silinen bir dosyanın açık tutamacı (ör. az önce sunulan indirme, virüs tarayıcı) kapanana kadar
     * dosya "silinmeyi bekliyor" kalır ve üst klasör silinemez (AccessDenied / DirectoryNotEmpty). Kısa aralıklarla
     * birkaç kez yeniden denenir; Linux'ta ilk denemede başarılı olur.
     */
    private fun deleteWithRetry(path: java.nio.file.Path): Boolean {
        var attempt = 0
        while (true) {
            try {
                return Files.deleteIfExists(path)
            } catch (e: java.nio.file.AccessDeniedException) {
                if (++attempt >= DELETE_ATTEMPTS) throw e
            } catch (e: java.nio.file.DirectoryNotEmptyException) {
                if (++attempt >= DELETE_ATTEMPTS) throw e
            }
            Thread.sleep(DELETE_RETRY_MS * attempt)
        }
    }

    /** `/storage/{anahtar}` uç noktaları. Yalnızca STORAGE_DRIVER=local iken kurulur. */
    fun routes(route: Route) = with(route) {
        get("/storage/{key...}") {
            val objectKey = call.parameters.getAll("key")?.joinToString("/") ?: return@get call.respond(HttpStatusCode.NotFound)
            if (!valid("get", objectKey, call.request.queryParameters["exp"], call.request.queryParameters["sig"])) {
                return@get call.respond(HttpStatusCode.Forbidden)
            }
            val f = runCatching { file(objectKey) }.getOrNull()
            if (f == null || !Files.exists(f)) return@get call.respond(HttpStatusCode.NotFound)
            call.respondFile(f.toFile())
        }
        put("/storage/{key...}") {
            val objectKey = call.parameters.getAll("key")?.joinToString("/") ?: return@put call.respond(HttpStatusCode.NotFound)
            val declared = call.request.queryParameters["ct"] ?: ""
            if (!valid("put", objectKey, call.request.queryParameters["exp"], call.request.queryParameters["sig"], declared)) {
                return@put call.respond(HttpStatusCode.Forbidden)
            }
            val actual = call.request.headers["Content-Type"]?.substringBefore(';')?.trim()
            if (actual != null && actual != declared) return@put call.respond(HttpStatusCode.BadRequest, "Content-Type eşleşmiyor")
            val length = call.request.contentLength()
            if (length != null && length > maxUploadBytes) return@put call.respond(HttpStatusCode.PayloadTooLarge)

            val target = runCatching { file(objectKey) }.getOrNull() ?: return@put call.respond(HttpStatusCode.BadRequest)
            withContext(Dispatchers.IO) {
                Files.createDirectories(target.parent)
                val tmp = Files.createTempFile(target.parent, "upload", ".part")
                try {
                    call.receiveChannel().toInputStream().use { input ->
                        Files.newOutputStream(tmp).use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > maxUploadBytes) error("Dosya çok büyük")
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } finally {
                    Files.deleteIfExists(tmp)
                }
            }
            call.respond(HttpStatusCode.OK)
        }
    }

    private fun valid(op: String, objectKey: String, exp: String?, sig: String?, contentType: String = ""): Boolean {
        val expSeconds = exp?.toLongOrNull() ?: return false
        if (sig == null || expSeconds < clock.now().epochSeconds) return false
        return MessageDigest.isEqual(sign(op, objectKey, expSeconds, contentType).toByteArray(), sig.toByteArray())
    }

    private companion object {
        const val DELETE_ATTEMPTS = 6
        const val DELETE_RETRY_MS = 50L
    }
}
