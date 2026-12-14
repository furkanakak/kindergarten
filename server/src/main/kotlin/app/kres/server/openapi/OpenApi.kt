package app.kres.server.openapi

import app.kres.shared.api.Api
import app.kres.shared.api.Endpoint
import app.kres.shared.api.ParamType
import app.kres.shared.api.Realm
import app.kres.shared.model.AppSurface
import app.kres.shared.model.EnumLabels
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Paths

/**
 * [Api] sözleşmesinden OpenAPI 3.1 şeması üretir. Şema, kotlinx.serialization tanımlarından
 * (alan adları, null olabilirlik, varsayılan değerler, enum'lar) okunur; elle yazılmaz.
 *
 * - Çalışan sunucu şemayı `/openapi.json` adresinde sunar.
 * - `./gradlew :server:exportOpenApi` şemayı `api/openapi.json` dosyasına yazar;
 *   web istemcisi tiplerini bu dosyadan üretir (`npm run gen:api`).
 */
@OptIn(ExperimentalSerializationApi::class)
object OpenApi {

    fun document(serverUrl: String? = null): JsonObject {
        val schemas = linkedMapOf<String, JsonObject>()
        val paths = linkedMapOf<String, MutableMap<String, JsonObject>>()

        Api.all.forEach { ep ->
            val operations = paths.getOrPut(ep.path) { linkedMapOf() }
            operations[ep.method.name.lowercase()] = operation(ep, schemas)
        }

        return buildJsonObject {
            put("openapi", "3.1.0")
            putJsonObject("info") {
                put("title", "Kreş API")
                put("version", "1")
                put(
                    "description",
                    "shared/src/commonMain/kotlin/app/kres/shared/api/Api.kt ve PlatformApi.kt sözleşmesinden otomatik üretilir. " +
                        "Yüzler: " + AppSurface.entries.joinToString { "${it.title} (${it.name.lowercase()})" } + ". " +
                        "Enum'ların Türkçe etiketleri x-enum-labels alanındadır; aynı bilgi GET /api/meta ile de alınır.",
                )
            }
            if (serverUrl != null) putJsonArray("servers") { addJsonObject { put("url", serverUrl) } }
            putJsonObject("paths") {
                paths.forEach { (path, ops) -> put(path, JsonObject(ops)) }
            }
            putJsonObject("components") {
                putJsonObject("securitySchemes") {
                    putJsonObject("bearer") { put("type", "http"); put("scheme", "bearer"); put("bearerFormat", "JWT") }
                }
                putJsonObject("schemas") {
                    schemas.toSortedMap().forEach { (name, schema) -> put(name, schema) }
                    put("ErrorResponse", errorSchema())
                }
            }
        }
    }

    private fun operation(ep: Endpoint<*, *>, schemas: MutableMap<String, JsonObject>) = buildJsonObject {
        put("operationId", ep.operationId)
        put("x-realm", ep.realm.name.lowercase())
        // Erişim kuralları makine okunur biçimde de yazılır (istemciler açıklama metnini ayrıştırmasın).
        ep.roles?.let { roles -> putJsonArray("x-kres-roles") { roles.forEach { add(it.name) } } }
        ep.permission?.let { put("x-kres-permission", it.name) }
        ep.feature?.let { put("x-kres-feature", it.name) }
        ep.module?.let { put("x-kres-module", it.name) }
        ep.platformRoles?.let { roles -> putJsonArray("x-kres-platform-roles") { roles.forEach { add(it.name) } } }
        put("x-kres-rate-limit", ep.rateLimit.name)
        if (ep.deprecated) put("deprecated", true)
        put("summary", ep.summary)
        putJsonArray("tags") { add(ep.tag) }
        val notes = buildList {
            if (ep.realm == Realm.PLATFORM) add("Platform Yönetimi oturumu gerekir")
            ep.platformRoles?.let { add("Platform rolleri: " + it.joinToString { r -> r.name }) }
            ep.roles?.let { add("Roller: " + it.joinToString { r -> r.name }) }
            ep.permission?.let { add("İzin: ${it.name}") }
            ep.feature?.let { add("Modül: ${it.name}") }
            if (ep.authenticated && ep.allowWithoutConsent) add("KVKK onayı beklenirken de çağrılabilir")
        }
        if (notes.isNotEmpty()) put("description", notes.joinToString(" · "))
        if (ep.authenticated) putJsonArray("security") { addJsonObject { putJsonArray("bearer") {} } }

        val parameters = ep.pathParams.map { name ->
            buildJsonObject {
                put("name", name); put("in", "path"); put("required", true)
                putJsonObject("schema") { put("type", "string") }
            }
        } + ep.query.map { q ->
            buildJsonObject {
                put("name", q.name); put("in", "query"); put("required", q.required)
                if (q.description.isNotBlank()) put("description", q.description)
                put("schema", when (q.type) {
                    ParamType.STRING -> buildJsonObject { put("type", "string") }
                    ParamType.DATE -> buildJsonObject { put("type", "string"); put("format", "date") }
                    ParamType.INT -> buildJsonObject { put("type", "integer") }
                    ParamType.BOOLEAN -> buildJsonObject { put("type", "boolean") }
                })
            }
        }
        if (parameters.isNotEmpty()) put("parameters", JsonArray(parameters))

        ep.request?.let { req ->
            putJsonObject("requestBody") {
                put("required", true)
                putJsonObject("content") { putJsonObject("application/json") { put("schema", schemaOf(req.descriptor, schemas)) } }
            }
        }
        putJsonObject("responses") {
            putJsonObject("200") {
                put("description", "Başarılı")
                putJsonObject("content") { putJsonObject("application/json") { put("schema", schemaOf(ep.response.descriptor, schemas)) } }
            }
            putJsonObject("default") {
                put("description", "Hata (400 doğrulama, 401 oturum, 403 yetki / kapalı modül / KVKK, 404, 409, 429 istek sınırı: Retry-After başlığına bakın)")
                putJsonObject("content") { putJsonObject("application/json") { putJsonObject("schema") { put("\$ref", "#/components/schemas/ErrorResponse") } } }
            }
        }
    }

