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
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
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

    override suspend fun exists(key: String): Boolean = withContext(Dispatchers.IO) {
        try {
            client.headObject(HeadObjectRequest.builder().bucket(config.bucket).key(key).build())
            true
        } catch (_: NoSuchKeyException) {
            false
        } catch (e: S3Exception) {
            if (e.statusCode() == 404) false else throw e
        }
    }

    override suspend fun put(key: String, bytes: ByteArray, contentType: String) = withContext(Dispatchers.IO) {
        client.putObject(
            PutObjectRequest.builder().bucket(config.bucket).key(key).contentType(contentType).build(),
            RequestBody.fromBytes(bytes),
        )
        Unit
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
