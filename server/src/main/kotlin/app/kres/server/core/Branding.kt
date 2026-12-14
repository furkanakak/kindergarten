package app.kres.server.core

import app.kres.server.db.Organizations
import app.kres.server.db.dbQuery
import app.kres.server.storage.ObjectStorage
import app.kres.server.storage.StorageKeys
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.Base64
import java.util.UUID

/**
 * Kurum markası: ad, kısa ad, palet ve logo. Kurallar burada durur; Platform Yönetimi uç noktaları yalnızca çağırır.
 * Okuma tarafı ([toDto]) hem oturumdaki kullanıcıya hem giriş ekranına aynı markayı verir.
 */
object Branding {
    const val MAX_NAME_LENGTH = 80

    /** Kayıtlı paleti çözer: şablon seçiliyse şablonun güncel hâli, özel palet varsa o, yoksa ana renkten türetilen. */
    fun palette(row: ResultRow): BrandPalette =
        BrandPalettes.byId(row[Organizations.paletteId])?.palette
            ?: row[Organizations.brandPalette]?.let { runCatching { ApiJson.decodeFromString(BrandPalette.serializer(), it) }.getOrNull() }
            ?: BrandPalette.fromPrimary(row[Organizations.brandColor])

    fun toDto(row: ResultRow, storage: ObjectStorage): BrandingDto {
        val palette = palette(row)
        return BrandingDto(
            displayName = row[Organizations.name],
            primaryColor = palette.primary,
            logoUrl = row[Organizations.logoKey]?.let { storage.presignDownload(it) },
            palette = palette,
            paletteId = row[Organizations.paletteId]?.takeIf { BrandPalettes.byId(it) != null },
            version = row[Organizations.brandVersion],
            slug = row[Organizations.slug],
            paletteAuto = row[Organizations.paletteAuto],
            logoColor = row[Organizations.logoColor],
        )
    }

    /** Bir `dbQuery` içinden çağrılır. */
    fun update(s: Services, orgId: UUID, req: UpdateBrandingRequest): BrandingDto {
        val name = req.displayName.trim()
        if (name.isEmpty() || name.length > MAX_NAME_LENGTH) badRequest("Kurum adı 1-$MAX_NAME_LENGTH karakter olmalı")
        val slug = req.slug?.trim()?.lowercase()?.ifEmpty { null }
        if (slug != null) {
            if (!BrandSlug.isValid(slug)) badRequest("Kısa ad 3-40 karakter olmalı; küçük harf, rakam ve tire kullanılabilir")
            val taken = !Organizations.selectAll().where { (Organizations.slug eq slug) and (Organizations.id neq orgId) }.empty()
            if (taken) conflict("Bu kısa ad başka bir kurumda kullanılıyor", "slug_taken")
        }
        val template = req.paletteId?.let { BrandPalettes.byId(it) ?: badRequest("Böyle bir hazır palet yok") }
        val palette = template?.palette ?: normalized(req.palette ?: badRequest("Hazır palet seçin ya da özel palet girin"))
        val problems = palette.contrastProblems()
        if (problems.isNotEmpty()) badRequest("Palet okunaklı değil: " + problems.joinToString("; ") { it.message }, "palette_contrast")

        Organizations.update({ Organizations.id eq orgId }) {
            it[Organizations.name] = name
            it[Organizations.slug] = slug
            it[paletteId] = template?.id
            it[brandPalette] = if (template == null) ApiJson.encodeToString(BrandPalette.serializer(), palette) else null
            it[brandColor] = palette.primary
            it[paletteAuto] = false
            it[brandVersion] = current(orgId)[brandVersion] + 1
        }
        return toDto(current(orgId), s.storage)
    }

