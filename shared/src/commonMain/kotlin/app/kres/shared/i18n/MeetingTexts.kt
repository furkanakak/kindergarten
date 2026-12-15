package app.kres.shared.i18n

/**
 * Görüşme defterinin metinleri. [AppText.all] ve İngilizce paket ([EmbeddedTexts]) bunları buradan alır; anahtarlar
 * diğer metinler gibi "meetings." önekiyle sunucu dil paketinde düzenlenir.
 */
object MeetingText {
    val gorusmeler = TextKey("meetings.gorusmeler", "Görüşmeler")
    val gorusmelerim = TextKey("meetings.gorusmelerim", "Görüşmelerim")
    val gorusme = TextKey("meetings.gorusme", "Görüşme")
    val gorusmeIste = TextKey("meetings.gorusme_iste", "Görüşme iste")
    val gorusmePlanla = TextKey("meetings.gorusme_planla", "Görüşme planla")
    val tumu = TextKey("meetings.tumu", "Tümü")
    val yalnizBenim = TextKey("meetings.yalniz_benim", "Yalnız benim")
    val bekleyenler = TextKey("meetings.bekleyenler", "Bekleyen istekler")
    val yaklasanlar = TextKey("meetings.yaklasanlar", "Yaklaşan görüşmeler")
    val gecmis = TextKey("meetings.gecmis", "Geçmiş")
    val bosPersonel = TextKey("meetings.bos_personel", "Henüz görüşme yok. Veliler çocuğun sayfasından görüşme isteyebilir; siz de \"Görüşme planla\" ile planlayabilirsiniz.")
    val bosVeli = TextKey("meetings.bos_veli", "Henüz görüşme yok. Öğretmenle konuşmak isterseniz \"Görüşme iste\" ile uygun zamanlarınızı gönderin.")
    val bekleyenYok = TextKey("meetings.bekleyen_yok", "Yanıt bekleyen istek yok.")
    val konu = TextKey("meetings.konu", "Konu")
    val notIstegeBagli = TextKey("meetings.not_istege_bagli", "Kısa not (isteğe bağlı)")
    val uygunZamanlar = TextKey("meetings.uygun_zamanlar", "Uygun olduğunuz zamanlar")
    val uygunZamanNotu = TextKey("meetings.uygun_zaman_notu", "En fazla {0} zaman ekleyin; öğretmen birini seçer ya da başka bir saat önerir.")
    val zamanEkle = TextKey("meetings.zaman_ekle", "Zaman ekle")
    val zamaniKaldir = TextKey("meetings.zamani_kaldir", "Bu zamanı kaldır")
    val gun = TextKey("meetings.gun", "Gün")
    val baslangic = TextKey("meetings.baslangic", "Başlangıç")
    val bitis = TextKey("meetings.bitis", "Bitiş")
    val yerIstegeBagli = TextKey("meetings.yer_istege_bagli", "Yer (isteğe bağlı)")
    val gonder = TextKey("meetings.gonder", "Gönder")
    val cocuk = TextKey("meetings.cocuk", "Çocuk")
    val cocukSec = TextKey("meetings.cocuk_sec", "Çocuk seçin")
    val kabulEt = TextKey("meetings.kabul_et", "Kabul et")
    val iptalEt = TextKey("meetings.iptal_et", "İptal et")
    val gorustum = TextKey("meetings.gorustum", "Görüştüm")
    val baskaSaatOner = TextKey("meetings.baska_saat_oner", "Başka saat öner")
    val saatiDegistir = TextKey("meetings.saati_degistir", "Saati değiştir")
    val zamanSec = TextKey("meetings.zaman_sec", "Bir zaman seçin")
    val zamanSecNotu = TextKey("meetings.zaman_sec_notu", "Velinin önerdiği zamanlardan birini onaylayın.")
    val gerekceIstegeBagli = TextKey("meetings.gerekce_istege_bagli", "Gerekçe (isteğe bağlı, veliye gider)")
    val iptalBaslik = TextKey("meetings.iptal_baslik", "Görüşme iptal edilsin mi?")
    val retBaslik = TextKey("meetings.ret_baslik", "İstek reddedilsin mi?")
    val vazgec = TextKey("meetings.vazgec", "Vazgeç")
    val onaylandi = TextKey("meetings.onaylandi", "Görüşme onaylandı")
    val onerildi = TextKey("meetings.onerildi", "Yeni saat veliye önerildi")
    val reddedildi = TextKey("meetings.reddedildi", "İstek reddedildi")
    val iptalEdildi = TextKey("meetings.iptal_edildi", "Görüşme iptal edildi")
    val istekGonderildi = TextKey("meetings.istek_gonderildi", "Görüşme isteğiniz gönderildi")
    val planlandi = TextKey("meetings.planlandi", "Görüşme planlandı; velilere bildirildi")
    val kabulEdildi = TextKey("meetings.kabul_edildi", "Görüşme saati kesinleşti")
    val gorusulduIsaretlendi = TextKey("meetings.gorusuldu_isaretlendi", "Görüşüldü olarak işaretlendi; kaydı şimdi ya da sonra yazabilirsiniz")
    val kaydedildi = TextKey("meetings.kaydedildi", "Görüşme kaydı kaydedildi")
    val paylasildi = TextKey("meetings.paylasildi", "Özet veliyle paylaşıldı")
    val durumIstek = TextKey("meetings.durum_istek", "Onay bekliyor")
    val durumOneri = TextKey("meetings.durum_oneri", "Yeni saat önerildi")
    val durumPlanli = TextKey("meetings.durum_planli", "Planlandı")
    val durumGorusuldu = TextKey("meetings.durum_gorusuldu", "Görüşüldü")
    val durumRed = TextKey("meetings.durum_red", "Reddedildi")
    val durumIptal = TextKey("meetings.durum_iptal", "İptal edildi")
    val gorustumBekliyor = TextKey("meetings.gorustum_bekliyor", "Saati geçti · kaydı bekliyor")
    val istekZamanlari = TextKey("meetings.istek_zamanlari", "{0} uygun zaman")
    val isteyen = TextKey("meetings.isteyen", "İsteyen: {0}")
    val ustlenen = TextKey("meetings.ustlenen", "Görüşen: {0}")
    val onerilenSaat = TextKey("meetings.onerilen_saat", "Önerilen saat: {0}")
    val gerekce = TextKey("meetings.gerekce", "Gerekçe: {0}")
    val oneriVeliyeSoru = TextKey("meetings.oneri_veliye_soru", "Öğretmen bu saati önerdi. Uygunsa kabul edin.")
    val kayit = TextKey("meetings.kayit", "Görüşme kaydı")
    val kayitNotu = TextKey("meetings.kayit_notu", "Notlar, kararlar ve takip maddelerini yalnızca çocuğun sınıf öğretmenleri ve müdür görür.")
    val kayitIcinGorustum = TextKey("meetings.kayit_icin_gorustum", "Kayıt, görüşme yapıldıktan sonra yazılır. Görüşme saati geçince \"Görüştüm\" deyin.")
    val tarih = TextKey("meetings.tarih", "Görüşme tarihi")
    val saat = TextKey("meetings.saat", "Saat")
    val katilimcilar = TextKey("meetings.katilimcilar", "Katılımcılar")
    val notlar = TextKey("meetings.notlar", "Notlar")
    val kararlar = TextKey("meetings.kararlar", "Kararlar")
    val takipMaddeleri = TextKey("meetings.takip_maddeleri", "Takip maddeleri")
    val takipMaddesi = TextKey("meetings.takip_maddesi", "Takip maddesi")
    val maddeEkle = TextKey("meetings.madde_ekle", "Madde ekle")
    val maddeyiKaldir = TextKey("meetings.maddeyi_kaldir", "Maddeyi kaldır")
    val oncekiMaddeler = TextKey("meetings.onceki_maddeler", "Önceki görüşmelerden açık maddeler")
    val oncekiMaddeYok = TextKey("meetings.onceki_madde_yok", "Önceki görüşmelerden açık madde yok.")
    val yapildi = TextKey("meetings.yapildi", "Yapıldı")
    val maddeTarihi = TextKey("meetings.madde_tarihi", "{0} görüşmesinden")
    val ozet = TextKey("meetings.ozet", "Veliyle paylaşılan özet")
    val ozetNotu = TextKey("meetings.ozet_notu", "Veli yalnızca bu özeti görür; siz paylaşana kadar görmez.")
    val ozetPaylas = TextKey("meetings.ozet_paylas", "Özeti veliyle paylaş")
    val ozetPaylasildiTarih = TextKey("meetings.ozet_paylasildi_tarih", "Veliyle paylaşıldı · {0}")
    val ozetKaydetUyari = TextKey("meetings.ozet_kaydet_uyari", "Paylaşmadan önce kaydı kaydedin.")
    val kaydet = TextKey("meetings.kaydet", "Kaydı kaydet")
    val gorusmeOzeti = TextKey("meetings.gorusme_ozeti", "Görüşme özeti")
    val ozetHenuzYok = TextKey("meetings.ozet_henuz_yok", "Öğretmen özeti paylaşınca burada görünür.")
    val gorusmeyiAc = TextKey("meetings.gorusmeyi_ac", "Görüşmeyi aç")
    val bekleyenSayisi = TextKey("meetings.bekleyen_sayisi", "{0} bekleyen istek")
}

