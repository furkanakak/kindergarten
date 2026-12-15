package app.kres.shared.i18n

import app.kres.shared.model.LessonArea

/**
 * Ders programı ekranlarının metinleri. [AppText] ile aynı kurallar: anahtar kimliği yayınlandıktan sonra değişmez;
 * Türkçe burada, İngilizcesi [english] içinde. [AppText.all] ve [EmbeddedTexts] bu listeleri ekler.
 */
object LessonPlanText {
    val baslik = TextKey("lesson.baslik", "Ders programı")
    val buHafta = TextKey("lesson.bu_hafta", "Bu hafta")
    val oncekiHafta = TextKey("lesson.onceki_hafta", "Önceki hafta")
    val sonrakiHafta = TextKey("lesson.sonraki_hafta", "Sonraki hafta")
    val haftaAraligi = TextKey("lesson.hafta_araligi", "{0} – {1}")
    val taslak = TextKey("lesson.taslak", "Taslak")
    val yayinda = TextKey("lesson.yayinda", "Yayında")
    val degisiklikVar = TextKey("lesson.degisiklik_var", "Bildirilmemiş değişiklik var")
    val taslakNotu = TextKey("lesson.taslak_notu", "Veliler taslağı görmez. Hazır olunca yayınlayın.")
    val yayinNotu = TextKey("lesson.yayin_notu", "Veliler bu haftayı görüyor. Değişiklikler hemen görünür; isterseniz velilere bildirin.")
    val yayinla = TextKey("lesson.yayinla", "Yayınla")
    val degisiklikleriBildir = TextKey("lesson.degisiklikleri_bildir", "Değişiklikleri bildir")
    val yayinlandi = TextKey("lesson.yayinlandi", "Ders programı yayınlandı")
    val bildirildi = TextKey("lesson.bildirildi", "Veliler bilgilendirildi")
    val oncekiHaftayiKopyala = TextKey("lesson.onceki_haftayi_kopyala", "Önceki haftayı kopyala")
    val kopyalandi = TextKey("lesson.kopyalandi", "Önceki haftanın programı bu haftaya kopyalandı")
    val dersEkle = TextKey("lesson.ders_ekle", "Ders ekle")
    val dersiDuzenle = TextKey("lesson.dersi_duzenle", "Dersi düzenle")
    val dersEklendi = TextKey("lesson.ders_eklendi", "Ders eklendi")
    val kaydedildi = TextKey("lesson.kaydedildi", "Ders kaydedildi")
    val silindi = TextKey("lesson.silindi", "Ders silindi")
    val dersiSil = TextKey("lesson.dersi_sil", "Dersi sil")
    val silinsinMi = TextKey("lesson.silinsin_mi", "\"{0}\" programdan silinsin mi?")
    val baslangic = TextKey("lesson.baslangic", "Başlangıç saati")
    val bitisIstegeBagli = TextKey("lesson.bitis_istege_bagli", "Bitiş saati (isteğe bağlı)")
    val bitisSonraOlmali = TextKey("lesson.bitis_sonra_olmali", "Bitiş, başlangıçtan sonra olmalı")
    val alan = TextKey("lesson.alan", "Alan")
    val dersBasligi = TextKey("lesson.ders_basligi", "Başlık")
    val kisaAciklama = TextKey("lesson.kisa_aciklama", "Kısa açıklama (isteğe bağlı)")
    val gun = TextKey("lesson.gun", "Gün")
    val gunBos = TextKey("lesson.gun_bos", "Bu gün için ders yok.")
    val haftaBos = TextKey("lesson.hafta_bos", "Bu hafta için ders programı henüz yayınlanmadı.")
    val haftaBosPersonel = TextKey("lesson.hafta_bos_personel", "Bu hafta için ders yok. Ders ekleyin ya da önceki haftayı kopyalayın.")
    val yalnizGoruntuleme = TextKey("lesson.yalniz_goruntuleme", "Bu sınıfın programını yalnızca görüntüleyebilirsiniz.")
    val bugununProgrami = TextKey("lesson.bugunun_programi", "Bugünün ders programı")
    val dahaFazla = TextKey("lesson.daha_fazla", "+{0} ders daha")
    val programiAc = TextKey("lesson.programi_ac", "Programı aç")
    val sinifYok = TextKey("lesson.sinif_yok", "Ders programı için bir sınıf gerekli.")
    val saatAraligi = TextKey("lesson.saat_araligi", "{0}–{1}")

