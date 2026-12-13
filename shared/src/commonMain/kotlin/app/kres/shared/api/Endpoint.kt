package app.kres.shared.api

import app.kres.shared.model.Feature
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import kotlinx.serialization.KSerializer

enum class HttpVerb { GET, POST, PUT, DELETE }

enum class ParamType { STRING, DATE, INT, BOOLEAN }

data class QueryParam(
    val name: String,
    val type: ParamType = ParamType.STRING,
    val required: Boolean = false,
    val description: String = "",
)

/**
 * Tek bir API uç noktasının sözleşmesi. Sunucu rotaları, istemci çağrıları ve
 * OpenAPI şeması bu tanımdan türetilir; böylece üç taraf birbirinden kopamaz.
 *
 * Sunucu her istekte şu sırayla denetler (bkz. server/core/ApiRouting.kt):
 *  1. [authenticated]       oturum var mı?
 *  2. [roles]               rol bu uç noktayı çağırabilir mi? (null = her rol)
 *  3. [permission]          personelin bu izni var mı? (null = izin gerekmez)
 *  4. [feature]             kurumda bu modül açık mı? (null = her zaman açık)
 *  5. [allowWithoutConsent] zorunlu KVKK metinleri onaylanmadan çağrılabilir mi?
 * Ardından işleyici veri düzeyi kuralı uygular (ör. veli yalnızca kendi çocuğu).
 *
 * [path] Ktor biçiminde yol parametreleri içerir: `/api/groups/{groupId}/attendance`.
 * [request] null ise istek gövdesi yoktur.
 */
class Endpoint<Req : Any, Res : Any>(
    val method: HttpVerb,
    val path: String,
    val request: KSerializer<Req>?,
    val response: KSerializer<Res>,
    val tag: String,
    val summary: String,
    val authenticated: Boolean = true,
    val roles: Set<Role>? = null,
    val permission: Permission? = null,
    val feature: Feature? = null,
    val allowWithoutConsent: Boolean = false,
    val query: List<QueryParam> = emptyList(),
) {
    val pathParams: List<String> = Regex("\\{([a-zA-Z]+)}").findAll(path).map { it.groupValues[1] }.toList()

    val operationId: String = buildString {
        append(method.name.lowercase())
        path.removePrefix("/api/").split('/').filter { it.isNotBlank() }.forEach { seg ->
            val clean = seg.removePrefix("{").removeSuffix("}")
            val words = clean.split('-')
            words.forEach { w -> append(w.replaceFirstChar { it.uppercase() }) }
            if (seg.startsWith("{")) append("Id".takeIf { !clean.endsWith("Id") } ?: "")
        }
    }

    /** Yol parametrelerini doldurur: `fill("groupId" to "g1")` → `/api/groups/g1/attendance` */
    fun fill(vararg params: Pair<String, String>): String {
        var result = path
        params.forEach { (k, v) -> result = result.replace("{$k}", v) }
        require(!result.contains('{')) { "Eksik yol parametresi: $result" }
        return result
    }
}
