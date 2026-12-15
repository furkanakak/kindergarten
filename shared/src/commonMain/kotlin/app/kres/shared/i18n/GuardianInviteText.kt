package app.kres.shared.i18n

/**
 * Veli profilindeki "Davet linki gönder" metinleri. [AppText.all] ve İngilizce paket ([EmbeddedTexts]) bunları buradan
 * alır (ayrı dosya: diğer dallarla çakışma az olsun).
 */
object GuardianInviteText {
    val davetLinkiGonder = TextKey("guardian_invite.davet_linki_gonder", "Davet linki gönder")
    val hesabiEtkin = TextKey("guardian_invite.hesabi_etkin", "Hesabı etkin; şifre sıfırlama linki gönderin.")
    val aciklama = TextKey(
        "guardian_invite.aciklama",
        "Hesabı kapatılan veli bu linkle yeniden kaydolur. Link tek kullanımlıktır; yenisi öncekini geçersiz kılar.",
    )
    val linkHazir = TextKey("guardian_invite.link_hazir", "Davet linki hazır")
    val linkAciklama = TextKey(
        "guardian_invite.link_aciklama",
        "Linki yalnızca veliye gönderin. {0} tarihine kadar geçerli, tek kullanımlık; açınca {1} numarasına kod gider.",
    )
    val linkAciklamaKodsuz = TextKey(
        "guardian_invite.link_aciklama_kodsuz",
        "Linki yalnızca veliye gönderin. {0} tarihine kadar geçerli ve tek kullanımlık.",
    )
    val kopyala = TextKey("guardian_invite.kopyala", "Linki kopyala")
    val kopyalandi = TextKey("guardian_invite.kopyalandi", "Link kopyalandı")
    val whatsapp = TextKey("guardian_invite.whatsapp", "WhatsApp ile paylaş")
    val paylasimMetni = TextKey("guardian_invite.paylasim_metni", "Kreş veli uygulaması davet linkiniz: {0}")
}

/** [GuardianInviteText] anahtarlarının listesi ve İngilizcesi. */
object GuardianInviteTexts {
    val all: List<TextKey> by lazy {
        with(GuardianInviteText) {
            listOf(davetLinkiGonder, hesabiEtkin, aciklama, linkHazir, linkAciklama, linkAciklamaKodsuz, kopyala, kopyalandi, whatsapp, paylasimMetni)
        }
    }

    val english: Map<String, String> by lazy {
        mapOf(
            "guardian_invite.davet_linki_gonder" to "Send invite link",
            "guardian_invite.hesabi_etkin" to "The account is active; send a password reset link.",
            "guardian_invite.aciklama" to "A parent whose account was closed signs up again with this link. It works once; a new link cancels the previous one.",
            "guardian_invite.link_hazir" to "Invite link ready",
            "guardian_invite.link_aciklama" to "Send the link only to the parent. Valid until {0}, single use; opening it sends a code to {1}.",
            "guardian_invite.link_aciklama_kodsuz" to "Send the link only to the parent. Valid until {0} and single use.",
            "guardian_invite.kopyala" to "Copy link",
            "guardian_invite.kopyalandi" to "Link copied",
            "guardian_invite.whatsapp" to "Share on WhatsApp",
            "guardian_invite.paylasim_metni" to "Your kindergarten parent app invite link: {0}",
        )
    }
}
