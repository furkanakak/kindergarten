package app.kres.server.core

/**
 * Günlüğe yazılan adreslerden gizli değerleri siler. Şifre linki token'ı ve davet kodu adreste taşınır;
 * günlüğü okuyan biri bunlarla hesap açamamalı ya da şifre belirleyememeli.
 */
object LogRedaction {
    private val secretSegments = Regex("^(/api/auth/(?:password-tokens|invites))/(?!(?:complete|redeem)$)[^/?]+")

    fun path(path: String): String = secretSegments.replace(path) { "${it.groupValues[1]}/***" }
}
