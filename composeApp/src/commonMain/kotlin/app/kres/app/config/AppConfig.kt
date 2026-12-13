package app.kres.app.config

/**
 * Uygulamanın derleme anında belirlenen ayarları.
 *
 * Değerler `composeApp/build.gradle.kts` içindeki `kres.*` Gradle özelliklerinden gelir ve
 * üretilen [BuildEnvironment] nesnesine yazılır. Kodun hiçbir yerinde sunucu adresi elle yazılmaz.
 */
data class AppConfig(
    /** API sunucusu, ör. `http://localhost:8080` ya da `https://api.ornek.com`. Sonunda `/` yok. */
    val apiBaseUrl: String,
    /**
     * Kuruma özel (white label) derlemede kurumun kimliği. Doluysa giriş ekranı o kurumun
     * adı ve rengiyle açılır. Ortak uygulamada null'dır; marka girişten sonra kullanıcının kurumundan gelir.
     */
    val brandOrganizationId: String?,
    /** Giriş ekranında ve pencere başlığında görünen uygulama adı. */
    val appDisplayName: String,
) {
    /** Yerel geliştirme sunucusuna mı bağlı? Giriş ekranında küçük bir uyarı gösterilir. */
    val isLocalServer: Boolean get() = !apiBaseUrl.startsWith("https://")

    companion object {
        fun fromBuild(): AppConfig = AppConfig(
            apiBaseUrl = BuildEnvironment.API_BASE_URL,
            brandOrganizationId = BuildEnvironment.BRAND_ORGANIZATION_ID.ifBlank { null },
            appDisplayName = BuildEnvironment.APP_DISPLAY_NAME,
        )
    }
}
