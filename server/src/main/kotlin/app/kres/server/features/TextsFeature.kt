package app.kres.server.features

import app.kres.server.core.ApiRegistry
import app.kres.server.core.Services
import app.kres.server.core.TextPacks
import app.kres.server.db.dbQuery
import app.kres.shared.api.Api

/**
 * Dil paketleri: giriş yapılmadan da okunur (giriş ekranı da çevrilir). Gizli bir şey içermez; yalnızca
 * Platform Yönetimi'nde değiştirilen arayüz metinleri. Düzenleme uç noktaları PlatformFeature'dadır.
 */
fun ApiRegistry.textsFeature(s: Services) {
    handle(Api.languages) { dbQuery { TextPacks.languages(includeDisabled = false) } }

    handle(Api.textPack) {
        val locale = pathString("locale")
        val since = queryInt("since") ?: 0
        dbQuery { TextPacks.pack(locale, since) }
    }
}
