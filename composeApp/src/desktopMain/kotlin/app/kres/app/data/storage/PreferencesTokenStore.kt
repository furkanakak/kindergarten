package app.kres.app.data.storage

import java.util.prefs.Preferences

/**
 * Masaüstünde oturum anahtarını işletim sisteminin kullanıcıya özel tercih deposunda tutar
 * (Windows: HKCU kayıt defteri, macOS: ~/Library/Preferences, Linux: ~/.java).
 *
 * Bu depo yalnızca oturum açmış işletim sistemi kullanıcısı tarafından okunabilir ama şifreli değildir.
 * Ortak kullanılan bilgisayarlarda çıkış yapılması önerilir. İşletim sisteminin anahtar zinciriyle
 * (Windows Credential Manager / macOS Keychain) değiştirmek için yalnızca bu sınıf değişir.
 */
class PreferencesTokenStore(
    private val prefs: Preferences = Preferences.userRoot().node("app/kres"),
) : TokenStore {
    override fun read(): String? = prefs.get(KEY_TOKEN, null)

    override fun write(token: String?) {
        if (token == null) prefs.remove(KEY_TOKEN) else prefs.put(KEY_TOKEN, token)
        prefs.flush()
    }

    private companion object {
        const val KEY_TOKEN = "token"
    }
}