    val areaLanguage = TextKey("lesson.alan_dil", "Türkçe dil")
    val areaArt = TextKey("lesson.alan_sanat", "Sanat")
    val areaMusic = TextKey("lesson.alan_muzik", "Müzik")
    val areaPlay = TextKey("lesson.alan_oyun", "Oyun")
    val areaScience = TextKey("lesson.alan_fen", "Fen")
    val areaMath = TextKey("lesson.alan_matematik", "Matematik")
    val areaMovement = TextKey("lesson.alan_hareket", "Hareket")
    val areaDrama = TextKey("lesson.alan_drama", "Drama")
    val areaValues = TextKey("lesson.alan_degerler", "Değerler")
    val areaOther = TextKey("lesson.alan_diger", "Diğer")

    /** Alanın dil paketindeki adı. */
    fun area(area: LessonArea): TextKey = when (area) {
        LessonArea.LANGUAGE -> areaLanguage
        LessonArea.ART -> areaArt
        LessonArea.MUSIC -> areaMusic
        LessonArea.PLAY -> areaPlay
        LessonArea.SCIENCE -> areaScience
        LessonArea.MATH -> areaMath
        LessonArea.MOVEMENT -> areaMovement
        LessonArea.DRAMA -> areaDrama
        LessonArea.VALUES -> areaValues
        LessonArea.OTHER -> areaOther
    }

    val all: List<TextKey> by lazy {
        listOf(
            baslik, buHafta, oncekiHafta, sonrakiHafta, haftaAraligi, taslak, yayinda, degisiklikVar, taslakNotu, yayinNotu,
            yayinla, degisiklikleriBildir, yayinlandi, bildirildi, oncekiHaftayiKopyala, kopyalandi, dersEkle, dersiDuzenle,
            dersEklendi, kaydedildi, silindi, dersiSil, silinsinMi, baslangic, bitisIstegeBagli, bitisSonraOlmali, alan,
            dersBasligi, kisaAciklama, gun, gunBos, haftaBos, haftaBosPersonel, yalnizGoruntuleme, bugununProgrami, dahaFazla,
            programiAc, sinifYok, saatAraligi,
        ) + LessonArea.entries.map { area(it) }
    }

    val english: Map<String, String> by lazy {
        mapOf(
            "lesson.baslik" to "Lesson plan",
            "lesson.bu_hafta" to "This week",
            "lesson.onceki_hafta" to "Previous week",
            "lesson.sonraki_hafta" to "Next week",
            "lesson.hafta_araligi" to "{0} – {1}",
            "lesson.taslak" to "Draft",
            "lesson.yayinda" to "Published",
            "lesson.degisiklik_var" to "Changes not yet announced",
            "lesson.taslak_notu" to "Parents don't see drafts. Publish when it's ready.",
            "lesson.yayin_notu" to "Parents can see this week. Changes show right away; you can let parents know.",
            "lesson.yayinla" to "Publish",
            "lesson.degisiklikleri_bildir" to "Announce changes",
            "lesson.yayinlandi" to "Lesson plan published",
            "lesson.bildirildi" to "Parents have been notified",
            "lesson.onceki_haftayi_kopyala" to "Copy previous week",
            "lesson.kopyalandi" to "Last week's plan was copied to this week",
            "lesson.ders_ekle" to "Add lesson",
            "lesson.dersi_duzenle" to "Edit lesson",
            "lesson.ders_eklendi" to "Lesson added",
            "lesson.kaydedildi" to "Lesson saved",
            "lesson.silindi" to "Lesson deleted",
            "lesson.dersi_sil" to "Delete lesson",
            "lesson.silinsin_mi" to "Remove \"{0}\" from the plan?",
            "lesson.baslangic" to "Start time",
            "lesson.bitis_istege_bagli" to "End time (optional)",
            "lesson.bitis_sonra_olmali" to "End time must be after the start",
            "lesson.alan" to "Area",
            "lesson.ders_basligi" to "Title",
            "lesson.kisa_aciklama" to "Short description (optional)",
            "lesson.gun" to "Day",
            "lesson.gun_bos" to "No lessons for this day.",
            "lesson.hafta_bos" to "This week's lesson plan hasn't been published yet.",
            "lesson.hafta_bos_personel" to "No lessons this week. Add one or copy the previous week.",
            "lesson.yalniz_goruntuleme" to "You can only view this class's plan.",
            "lesson.bugunun_programi" to "Today's lessons",
            "lesson.daha_fazla" to "+{0} more",
            "lesson.programi_ac" to "Open plan",
            "lesson.sinif_yok" to "A class is needed for the lesson plan.",
            "lesson.saat_araligi" to "{0}–{1}",
            "lesson.alan_dil" to "Language",
            "lesson.alan_sanat" to "Art",
            "lesson.alan_muzik" to "Music",
            "lesson.alan_oyun" to "Play",
            "lesson.alan_fen" to "Science",
            "lesson.alan_matematik" to "Math",
            "lesson.alan_hareket" to "Movement",
            "lesson.alan_drama" to "Drama",
            "lesson.alan_degerler" to "Values",
            "lesson.alan_diger" to "Other",
        )
    }
}
