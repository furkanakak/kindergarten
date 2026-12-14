package app.kres.server.core

import app.kres.server.db.Languages
import app.kres.server.db.TextOverrides
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.CreateLanguageRequest
import app.kres.shared.i18n.EmbeddedTexts
import app.kres.shared.i18n.LanguageCode
import app.kres.shared.i18n.LanguageDto
import app.kres.shared.i18n.TextEntryDto
import app.kres.shared.i18n.TextPackDto
import app.kres.shared.i18n.Texts
import app.kres.shared.i18n.UpdateLanguageRequest
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.upsert
import java.util.UUID

/**
 * Dil paketleri. Anahtarların listesi ve Türkçe kaynak metinler koddadır ([AppText]); sunucu yalnızca
 * Platform Yönetimi'nden yapılan değişiklikleri saklar ve sürümler. İstemci "since" ile sorar, yalnızca
 * değişenleri alır. Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object TextPacks {
    const val MAX_TEXT_LENGTH = 2000
    private val keys by lazy { AppText.all.associateBy { it.id } }

    fun languages(includeDisabled: Boolean): List<LanguageDto> =
        Languages.selectAll().orderBy(Languages.code).map { it.toDto() }.filter { includeDisabled || it.enabled }

    fun pack(locale: String, since: Int): TextPackDto {
        val language = language(locale)
        if (!language[Languages.enabled]) notFound("Bu dil kullanılmıyor")
        val rows = TextOverrides.selectAll().where {
            if (since > 0) (TextOverrides.locale eq locale) and (TextOverrides.version greater since) else TextOverrides.locale eq locale
        }.toList()
        // Kodda artık olmayan anahtarlar gönderilmez (eski bir sürümden kalan değişiklikler).
        val known = rows.filter { it[TextOverrides.key] in keys }
        return TextPackDto(
            locale = locale,
            version = language[Languages.version],
            full = since <= 0,
            entries = known.mapNotNull { r -> r[TextOverrides.value]?.let { r[TextOverrides.key] to it } }.toMap(),
            removed = if (since > 0) known.filter { it[TextOverrides.value] == null }.map { it[TextOverrides.key] } else emptyList(),
        )
    }

    fun entries(locale: String): List<TextEntryDto> {
        language(locale)
        val embedded = if (locale == Texts.DEFAULT_LOCALE) emptyMap() else EmbeddedTexts.forLocale(locale)
        val overrides = TextOverrides.selectAll().where { TextOverrides.locale eq locale }
            .associate { it[TextOverrides.key] to it[TextOverrides.value] }
        return AppText.all.sortedBy { it.id }.map { key ->
            TextEntryDto(key = key.id, source = key.default, embedded = embedded[key.id], value = overrides[key.id])
        }
    }

    /** Değişiklikleri tek bir yeni sürüm olarak yayınlar; değişen satır sayısını döner. */
    fun update(locale: String, changes: Map<String, String?>, actor: UUID, now: Instant): Pair<LanguageDto, Int> {
        val language = language(locale)
        if (changes.isEmpty()) badRequest("Değişiklik yok")
        changes.forEach { (id, value) ->
            val key = keys[id] ?: badRequest("Bilinmeyen metin anahtarı: $id")
            if (value != null) {
                if (value.isBlank()) badRequest("$id boş olamaz; gömülü metne dönmek için değeri kaldırın")
                if (value.length > MAX_TEXT_LENGTH) badRequest("$id en çok $MAX_TEXT_LENGTH karakter olabilir")
                val expected = placeholderSet(key.default)
                if (placeholderSet(value) != expected) {
                    badRequest("$id metnindeki yer tutucular korunmalı: " + expected.sorted().joinToString(" ") { "{$it}" }.ifEmpty { "yer tutucu olmamalı" })
                }
            }
        }
        val version = language[Languages.version] + 1
        changes.forEach { (id, value) ->
            TextOverrides.upsert {
                it[TextOverrides.locale] = locale
                it[TextOverrides.key] = id
                it[TextOverrides.value] = value
                it[TextOverrides.version] = version
                it[updatedAt] = now
                it[updatedBy] = actor
            }
        }
        Languages.update({ Languages.code eq locale }) {
            it[Languages.version] = version
            it[updatedAt] = now
        }
        return language(locale).toDto() to changes.size
    }

    fun create(req: CreateLanguageRequest, now: Instant): LanguageDto {
        val code = req.code.trim()
        if (!LanguageCode.isValid(code)) badRequest("Dil kodu \"de\" ya da \"pt-BR\" biçiminde olmalı")
        val name = req.name.trim()
        if (name.isEmpty() || name.length > 40) badRequest("Dil adı 1-40 karakter olmalı")
        if (!Languages.selectAll().where { Languages.code eq code }.empty()) conflict("Bu dil zaten var", "language_exists")
        Languages.insert {
            it[Languages.code] = code
            it[Languages.name] = name
            it[rtl] = req.rtl
            it[updatedAt] = now
        }
        return language(code).toDto()
    }

    fun updateLanguage(locale: String, req: UpdateLanguageRequest, now: Instant): LanguageDto {
        language(locale)
        val name = req.name.trim()
        if (name.isEmpty() || name.length > 40) badRequest("Dil adı 1-40 karakter olmalı")
        if (locale == Texts.DEFAULT_LOCALE && !req.enabled) badRequest("Türkçe kapatılamaz; bütün metinlerin kaynağıdır")
        Languages.update({ Languages.code eq locale }) {
            it[Languages.name] = name
            it[enabled] = req.enabled
            it[rtl] = req.rtl
            it[updatedAt] = now
        }
        return language(locale).toDto()
    }

    private fun language(locale: String): ResultRow =
        Languages.selectAll().where { Languages.code eq locale }.singleOrNull() ?: notFound("Dil bulunamadı")

    private fun ResultRow.toDto() = LanguageDto(
        code = this[Languages.code], name = this[Languages.name], version = this[Languages.version],
        rtl = this[Languages.rtl], enabled = this[Languages.enabled],
    )

    private val placeholder = Regex("\\{(\\d+)\\}")
    private fun placeholderSet(text: String) = placeholder.findAll(text).map { it.groupValues[1].toInt() }.toSet()
}
