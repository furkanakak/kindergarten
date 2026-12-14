package app.kres.shared.api

import app.kres.shared.model.Feature
import app.kres.shared.model.Permission
import app.kres.shared.model.PlatformRole
import app.kres.shared.model.Role
import app.kres.shared.model.StaffModule
import app.kres.shared.model.staffModule
import kotlinx.serialization.KSerializer

enum class HttpVerb { GET, POST, PUT, DELETE }

enum class ParamType { STRING, DATE, INT, BOOLEAN }

/**
 * Uç noktanın hangi oturumla çağrıldığı.
 * - ORGANIZATION: kurum kullanıcıları (veli ve personel). Veli Uygulaması ve Kurum Paneli.
 * - PLATFORM: bizim ekip. Platform Yönetimi. Kurum uç noktaları platform oturumunu reddeder, tersi de geçerli.
 */
enum class Realm { ORGANIZATION, PLATFORM }

/**
 * İstek sınırı sınıfı. Sunucu her uç noktayı sınıfının sınırıyla korur; aşılırsa 429 `rate_limited`
 * ve `Retry-After` başlığı döner. Oturumlu isteklerde sayaç kullanıcı başına, oturumsuzlarda istemci adresi başınadır.
 * Sınırların sayısal değerleri sunucu ayarıdır (bkz. server/core/RateLimit.kt).
 */
enum class RateLimit {
    /** Oturumlu sıradan istekler: ekranlar, listeler, kayıtlar. */
    STANDARD,
    /** Oturumsuz okuma: marka, metin paketi, meta. */
    PUBLIC,
    /** Şifre ve kod deneyen ya da dışarıdan kayıt açan oturumsuz istekler: giriş, davet, şifre linki, ön kayıt. */
    SENSITIVE,
    /** Çok kişiye giden ya da ağır işler: toplu mesaj, SMS, hatırlatma, dışa aktarma. */
    BULK,
}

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
 *  4b. [module]             personelde bu modül açık mı? (yalnız muhasebe / yalnız servis olan kişiden gizlenenler)
 *  5. [allowWithoutConsent] zorunlu KVKK metinleri onaylanmadan çağrılabilir mi?
 * Platform uç noktalarında ([realm] = PLATFORM) 2-5 yerine [platformRoles] denetlenir.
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
    val realm: Realm = Realm.ORGANIZATION,
    /** Platform uç noktası için izinli platform rolleri (null = hepsi). */
    val platformRoles: Set<PlatformRole>? = null,
    /**
     * Kurum kapatılmış ve silinmeyi beklerken (30 gün) de çalışır. O sürede yalnızca kurum yöneticisi girebilir
     * ve yalnızca bu uç noktaları kullanabilir: oturum, verileri dışa aktarma.
     */
    val allowWhenClosed: Boolean = false,
    /** null: oturumlu uç noktada [RateLimit.STANDARD], oturumsuzda [RateLimit.PUBLIC]. */
    rateLimit: RateLimit? = null,
    /** Yerine yeni uç nokta gelen, yeni arayüz yayınlanınca kaldırılacak uç nokta (OpenAPI'de `deprecated`). */
    val deprecated: Boolean = false,
    /**
     * Personelin bu uç noktayı kullanması için açık olması gereken modül (bkz. [staffModules]); veliye uygulanmaz.
     * Varsayılan: kurum özelliğinin modülü.
     */
    val module: StaffModule? = feature?.staffModule,
    /**
     * Hesap düzeyinde uç nokta: yalnızca cihaz oturumunun açık olması gerekir, seçili bağlamın (üyeliğin) değil.
     * Bağlam listesi, bağlam değiştirme, davet kabulü ve çıkış böyledir: kişi bir kurumdan çıkarılsa da öbür
     * kurumlarına geçebilmelidir. Kurum verisi dönmez.
     */
    val accountLevel: Boolean = false,
) {
    val rateLimit: RateLimit = rateLimit ?: if (authenticated) RateLimit.STANDARD else RateLimit.PUBLIC

    init {
        require(realm == Realm.PLATFORM || platformRoles == null) { "$path: platformRoles yalnızca platform uç noktasında" }
        require(!accountLevel || (authenticated && realm == Realm.ORGANIZATION && roles == null && permission == null && feature == null)) {
            "$path: hesap düzeyindeki uç nokta rol, izin ya da modül taşımaz"
        }
        require(realm == Realm.ORGANIZATION || (roles == null && permission == null && feature == null)) {
            "$path: platform uç noktası kurum rolü, izni ya da modülü taşımaz"
        }
    }

    // Kapanan süslü parantez de kaçışlı olmalı: Android'in ICU regex motoru kaçışsız "}" görünce sınıfı yükleyemez.
    val pathParams: List<String> = Regex("\\{([a-zA-Z]+)\\}").findAll(path).map { it.groupValues[1] }.toList()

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
