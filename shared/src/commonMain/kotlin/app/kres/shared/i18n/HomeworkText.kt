package app.kres.shared.i18n

/**
 * Ödev takibi metinleri. [AppText.all] ve [EmbeddedTexts] bu nesneyi ekler; anahtarlar "homework." ile başlar.
 * Kullanım öbür metinlerle aynıdır: `HomeworkText.odevler()`.
 */
object HomeworkText {
    val odevler = TextKey("homework.odevler", "Ödevler")
    val odev = TextKey("homework.odev", "Ödev")
    val yeniOdev = TextKey("homework.yeni_odev", "Yeni ödev")
    val baslik = TextKey("homework.baslik", "Başlık")
    val aciklama = TextKey("homework.aciklama", "Açıklama (isteğe bağlı)")
    val teslimGunu = TextKey("homework.teslim_gunu", "Teslim günü (isteğe bağlı)")
    val teslim = TextKey("homework.teslim", "Teslim: {0}")
    val sinif = TextKey("homework.sinif", "Sınıf")
    val kimlere = TextKey("homework.kimlere", "Kimlere")
    val tumSinif = TextKey("homework.tum_sinif", "Tüm sınıf")
    val seciliCocuklar = TextKey("homework.secili_cocuklar", "Seçili çocuklar")
    val cocukSayisi = TextKey("homework.cocuk_sayisi", "{0} çocuk")
    val cocukSecin = TextKey("homework.cocuk_secin", "En az bir çocuk seçin")
    val fotograflar = TextKey("homework.fotograflar", "Fotoğraflar ({0}/{1})")
    val fotografEkle = TextKey("homework.fotograf_ekle", "Fotoğraf ekle")
    val fotografiKaldir = TextKey("homework.fotografi_kaldir", "Fotoğrafı kaldır: {0}")
    val odevFotografi = TextKey("homework.odev_fotografi", "Ödev fotoğrafı {0}")
    val odeviVer = TextKey("homework.odevi_ver", "Ödevi ver")
    val odevVerildi = TextKey("homework.odev_verildi", "Ödev verildi")
    val henuzOdevYok = TextKey("homework.henuz_odev_yok", "Henüz ödev yok")
    val yaptiSayisi = TextKey("homework.yapti_sayisi", "{0}/{1} yaptı")
    val yapti = TextKey("homework.yapti", "Yaptı ({0})")
    val henuzYapmadi = TextKey("homework.henuz_yapmadi", "Henüz yapmadı ({0})")
    val herkesYapti = TextKey("homework.herkes_yapti", "Herkes yaptı")
    val henuzYapanYok = TextKey("homework.henuz_yapan_yok", "Henüz yapan yok")
    val yaptik = TextKey("homework.yaptik", "Yaptık")
    val geriAl = TextKey("homework.geri_al", "Geri al")
    val yapildi = TextKey("homework.yapildi", "Yapıldı")
    val bekliyor = TextKey("homework.bekliyor", "Bekliyor")
    val isaretlendi = TextKey("homework.isaretlendi", "\"Yaptık\" işaretlendi")
    val geriAlindi = TextKey("homework.geri_alindi", "İşaret geri alındı")
    val fotografEklendi = TextKey("homework.fotograf_eklendi", "Fotoğraf eklendi")
    val fotografiDegistir = TextKey("homework.fotografi_degistir", "Fotoğrafı değiştir")
    val isaretleyen = TextKey("homework.isaretleyen", "{0} işaretledi")
    val veliFotografi = TextKey("homework.veli_fotografi", "{0} için velinin fotoğrafı")
    val sil = TextKey("homework.sil", "Ödevi sil")
    val silinsinMi = TextKey("homework.silinsin_mi", "Ödev silinsin mi?")
    val silmeAciklama = TextKey("homework.silme_aciklama", "Ödev, fotoğrafları ve velilerin işaretleri kalıcı olarak silinir.")
    val silindi = TextKey("homework.silindi", "Ödev silindi")

    val all: List<TextKey> = listOf(
        odevler, odev, yeniOdev, baslik, aciklama, teslimGunu, teslim, sinif, kimlere, tumSinif, seciliCocuklar, cocukSayisi,
        cocukSecin, fotograflar, fotografEkle, fotografiKaldir, odevFotografi, odeviVer, odevVerildi, henuzOdevYok, yaptiSayisi,
        yapti, henuzYapmadi, herkesYapti, henuzYapanYok, yaptik, geriAl, yapildi, bekliyor, isaretlendi, geriAlindi,
        fotografEklendi, fotografiDegistir, isaretleyen, veliFotografi, sil, silinsinMi, silmeAciklama, silindi,
    )

    /** Gömülü İngilizce paket (bkz. [EmbeddedTexts]). */
    val english: Map<String, String> = mapOf(
        "homework.odevler" to "Homework",
        "homework.odev" to "Homework",
        "homework.yeni_odev" to "New homework",
        "homework.baslik" to "Title",
        "homework.aciklama" to "Description (optional)",
        "homework.teslim_gunu" to "Due date (optional)",
        "homework.teslim" to "Due: {0}",
        "homework.sinif" to "Class",
        "homework.kimlere" to "Assign to",
        "homework.tum_sinif" to "Whole class",
        "homework.secili_cocuklar" to "Selected children",
        "homework.cocuk_sayisi" to "{0} children",
        "homework.cocuk_secin" to "Select at least one child",
        "homework.fotograflar" to "Photos ({0}/{1})",
        "homework.fotograf_ekle" to "Add photo",
        "homework.fotografi_kaldir" to "Remove photo: {0}",
        "homework.odev_fotografi" to "Homework photo {0}",
        "homework.odevi_ver" to "Assign homework",
        "homework.odev_verildi" to "Homework assigned",
        "homework.henuz_odev_yok" to "No homework yet",
        "homework.yapti_sayisi" to "{0}/{1} done",
        "homework.yapti" to "Done ({0})",
        "homework.henuz_yapmadi" to "Not yet ({0})",
        "homework.herkes_yapti" to "Everyone has done it",
        "homework.henuz_yapan_yok" to "Nobody has done it yet",
        "homework.yaptik" to "We did it",
        "homework.geri_al" to "Undo",
        "homework.yapildi" to "Done",
        "homework.bekliyor" to "To do",
        "homework.isaretlendi" to "Marked as done",
        "homework.geri_alindi" to "Mark removed",
        "homework.fotograf_eklendi" to "Photo added",
        "homework.fotografi_degistir" to "Change photo",
        "homework.isaretleyen" to "Marked by {0}",
        "homework.veli_fotografi" to "Guardian's photo for {0}",
        "homework.sil" to "Delete homework",
        "homework.silinsin_mi" to "Delete this homework?",
        "homework.silme_aciklama" to "The homework, its photos and the guardians' marks will be permanently deleted.",
        "homework.silindi" to "Homework deleted",
    )
}
