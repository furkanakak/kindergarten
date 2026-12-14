package app.kres.server.storage

import kotlinx.datetime.Instant

/** İstemcinin dosyayı sunucudan geçirmeden doğrudan depolamaya yüklemesi için süreli istek. */
data class PresignedUpload(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)

/**
 * Medya depolamanın tek arayüzü. Uygulamanın geri kalanı hangi sağlayıcının kullanıldığını bilmez.
 *
 * - [LocalObjectStorage]: yerel geliştirme; dosyalar diskte, linkler sunucunun kendi imzalı uç noktaları.
 * - [S3ObjectStorage]: S3 uyumlu her sağlayıcı (Cloudflare R2, AWS S3, MinIO, Backblaze B2).
 *
 * Anahtarlar her zaman `org/{kurum}/...` ile başlar; kurum verisini dışa aktarmak ve silmek kolay olsun diye.
 */
interface ObjectStorage {
    fun presignUpload(key: String, contentType: String, sizeBytes: Long): PresignedUpload
    fun presignDownload(key: String): String
    /**
     * Yüklenmiş nesnenin bayt cinsinden boyutu; yoksa null. Süreli yükleme linki boyutu kendisi sınırlamadığı
     * için (S3/R2) yükleme bitince gerçek boyut bununla denetlenir.
     */
    suspend fun sizeOf(key: String): Long?
    suspend fun put(key: String, bytes: ByteArray, contentType: String)
    suspend fun delete(key: String)
}

object StorageKeys {
    // İzinli türlerin listesi sözleşmededir (UploadRules); burada yalnızca dosya uzantısı eşlenir.
    private val extensions = mapOf(
        "image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp", "image/heic" to "heic",
        "video/mp4" to "mp4", "video/quicktime" to "mov", "video/webm" to "webm",
    )

    fun extensionFor(contentType: String): String = extensions[contentType] ?: "bin"

    fun media(orgId: String, mediaId: String, contentType: String, year: Int, month: Int): String =
        "org/$orgId/media/$year/${month.toString().padStart(2, '0')}/$mediaId.${extensionFor(contentType)}"

    fun participantPhoto(orgId: String, participantId: String): String = "org/$orgId/participants/$participantId.png"

    /** Sürüm adda durur: logo değişince adres de değişir, eski önbellekler yeni logoyu hemen alır. */
    fun logo(orgId: String, version: Int, contentType: String): String = "org/$orgId/branding/logo-v$version.${extensionFor(contentType)}"

    /** Yol geçişi (../) ve beklenmeyen karakterlere karşı. */
    fun isSafe(key: String): Boolean =
        key.startsWith("org/") && !key.contains("..") && key.all { it.isLetterOrDigit() || it in "/-_." }
}