/** [MeetingText] anahtarlarının listesi ve İngilizcesi (ayrı tutulur ki diğer dosyalar az değişsin). */
object MeetingTexts {
    val all: List<TextKey> by lazy {
        with(MeetingText) {
            listOf(
                gorusmeler, gorusmelerim, gorusme, gorusmeIste, gorusmePlanla, tumu, yalnizBenim, bekleyenler, yaklasanlar, gecmis,
                bosPersonel, bosVeli, bekleyenYok, konu, notIstegeBagli, uygunZamanlar, uygunZamanNotu, zamanEkle, zamaniKaldir, gun,
                baslangic, bitis, yerIstegeBagli, gonder, cocuk, cocukSec, kabulEt, iptalEt, gorustum, baskaSaatOner, saatiDegistir,
                zamanSec, zamanSecNotu, gerekceIstegeBagli, iptalBaslik, retBaslik, vazgec, onaylandi, onerildi, reddedildi,
                iptalEdildi, istekGonderildi, planlandi, kabulEdildi, gorusulduIsaretlendi, kaydedildi, paylasildi, durumIstek,
                durumOneri, durumPlanli, durumGorusuldu, durumRed, durumIptal, gorustumBekliyor, istekZamanlari, isteyen, ustlenen,
                onerilenSaat, gerekce, oneriVeliyeSoru, kayit, kayitNotu, kayitIcinGorustum, tarih, saat, katilimcilar, notlar,
                kararlar, takipMaddeleri, takipMaddesi, maddeEkle, maddeyiKaldir, oncekiMaddeler, oncekiMaddeYok, yapildi,
                maddeTarihi, ozet, ozetNotu, ozetPaylas, ozetPaylasildiTarih, ozetKaydetUyari, kaydet, gorusmeOzeti, ozetHenuzYok,
                gorusmeyiAc, bekleyenSayisi,
            )
        }
    }