    /** Bir serileştirme tanımını JSON Schema'ya çevirir; sınıf ve enum'lar `components.schemas` altına bir kez yazılır. */
    private fun schemaOf(d: SerialDescriptor, schemas: MutableMap<String, JsonObject>): JsonObject {
        val base: JsonObject = when (d.serialName.removeSuffix("?")) {
            "kotlinx.datetime.LocalDate" -> buildJsonObject { put("type", "string"); put("format", "date") }
            "kotlinx.datetime.Instant" -> buildJsonObject { put("type", "string"); put("format", "date-time") }
            else -> when (val kind: SerialKind = d.kind) {
                PrimitiveKind.STRING, PrimitiveKind.CHAR -> buildJsonObject { put("type", "string") }
                PrimitiveKind.BOOLEAN -> buildJsonObject { put("type", "boolean") }
                PrimitiveKind.INT, PrimitiveKind.SHORT, PrimitiveKind.BYTE -> buildJsonObject { put("type", "integer"); put("format", "int32") }
                PrimitiveKind.LONG -> buildJsonObject { put("type", "integer"); put("format", "int64") }
                PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> buildJsonObject { put("type", "number") }
                StructureKind.LIST -> buildJsonObject {
                    put("type", "array")
                    put("items", schemaOf(d.getElementDescriptor(0), schemas))
                }
                StructureKind.MAP -> buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", schemaOf(d.getElementDescriptor(1), schemas))
                }
                SerialKind.ENUM -> ref(d, schemas) {
                    buildJsonObject {
                        put("type", "string")
                        putJsonArray("enum") { (0 until d.elementsCount).forEach { add(d.getElementName(it)) } }
                        val labels = EnumLabels.all[d.serialName.removeSuffix("?").substringAfterLast('.')]
                            ?: error("${d.serialName} için Türkçe etiket yok; shared/model/Meta.kt › EnumLabels'a ekleyin")
                        putJsonObject("x-enum-labels") { labels.forEach { (k, v) -> put(k, v) } }
                    }
                }
                StructureKind.CLASS, StructureKind.OBJECT -> ref(d, schemas) { classSchema(d, schemas) }
                is PolymorphicKind, SerialKind.CONTEXTUAL -> error("Desteklenmeyen tip: ${d.serialName}")
            }
        }
        return if (d.isNullable) buildJsonObject { putJsonArray("anyOf") { add(base); addJsonObject { put("type", "null") } } } else base
    }

    private fun classSchema(d: SerialDescriptor, schemas: MutableMap<String, JsonObject>) = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            (0 until d.elementsCount).forEach { i -> put(d.getElementName(i), schemaOf(d.getElementDescriptor(i), schemas)) }
        }
        // ApiJson encodeDefaults=true, explicitNulls=false: varsayılanı olan alanlar yanıtta hep vardır,
        // null olanlar ise hiç yazılmaz. İstekte varsayılanı olan alan gönderilmeyebilir.
        val required = (0 until d.elementsCount).filter { !d.getElementDescriptor(it).isNullable && !d.isElementOptional(it) }
        if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(d.getElementName(it)) } }
    }

    private fun ref(d: SerialDescriptor, schemas: MutableMap<String, JsonObject>, build: () -> JsonObject): JsonObject {
        val name = d.serialName.removeSuffix("?").substringAfterLast('.')
        if (name !in schemas) {
            schemas[name] = JsonObject(emptyMap()) // Özyinelemeye karşı yer tutucu
            schemas[name] = build()
        }
        return buildJsonObject { put("\$ref", "#/components/schemas/$name") }
    }

    private fun errorSchema() = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("code") { put("type", "string") }
            putJsonObject("message") { put("type", "string") }
        }
        putJsonArray("required") { add("code"); add("message") }
    }
}

/** `./gradlew :server:exportOpenApi` buraya gelir. */
fun main(args: Array<String>) {
    val target = Paths.get(args.firstOrNull() ?: "openapi.json")
    Files.createDirectories(target.toAbsolutePath().parent)
    val json = Json { prettyPrint = true }
    Files.writeString(target, json.encodeToString(JsonObject.serializer(), OpenApi.document()) + "\n")
    println("OpenAPI şeması yazıldı: ${target.toAbsolutePath()}")
}
