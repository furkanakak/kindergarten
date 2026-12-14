package app.kres.app.data.storage

/**
 * Oturum anahtarının (JWT) saklandığı yer. Her platform kendi güvenli deposunu verir:
 *
 * - Android: [KeystoreTokenStore] → Android Keystore ile şifrelenmiş SharedPreferences
 * - iOS: KeychainTokenStore → iOS Keychain
 * - Masaüstü: PreferencesTokenStore → işletim sisteminin kullanıcı tercihleri
 *
 * Testlerde [InMemoryTokenStore] kullanılır. Arayüz bilinçli olarak küçük tutuldu: başka bir depoya
 * geçmek için yalnızca bu iki fonksiyonu yazan yeni bir sınıf yeterli.
 */
interface TokenStore {
    fun read(): String?

    /** null vermek anahtarı siler (çıkış). */
    fun write(token: String?)
}

/** Yalnızca bellekte tutar; uygulama kapanınca oturum düşer. Testler ve önizlemeler için. */
class InMemoryTokenStore(private var token: String? = null) : TokenStore {
    override fun read(): String? = token
    override fun write(token: String?) {
        this.token = token
    }
}
