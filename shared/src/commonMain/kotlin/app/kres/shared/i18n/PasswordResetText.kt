package app.kres.shared.i18n

/**
 * "Şifremi unuttum" ekranı ve veli profilindeki "Şifre sıfırlama linki" metinleri. [AppText.all] ve İngilizce paket
 * ([EmbeddedTexts]) bunları buradan alır (ayrı dosya: diğer dallarla çakışma az olsun).
 */
object PasswordResetText {
    val sifremiUnuttum = TextKey("password_reset.sifremi_unuttum", "Şifremi unuttum")
    val aciklama = TextKey(
        "password_reset.aciklama",
        "Giriş e-postanızı yazın. Hesabınız varsa bu adrese tek kullanımlık bir şifre sıfırlama linki gönderilir; link 1 saat geçerlidir.",
    )
    val linkGonder = TextKey("password_reset.link_gonder", "Sıfırlama linki gönder")
    val gonderildi = TextKey(
        "password_reset.gonderildi",
        "Hesap varsa e-posta gönderildi. Gelen kutunuzu (ve istenmeyen klasörünü) kontrol edin; linkle yeni şifrenizi belirleyin.",
    )
    val girisDon = TextKey("password_reset.giris_don", "Girişe dön")
    val sifirlamaLinki = TextKey("password_reset.sifirlama_linki", "Şifre sıfırlama bağlantısı gönder")
    val sifirlamaAciklama = TextKey(
        "password_reset.sifirlama_aciklama",
        "Bağlantı yalnızca velinin kayıtlı e-postasına gider; siz görmezsiniz. Veli yeni şifresini kendisi belirler.",
    )
    val hesapKapali = TextKey("password_reset.hesap_kapali", "Hesap kapalı; şifre sıfırlanamaz. Yeniden kayıt için davet linki gönderin.")
    val onayBaslik = TextKey("password_reset.onay_baslik", "Şifre sıfırlama bağlantısı gönderilsin mi?")
    val onayMetni = TextKey(
        "password_reset.onay_metni",
        "{0} adlı velinin e-postasına tek kullanımlık, 1 saat geçerli bir bağlantı gider. Önceki bağlantı geçersiz olur.",
    )
    val gonder = TextKey("password_reset.gonder", "Gönder")
    val veliyeGonderildi = TextKey("password_reset.veliye_gonderildi", "Şifre yenileme bağlantısı velinin e-postasına gönderildi ({0})")
}

/** [PasswordResetText] anahtarlarının listesi ve İngilizcesi. */
object PasswordResetTexts {
    val all: List<TextKey> by lazy {
        with(PasswordResetText) {
            listOf(
                sifremiUnuttum, aciklama, linkGonder, gonderildi, girisDon, sifirlamaLinki, sifirlamaAciklama, hesapKapali,
                onayBaslik, onayMetni, gonder, veliyeGonderildi,
            )
        }
    }

    val english: Map<String, String> by lazy {
        mapOf(
            "password_reset.sifremi_unuttum" to "Forgot password",
            "password_reset.aciklama" to "Enter your sign-in email. If you have an account, a single-use password reset link is sent to it; the link is valid for 1 hour.",
            "password_reset.link_gonder" to "Send reset link",
            "password_reset.gonderildi" to "If an account exists, an email was sent. Check your inbox (and spam folder) and set a new password with the link.",
            "password_reset.giris_don" to "Back to sign in",
            "password_reset.sifirlama_linki" to "Send password reset link",
            "password_reset.sifirlama_aciklama" to "The link goes only to the parent's registered email; you don't see it. The parent sets the new password.",
            "password_reset.hesap_kapali" to "The account is closed; the password can't be reset. Send an invite link to sign up again.",
            "password_reset.onay_baslik" to "Send a password reset link?",
            "password_reset.onay_metni" to "A single-use link valid for 1 hour goes to {0}'s email. The previous link stops working.",
            "password_reset.gonder" to "Send",
            "password_reset.veliye_gonderildi" to "The password reset link was sent to the parent's email ({0})",
        )
    }
}