    /**
     * Müdürün palet seçimi: hazır paletlerden biri. null otomatik seçime döner: logodan çıkarılan renge en yakın
     * hazır palet (logo yoksa ya da renksizse varsayılan palet). Bir `dbQuery` içinden çağrılır.
     */
    fun setPalette(s: Services, orgId: UUID, paletteId: String?): BrandingDto {
        val row = current(orgId)
        val template = if (paletteId != null) BrandPalettes.byId(paletteId) ?: badRequest("Böyle bir hazır palet yok")
        else row[Organizations.logoColor]?.let { BrandPalettes.nearest(it) } ?: BrandPalettes.default
        Organizations.update({ Organizations.id eq orgId }) {
            it[Organizations.paletteId] = template.id
            it[brandPalette] = null
            it[brandColor] = template.palette.primary
            it[paletteAuto] = paletteId == null
            it[brandVersion] = row[brandVersion] + 1
        }
        return toDto(current(orgId), s.storage)
    }

    /** Logoyu değiştirir ya da kaldırır; eski logo dosyası silinir. `dbQuery` dışında çağrılır (depolamaya yazar). */
    suspend fun replaceLogo(s: Services, orgId: UUID, dataBase64: String?): BrandingDto {
        val bytes = dataBase64?.let { decode(it) }
        val contentType = bytes?.let { sniff(it) ?: badRequest("Logo PNG, JPEG ya da WebP olmalı") }
        val (oldKey, nextVersion) = dbQuery { current(orgId).let { it[Organizations.logoKey] to it[Organizations.brandVersion] + 1 } }
        val newKey = if (bytes != null && contentType != null) {
            StorageKeys.logo(orgId.toString(), nextVersion, contentType).also { s.storage.put(it, bytes, contentType) }
        } else null
        // Logonun baskın rengi; palet otomatikse en yakın hazır palete oturtulur (logo kaldırılınca palet aynı kalır).
        val color = bytes?.let { LogoColors.dominant(it) }
        val dto = dbQuery {
            val auto = current(orgId)[Organizations.paletteAuto]
            val template = if (auto) color?.let { BrandPalettes.nearest(it) } else null
            Organizations.update({ Organizations.id eq orgId }) {
                it[logoKey] = newKey
                it[logoColor] = color
                it[brandVersion] = nextVersion
                if (template != null) {
                    it[paletteId] = template.id
                    it[brandPalette] = null
                    it[brandColor] = template.palette.primary
                }
            }
            toDto(current(orgId), s.storage)
        }
        if (oldKey != null && oldKey != newKey) runCatching { s.storage.delete(oldKey) }
        return dto
    }

    private fun current(orgId: UUID): ResultRow =
        Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull() ?: notFound("Kurum bulunamadı")

    private fun normalized(p: BrandPalette): BrandPalette {
        val invalid = p.invalidColors()
        if (invalid.isNotEmpty()) badRequest("Renkler #RRGGBB biçiminde olmalı: " + invalid.joinToString { paletteColorLabel(it) })
        fun n(v: String) = Contrast.normalize(v)!!
        return BrandPalette(n(p.primary), n(p.onPrimary), n(p.secondary), n(p.onSecondary), n(p.background), n(p.surface), n(p.onSurface))
    }

    private fun decode(base64: String): ByteArray {
        val bytes = runCatching { Base64.getDecoder().decode(base64.substringAfter("base64,").trim()) }
            .getOrElse { badRequest("Logo okunamadı") }
        if (bytes.isEmpty()) badRequest("Logo boş")
        if (bytes.size > BrandLogo.MAX_BYTES) badRequest("Logo en çok ${BrandLogo.MAX_BYTES / 1024} KB olabilir")
        return bytes
    }

    /** Dosya türü uzantıdan ya da istemcinin söylediğinden değil, ilk baytlardan anlaşılır. */
    internal fun sniff(b: ByteArray): String? {
        fun at(i: Int, vararg v: Int) = b.size >= i + v.size && v.indices.all { (b[i + it].toInt() and 0xFF) == v[it] }
        return when {
            at(0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "image/png"
            at(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
            at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
            else -> null
        }
    }
}
