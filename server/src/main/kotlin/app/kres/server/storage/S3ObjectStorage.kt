package app.kres.server.storage

import app.kres.server.config.S3Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.toKotlinInstant
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.Delete
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.model.ObjectIdentifier
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.S3Exception
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest
import java.net.URI
import java.time.Duration

/**
 * S3 uyumlu depolama. Cloudflare R2 için:
 *   STORAGE_DRIVER=s3
 *   S3_ENDPOINT=https://<hesap-id>.r2.cloudflarestorage.com
 *   S3_REGION=auto
 *   S3_BUCKET=<kova>
 *   S3_ACCESS_KEY_ID / S3_SECRET_ACCESS_KEY = R2 API token bilgileri
 * Kova herkese açık OLMAMALI: tüm erişim süreli linklerle yapılır (çocuk fotoğrafları).
 */
class S3ObjectStorage(private val config: S3Config, ttlSeconds: Long) : ObjectStorage, AutoCloseable {
    private val ttl = Duration.ofSeconds(ttlSeconds)
    private val credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create(config.accessKeyId, config.secretAccessKey))
    private val s3Configuration = S3Configuration.builder().pathStyleAccessEnabled(config.pathStyle).build()

    private val client: S3Client = S3Client.builder()
        .endpointOverride(URI.create(config.endpoint))
        .region(Region.of(config.region))
        .credentialsProvider(credentials)
        .serviceConfiguration(s3Configuration)
        .build()

    private val presigner: S3Presigner = S3Presigner.builder()
        .endpointOverride(URI.create(config.endpoint))
        .region(Region.of(config.region))
        .credentialsProvider(credentials)
        .serviceConfiguration(s3Configuration)
        .build()

    override fun presignUpload(key: String, contentType: String, sizeBytes: Long): PresignedUpload {
        val put = PutObjectRequest.builder().bucket(config.bucket).key(key).contentType(contentType).build()
        val signed = presigner.presignPutObject(
            PutObjectPresignRequest.builder().signatureDuration(ttl).putObjectRequest(put).build()
        )
        return PresignedUpload(
            url = signed.url().toString(),
            method = "PUT",
            headers = signed.signedHeaders().mapValues { it.value.joinToString(",") }
                .filterKeys { !it.equals("host", ignoreCase = true) } + ("Content-Type" to contentType),
            expiresAt = signed.expiration().toKotlinInstant(),
        )
    }

    override fun presignDownload(key: String): String {
        val get = GetObjectRequest.builder().bucket(config.bucket).key(key).build()
        return presigner.presignGetObject(
            GetObjectPresignRequest.builder().signatureDuration(ttl).getObjectRequest(get).build()
        ).url().toString()
    }

    override suspend fun sizeOf(key: String): Long? = withContext(Dispatchers.IO) {
        try {
            client.headObject(HeadObjectRequest.builder().bucket(config.bucket).key(key).build()).contentLength()
        } catch (_: NoSuchKeyException) {
            null
        } catch (e: S3Exception) {
            if (e.statusCode() == 404) null else throw e
        }
    }

    override suspend fun put(key: String, bytes: ByteArray, contentType: String) = withContext(Dispatchers.IO) {
        client.putObject(
            PutObjectRequest.builder().bucket(config.bucket).key(key).contentType(contentType).build(),
            RequestBody.fromBytes(bytes),
        )
        Unit
    }

    override suspend fun putFile(key: String, file: java.nio.file.Path, contentType: String) = withContext(Dispatchers.IO) {
        client.putObject(PutObjectRequest.builder().bucket(config.bucket).key(key).contentType(contentType).build(), RequestBody.fromFile(file))
        Unit
    }

    override suspend fun get(key: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            client.getObjectAsBytes(GetObjectRequest.builder().bucket(config.bucket).key(key).build()).asByteArray()
        } catch (_: NoSuchKeyException) {
            null
        }
    }

    override suspend fun deletePrefix(prefix: String): Int = withContext(Dispatchers.IO) {
        require(prefix.startsWith("org/") && prefix.endsWith("/")) { "Yalnızca bir kurumun klasörü toptan silinebilir" }
        var deleted = 0
        // Sayfa sayfa listelenir; her sayfa (en çok 1000 nesne) tek istekle silinir.
        client.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(config.bucket).prefix(prefix).build()).forEach { page ->
            val keys = page.contents().map { ObjectIdentifier.builder().key(it.key()).build() }
            if (keys.isNotEmpty()) {
                client.deleteObjects(
                    DeleteObjectsRequest.builder().bucket(config.bucket).delete(Delete.builder().objects(keys).quiet(true).build()).build(),
                )
                deleted += keys.size
            }
        }
        deleted
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        client.deleteObject(DeleteObjectRequest.builder().bucket(config.bucket).key(key).build())
        Unit
    }

    override fun close() {
        presigner.close()
        client.close()
    }
}
