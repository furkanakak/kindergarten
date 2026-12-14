package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.app.data.storage.CacheStore
import app.kres.shared.api.Api
import app.kres.shared.i18n.EmbeddedTexts
import app.kres.shared.i18n.LanguageCode
import app.kres.shared.i18n.LanguageDto
import app.kres.shared.i18n.TextPackDto
import app.kres.shared.i18n.Texts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Sunucudan dil paketi alan kaynak; testte sahtesi verilir. */
interface TextSource {
    suspend fun languages(): List<LanguageDto>
    suspend fun pack(locale: String, since: Int): TextPackDto
}

class RemoteTextSource(private val api: ApiClient) : TextSource {
    override suspend fun languages() = api.get(Api.languages)
    override suspend fun pack(locale: String, since: Int) =
        api.get(Api.textPack, path = mapOf("locale" to locale), query = mapOf("since" to since))
}

/**
 * Uygulamanın dili ve metinleri.
 *
 * Açılışta ([start]) cihazdaki paket hemen kullanılır, ekran beklemez. Ardından [refresh] sunucuya yalnızca
 * "bu sürümden sonra ne değişti" diye sorar ve gelenleri paketin üstüne yazar. Sunucuya ulaşılamazsa cihazdaki
 * paket, o da yoksa uygulamaya gömülü metinler kullanılır ([Texts]).
 *
 * Dil seçimi: kullanıcının seçtiği dil → cihaz dili (destekleniyorsa) → Türkçe.
 */
class TextRepository(
    private val source: TextSource,
    private val cache: CacheStore,
    private val deviceLanguage: () -> String,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    @Serializable
    private data class CachedPack(val version: Int, val entries: Map<String, String>)

    private val _revision = MutableStateFlow(0)

    /** Metinler her değiştiğinde artar; arayüz bununla yeniden çizilir. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    val locale: String get() = Texts.locale

    /** Bilinen diller: son sunucu yanıtı, yoksa gömülü olanlar. */
    fun languages(): List<LanguageDto> =
        readLanguages() ?: EmbeddedTexts.locales.map { LanguageDto(code = it, name = EMBEDDED_NAMES[it] ?: it, version = 0) }

    /** Ağ beklemeden dili ve cihazdaki paketi uygular. */
    fun start() {
        apply(chooseLocale())
    }

    /** Sunucudan dil listesini ve seçili dilin değişikliklerini alır. Başarısızsa sessizce cihazdakiyle devam eder. */
    suspend fun refresh(): Boolean = runCatching {
        val remoteLanguages = source.languages()
        cache.write(KEY_LANGUAGES, json.encodeToString(ListSerializer(LanguageDto.serializer()), remoteLanguages))
        val locale = chooseLocale()
        val cached = readPack(locale)
        val remoteVersion = remoteLanguages.firstOrNull { it.code == locale }?.version ?: 0
        if (cached != null && cached.version >= remoteVersion && locale == Texts.locale) return@runCatching false
        val pack = source.pack(locale, since = cached?.version ?: 0)
        val entries = if (pack.full) pack.entries else (cached?.entries.orEmpty() - pack.removed.toSet()) + pack.entries
        cache.write(packKey(locale), json.encodeToString(CachedPack.serializer(), CachedPack(pack.version, entries)))
        apply(locale)
        true
    }.getOrElse { e ->
        if (e is kotlinx.coroutines.CancellationException) throw e
        false
    }

    /** Kullanıcının dil seçimi; paket hemen cihazdakiyle uygulanır, sonra sunucudan tazelenir. */
    suspend fun choose(locale: String) {
        cache.write(KEY_CHOICE, locale)
        apply(locale)
        refresh()
    }

    private fun apply(locale: String) {
        Texts.use(locale, readPack(locale)?.entries.orEmpty())
        _revision.value += 1
    }

    private fun chooseLocale(): String {
        val supported = languages().map { it.code }
        val choice = cache.read(KEY_CHOICE)
        if (choice != null && choice in supported) return choice
        val device = deviceLanguage()
        return listOf(device, LanguageCode.base(device)).firstOrNull { it in supported } ?: Texts.DEFAULT_LOCALE
    }

    private fun readLanguages(): List<LanguageDto>? = cache.read(KEY_LANGUAGES)?.let {
        runCatching { json.decodeFromString(ListSerializer(LanguageDto.serializer()), it) }.getOrNull()
    }?.takeIf { it.isNotEmpty() }

    private fun readPack(locale: String): CachedPack? = cache.read(packKey(locale))?.let {
        runCatching { json.decodeFromString(CachedPack.serializer(), it) }.getOrNull()
    }

    private fun packKey(locale: String) = "texts.$locale"

    private companion object {
        const val KEY_CHOICE = "texts.choice"
        const val KEY_LANGUAGES = "texts.languages"
        val EMBEDDED_NAMES = mapOf("tr" to "Türkçe", "en" to "English")
    }
}