    val english: Map<String, String> by lazy {
        mapOf(
            "meetings.gorusmeler" to "Meetings",
            "meetings.gorusmelerim" to "My meetings",
            "meetings.gorusme" to "Meeting",
            "meetings.gorusme_iste" to "Request a meeting",
            "meetings.gorusme_planla" to "Schedule a meeting",
            "meetings.tumu" to "All",
            "meetings.yalniz_benim" to "Only mine",
            "meetings.bekleyenler" to "Pending requests",
            "meetings.yaklasanlar" to "Upcoming meetings",
            "meetings.gecmis" to "Past",
            "meetings.bos_personel" to "No meetings yet. Parents can request one from their child's page; you can also use \"Schedule a meeting\".",
            "meetings.bos_veli" to "No meetings yet. To talk with the teacher, send your available times with \"Request a meeting\".",
            "meetings.bekleyen_yok" to "No requests waiting for a reply.",
            "meetings.konu" to "Topic",
            "meetings.not_istege_bagli" to "Short note (optional)",
            "meetings.uygun_zamanlar" to "Times that suit you",
            "meetings.uygun_zaman_notu" to "Add up to {0} times; the teacher picks one or suggests another time.",
            "meetings.zaman_ekle" to "Add a time",
            "meetings.zamani_kaldir" to "Remove this time",
            "meetings.gun" to "Day",
            "meetings.baslangic" to "Start",
            "meetings.bitis" to "End",
            "meetings.yer_istege_bagli" to "Place (optional)",
            "meetings.gonder" to "Send",
            "meetings.cocuk" to "Child",
            "meetings.cocuk_sec" to "Choose a child",
            "meetings.kabul_et" to "Accept",
            "meetings.iptal_et" to "Cancel",
            "meetings.gorustum" to "Met",
            "meetings.baska_saat_oner" to "Suggest another time",
            "meetings.saati_degistir" to "Change time",
            "meetings.zaman_sec" to "Choose a time",
            "meetings.zaman_sec_notu" to "Approve one of the times the parent suggested.",
            "meetings.gerekce_istege_bagli" to "Reason (optional, sent to the parent)",
            "meetings.iptal_baslik" to "Cancel this meeting?",
            "meetings.ret_baslik" to "Decline this request?",
            "meetings.vazgec" to "Keep",
            "meetings.onaylandi" to "Meeting approved",
            "meetings.onerildi" to "New time suggested to the parent",
            "meetings.reddedildi" to "Request declined",
            "meetings.iptal_edildi" to "Meeting cancelled",
            "meetings.istek_gonderildi" to "Your meeting request was sent",
            "meetings.planlandi" to "Meeting scheduled; parents were notified",
            "meetings.kabul_edildi" to "Meeting time confirmed",
            "meetings.gorusuldu_isaretlendi" to "Marked as held; you can write the record now or later",
            "meetings.kaydedildi" to "Meeting record saved",
            "meetings.paylasildi" to "Summary shared with the parent",
            "meetings.durum_istek" to "Awaiting approval",
            "meetings.durum_oneri" to "New time suggested",
            "meetings.durum_planli" to "Scheduled",
            "meetings.durum_gorusuldu" to "Held",
            "meetings.durum_red" to "Declined",
            "meetings.durum_iptal" to "Cancelled",
            "meetings.gorustum_bekliyor" to "Time has passed · record pending",
            "meetings.istek_zamanlari" to "{0} available times",
            "meetings.isteyen" to "Requested by: {0}",
            "meetings.ustlenen" to "With: {0}",
            "meetings.onerilen_saat" to "Suggested time: {0}",
            "meetings.gerekce" to "Reason: {0}",
            "meetings.oneri_veliye_soru" to "The teacher suggested this time. Accept it if it suits you.",
            "meetings.kayit" to "Meeting record",
            "meetings.kayit_notu" to "Notes, decisions and follow-ups are visible only to the child's class teachers and the principal.",
            "meetings.kayit_icin_gorustum" to "The record is written after the meeting. Once the time has passed, tap \"Met\".",
            "meetings.tarih" to "Meeting date",
            "meetings.saat" to "Time",
            "meetings.katilimcilar" to "Attendees",
            "meetings.notlar" to "Notes",
            "meetings.kararlar" to "Decisions",
            "meetings.takip_maddeleri" to "Follow-ups",
            "meetings.takip_maddesi" to "Follow-up",
            "meetings.madde_ekle" to "Add follow-up",
            "meetings.maddeyi_kaldir" to "Remove follow-up",
            "meetings.onceki_maddeler" to "Open follow-ups from earlier meetings",
            "meetings.onceki_madde_yok" to "No open follow-ups from earlier meetings.",
            "meetings.yapildi" to "Done",
            "meetings.madde_tarihi" to "From the {0} meeting",
            "meetings.ozet" to "Summary shared with the parent",
            "meetings.ozet_notu" to "The parent sees only this summary, and only after you share it.",
            "meetings.ozet_paylas" to "Share summary with the parent",
            "meetings.ozet_paylasildi_tarih" to "Shared with the parent · {0}",
            "meetings.ozet_kaydet_uyari" to "Save the record before sharing.",
            "meetings.kaydet" to "Save record",
            "meetings.gorusme_ozeti" to "Meeting summary",
            "meetings.ozet_henuz_yok" to "The summary appears here once the teacher shares it.",
            "meetings.gorusmeyi_ac" to "Open meeting",
            "meetings.bekleyen_sayisi" to "{0} pending requests",
        )
    }
}
