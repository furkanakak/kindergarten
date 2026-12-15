package app.kres.shared.i18n

/**
 * Uygulamadaki metinlerin anahtarları ve gömülü Türkçe hâlleri. Ekranlar metni buradan ister:
 * `Text(AppText.commonKaydet())`. Anahtar kimliği ("common.kaydet") sunucudaki dil paketlerinde ve
 * Platform Yönetimi metin düzenleyicisinde kullanılır; bir kez yayınlandıktan sonra değiştirilmez.
 *
 * Yeni metin eklemek: buraya bir satır, gerekiyorsa [EmbeddedTexts] içine çevirisi. Sunucu yeni anahtarı
 * kendiliğinden tanır (bu listeyi okur).
 */
object AppText {
    // ---- auth ----
    val authAdinizSoyadiniz = TextKey("auth.adiniz_soyadiniz", "Adınız soyadınız")
    val authDavetKodu = TextKey("auth.davet_kodu", "Davet kodu")
    val authDavetKodumVar = TextKey("auth.davet_kodum_var", "Davet kodum var")
    val authEPosta = TextKey("auth.e_posta", "E-posta")
    val authGelistirmeSunucusu = TextKey("auth.gelistirme_sunucusu", "Geliştirme sunucusu: {0}")
    val authGirisYap = TextKey("auth.giris_yap", "Giriş yap")
    val authHesabimiAc = TextKey("auth.hesabimi_ac", "Hesabımı aç")
    val authDavetCocuklari = TextKey("auth.davet_cocuklari", "{0} sizi {1} için veli olarak davet etti.")
    val mainCocukEklensinMi = TextKey("main.cocuk_eklensin_mi", "{0} hesabınıza eklensin mi?")
    val mainCocukEklemeAciklama = TextKey("main.cocuk_ekleme_aciklama", "Kurumunuz sizi {0} olarak ekledi.")
    val mainOnayla = TextKey("main.onayla", "Onayla")
    val mainReddet = TextKey("main.reddet", "Reddet")
    val mainVe = TextKey("main.ve", "ve")
    val authDogrulamaKodu = TextKey("auth.dogrulama_kodu", "Doğrulama kodu")
    val authKodGonder = TextKey("auth.kod_gonder", "Kod gönder")
    val authKoduYenidenGonder = TextKey("auth.kodu_yeniden_gonder", "Kodu yeniden gönder")
    val authDavetNumarayaBagli = TextKey("auth.davet_numaraya_bagli", "Davet {0} numarasına bağlı. Bu numaraya gelen kodu yazın.")
    val authKodGonderildi = TextKey("auth.kod_gonderildi", "Kod {0} numarasına gönderildi.")
    val authCocuguEkle = TextKey("auth.cocugu_ekle", "Çocuğu ekle")
    val moreTelefonNumarami = TextKey("more.telefon_numarami", "Telefon numaramı değiştir")
    val moreYeniNumara = TextKey("more.yeni_numara", "Yeni cep numarası")
    val moreNumaraAciklama = TextKey("more.numara_aciklama", "Yeni numaranıza bir kod gönderilir. Kodu yazınca hesabınız ve çocuklarınız yeni numarayla aynen sürer.")
    val moreNumaraDegisti = TextKey("more.numara_degisti", "Telefon numaranız değişti")
    val moreNumarayiDegistir = TextKey("more.numarayi_degistir", "Numarayı değiştir")
    val moreEpostaAdresim = TextKey("more.eposta_adresim", "E-posta adresimi değiştir")
    val moreYeniEposta = TextKey("more.yeni_eposta", "Yeni e-posta adresi")
    val moreMevcutSifre = TextKey("more.mevcut_sifre", "Mevcut şifreniz")
    val moreEpostaAciklama = TextKey("more.eposta_aciklama", "Yeni adresinize 6 haneli bir kod gönderilir. Kodu yazınca giriş adresiniz değişir; eski adresinize bilgi e-postası gider.")
    val moreEpostaKodGonderildi = TextKey("more.eposta_kod_gonderildi", "Kod {0} adresine gönderildi.")
    val moreEpostaDegisti = TextKey("more.eposta_degisti", "E-posta adresiniz değişti")
    val moreEpostayiDegistir = TextKey("more.epostayi_degistir", "E-postayı değiştir")
    val authKoduKontrolEt = TextKey("auth.kodu_kontrol_et", "Kodu kontrol et")
    val authKresinizinSizeGonderdigiDavetKodunu = TextKey("auth.kresinizin_size_gonderdigi_davet_kodunu_girin", "Kreşinizin size gönderdiği davet kodunu girin.")
    val authSifre = TextKey("auth.sifre", "Şifre")
    val authSifreEnAzKarakter = TextKey("auth.sifre_en_az_karakter", "Şifre (en az {0} karakter)")
    val authVeliUygulamasiVeKurumPaneli = TextKey("auth.veli_uygulamasi_ve_kurum_paneli", "Veli Uygulaması ve Kurum Paneli")

    // ---- calendar ----
    val closureBaslik = TextKey("closure.baslik", "Kurum hesabı kapatıldı")
    val closureAciklama = TextKey(
        "closure.aciklama",
        "Kurumun bütün verileri {0} tarihinde kalıcı olarak silinecek. Kayıtları, fotoğrafları ve videoları indirmek için Kurum Paneli'ne web tarayıcısından girin.",
    )
    val closureDestek = TextKey("closure.destek", "Hesabın yeniden açılmasını istiyorsanız platform destek ekibiyle görüşün.")
    val calendarEkle = TextKey("calendar.ekle", "Ekle")
    val calendarEtkinlik = TextKey("calendar.etkinlik", "Etkinlik")
    val calendarEtkinlikEklendi = TextKey("calendar.etkinlik_eklendi", "Etkinlik eklendi")
    val calendarEtkinlikler = TextKey("calendar.etkinlikler", "Etkinlikler")
    val calendarGirilmedi = TextKey("calendar.girilmedi", "Girilmedi")
    val calendarIcinIzin = TextKey("calendar.icin_izin", "{0} için izin")
    val calendarIzinFormuOnayRetBekleyen = TextKey("calendar.izin_formu_onay_ret_bekleyen", "İzin formu: {0} onay · {1} ret · {2} bekleyen")
    val calendarIzinVerildi = TextKey("calendar.izin_verildi", "İzin verildi")
    val calendarIzinVerilmedi = TextKey("calendar.izin_verilmedi", "İzin verilmedi")
    val calendarIzinVeriyorum = TextKey("calendar.izin_veriyorum", "İzin veriyorum")
    val calendarIzinVermiyorum = TextKey("calendar.izin_vermiyorum", "İzin vermiyorum")
    val calendarKararinizIletildi = TextKey("calendar.karariniz_iletildi", "Kararınız iletildi")
    val calendarMenuKaydedildi = TextKey("calendar.menu_kaydedildi", "Menü kaydedildi")
    val calendarOncekiAy = TextKey("calendar.onceki_ay", "Önceki ay")
    val calendarSonrakiAy = TextKey("calendar.sonraki_ay", "Sonraki ay")
    val calendarTakvim = TextKey("calendar.takvim", "Takvim")
    val calendarVelidenIzinFormuIste = TextKey("calendar.veliden_izin_formu_iste", "Veliden izin formu iste")
    val calendarYaklasanEtkinlikYok = TextKey("calendar.yaklasan_etkinlik_yok", "Yaklaşan etkinlik yok")
    val calendarYemekListesi = TextKey("calendar.yemek_listesi", "Yemek listesi")
    val calendarYeniEtkinlik = TextKey("calendar.yeni_etkinlik", "Yeni etkinlik")
    val calendarYerIstegeBagli = TextKey("calendar.yer_istege_bagli", "Yer (isteğe bağlı)")
    val calendarGunEtkinlikSayisi = TextKey("calendar.gun_etkinlik_sayisi", "{0} · {1} etkinlik")
    val calendarGunTekEtkinlik = TextKey("calendar.gun_tek_etkinlik", "{0} · 1 etkinlik")
    val calendarBuGunEtkinlikYok = TextKey("calendar.bu_gun_etkinlik_yok", "Bu gün için etkinlik yok")
    val calendarEtkinlikSayisi = TextKey("calendar.etkinlik_sayisi", "{0} etkinlik")
    val calendarTekEtkinlik = TextKey("calendar.tek_etkinlik", "1 etkinlik")

    // ---- classroom ----
    val classroomAnne = TextKey("classroom.anne", "Anne")
    val classroomBaba = TextKey("classroom.baba", "Baba")
    val classroomBekleniyor = TextKey("classroom.bekleniyor", "Bekleniyor")
    val classroomBuGunVerilecekIlacYok = TextKey("classroom.bu_gun_verilecek_ilac_yok", "Bu gün verilecek ilaç yok")
    val classroomBuSiniftaKayitliCocukYok = TextKey("classroom.bu_sinifta_kayitli_cocuk_yok", "Bu sınıfta kayıtlı çocuk yok")
    val classroomBugunGelenHerkeseUygulandi = TextKey("classroom.bugun_gelen_herkese_uygulandi", "Bugün gelen herkese uygulandı")
    val classroomBuyukanne = TextKey("classroom.buyukanne", "Büyükanne")
    val classroomBuyukbaba = TextKey("classroom.buyukbaba", "Büyükbaba")
    val classroomGecmisGununKayitlariYeniKayit = TextKey("classroom.gecmis_gunun_kayitlari_yeni_kayit_yalnizca", "Geçmiş günün kayıtları. Yeni kayıt yalnızca bugün için yapılabilir.")
    val classroomBaglantiGelinceGonderilecek = TextKey("classroom.baglanti_gelince_gonderilecek", "Bağlantı gelince gönderilecek")
    val classroomTumOgrenciler = TextKey("classroom.tum_ogrenciler", "Tüm öğrenciler")
    val classroomCocukBulunamadi = TextKey("classroom.cocuk_bulunamadi", "Çocuk bulunamadı")
    val classroomGecmisGunlerDegistirilemez = TextKey("classroom.gecmis_gunler_degistirilemez", "Geçmiş günler değiştirilemez")
    val classroomGeldi = TextKey("classroom.geldi", "{0} / {1} geldi")
    val classroomGeldi2 = TextKey("classroom.geldi_2", "Geldi")
    val classroomGelis = TextKey("classroom.gelis", "Geliş {0}")
    val classroomGelmedi = TextKey("classroom.gelmedi", "Gelmedi")
    val classroomHenuzGirilmediDuzenlemekIcinDokunun = TextKey("classroom.henuz_girilmedi_duzenlemek_icin_dokunun", "Henüz girilmedi · düzenlemek için dokunun")
    val classroomHerkeseUygula = TextKey("classroom.herkese_uygula", "Herkese uygula")
    val classroomIlac = TextKey("classroom.ilac", "İlaç")
    val classroomKalanlarGeldi = TextKey("classroom.kalanlar_geldi", "Kalanlar geldi")
    val classroomKaydedildi = TextKey("classroom.kaydedildi", "Kaydedildi")
    val classroomKaydediliyor = TextKey("classroom.kaydediliyor", "Kaydediliyor…")
    val classroomKaydet = TextKey("classroom.kaydet", "Kaydet ({0})")
    val classroomKayitYok = TextKey("classroom.kayit_yok", "Kayıt yok")
    val classroomKimeTeslimEdildi = TextKey("classroom.kime_teslim_edildi", "{0} kime teslim edildi?")
    val classroomOkulaUlasti = TextKey("classroom.okula_ulasti", "Okula ulaştı")
    val classroomServis = TextKey("classroom.servis", "Servis")
    val classroomTeslim = TextKey("classroom.teslim", "Teslim")
    val classroomTeslimAlaninAdi = TextKey("classroom.teslim_alanin_adi", "Teslim alanın adı")
    val classroomTeslimEdildi = TextKey("classroom.teslim_edildi", "Teslim edildi")
    val classroomUyku = TextKey("classroom.uyku", "Uyku: {0}")
    val classroomUykuDakika = TextKey("classroom.uyku_dakika", "Uyku (dakika)")
    val classroomVeliBildirdiGelmeyecek = TextKey("classroom.veli_bildirdi_gelmeyecek", "Veli bildirdi: gelmeyecek")
    val classroomVeliyeBildirildi = TextKey("classroom.veliye_bildirildi", "Veliye bildirildi")
    val classroomVeliyeNot = TextKey("classroom.veliye_not", "Veliye not")
    val classroomVerildi = TextKey("classroom.verildi", "Verildi")
    val classroomYakinligi = TextKey("classroom.yakinligi", "Yakınlığı")
    val classroomYalnizcaBugunGeldiIsaretliCocuklara = TextKey("classroom.yalnizca_bugun_geldi_isaretli_cocuklara_yazilir", "Yalnızca bugün \"geldi\" işaretli çocuklara yazılır. Boş bıraktığınız alanlar değişmez.")
    val classroomYemek = TextKey("classroom.yemek", "Yemek")
    val classroomYoklama = TextKey("classroom.yoklama", "Yoklama")
    val classroomYoklamaKaydedildi = TextKey("classroom.yoklama_kaydedildi", "Yoklama kaydedildi")

    // ---- common ----
    val commonAciklama = TextKey("common.aciklama", "Açıklama")
    val commonAgustos = TextKey("common.agustos", "Ağustos")
    val commonAidat = TextKey("common.aidat", "Aidat")
    val commonAidatYonetimi = TextKey("common.aidat_yonetimi", "Aidat yönetimi")
    val commonAnketler = TextKey("common.anketler", "Anketler")
    val commonAralik = TextKey("common.aralik", "Aralık")
    val commonAsiKarti = TextKey("common.asi_karti", "Aşı kartı")
    val commonAz = TextKey("common.az", "Az")
    val commonBaslangic = TextKey("common.baslangic", "Başlangıç")
    val commonBaslik = TextKey("common.baslik", "Başlık")
    val commonBeklenmeyenBirHataOlustu = TextKey("common.beklenmeyen_bir_hata_olustu", "Beklenmeyen bir hata oluştu")
    val commonBekliyor = TextKey("common.bekliyor", "Bekliyor")
    val commonBildirimler = TextKey("common.bildirimler", "Bildirimler")
    val commonBitis = TextKey("common.bitis", "Bitiş")
    val commonBugun = TextKey("common.bugun", "Bugün")
    val commonCarsamba = TextKey("common.carsamba", "Çarşamba")
    val commonCikisYap = TextKey("common.cikis_yap", "Çıkış yap")
    val commonCogu = TextKey("common.cogu", "Çoğu")
    val commonCuma = TextKey("common.cuma", "Cuma")
    val commonCumartesi = TextKey("common.cumartesi", "Cumartesi")
    val commonDosyaYuklenemedi = TextKey("common.dosya_yuklenemedi", "Dosya yüklenemedi ({0})")
    val commonEkim = TextKey("common.ekim", "Ekim")
    val commonEylul = TextKey("common.eylul", "Eylül")
    val commonGeri = TextKey("common.geri", "Geri")
    val commonGiren = TextKey("common.giren", "Giren: {0}")
    val commonGonder = TextKey("common.gonder", "Gönder")
    val commonHaziran = TextKey("common.haziran", "Haziran")
    val commonHenuzKayitYok = TextKey("common.henuz_kayit_yok", "Henüz kayıt yok")
    val commonHepsi = TextKey("common.hepsi", "Hepsi")
    val commonHic = TextKey("common.hic", "Hiç")
    val commonIkindi = TextKey("common.ikindi", "İkindi: {0}")
    val commonIkindi2 = TextKey("common.ikindi_2", "İkindi")
    val commonIlacTalimatlari = TextKey("common.ilac_talimatlari", "İlaç talimatları")
    val commonIstekBasarisizOldu = TextKey("common.istek_basarisiz_oldu", "İstek başarısız oldu ({0})")
    val commonKahvalti = TextKey("common.kahvalti", "Kahvaltı: {0}")
    val commonKahvalti2 = TextKey("common.kahvalti_2", "Kahvaltı")
    val commonKasim = TextKey("common.kasim", "Kasım")
    val commonKaydet = TextKey("common.kaydet", "Kaydet")
    val commonKime = TextKey("common.kime", "Kime")
    val commonKvkkVeGizlilik = TextKey("common.kvkk_ve_gizlilik", "KVKK ve gizlilik")
    val commonMart = TextKey("common.mart", "Mart")
    val commonMayis = TextKey("common.mayis", "Mayıs")
    val commonMesajlar = TextKey("common.mesajlar", "Mesajlar")
    val commonNisan = TextKey("common.nisan", "Nisan")
    val commonNotIstegeBagli = TextKey("common.not_istege_bagli", "Not (isteğe bağlı)")
    val commonOcak = TextKey("common.ocak", "Ocak")
    val commonOgle = TextKey("common.ogle", "Öğle: {0}")
    val commonOgle2 = TextKey("common.ogle_2", "Öğle")
    val commonOgleYemegi = TextKey("common.ogle_yemegi", "Öğle yemeği")
    val commonOncekiGun = TextKey("common.onceki_gun", "Önceki gün")
    val commonPazar = TextKey("common.pazar", "Pazar")
    val commonPazartesi = TextKey("common.pazartesi", "Pazartesi")
    val commonPersembe = TextKey("common.persembe", "Perşembe")
    val commonPersonel = TextKey("common.personel", "Personel")
    val commonRuhHali = TextKey("common.ruh_hali", "Ruh hâli")
    val commonSaatDk = TextKey("common.saat_dk", "{0} saat {1} dk")
    val commonSali = TextKey("common.sali", "Salı")
    val commonSonrakiGun = TextKey("common.sonraki_gun", "Sonraki gün")
    val commonSubat = TextKey("common.subat", "Şubat")
    val commonSunucudanBeklenmeyenBirYanitGeldi = TextKey("common.sunucudan_beklenmeyen_bir_yanit_geldi", "Sunucudan beklenmeyen bir yanıt geldi")
    val commonSunucuyaUlasilamadiInternetBaglantiniziKontrol = TextKey("common.sunucuya_ulasilamadi_internet_baglantinizi_kontrol_edin", "Sunucuya ulaşılamadı. İnternet bağlantınızı kontrol edin.")
    val commonTekrarDene = TextKey("common.tekrar_dene", "Tekrar dene")
    val commonTemmuz = TextKey("common.temmuz", "Temmuz")
    val commonTumKurum = TextKey("common.tum_kurum", "Tüm kurum")
    val commonTumu = TextKey("common.tumu", "Tümü")
    val commonUyumadi = TextKey("common.uyumadi", "Uyumadı")
    val commonVazgec = TextKey("common.vazgec", "Vazgeç")
    val commonYarisi = TextKey("common.yarisi", "Yarısı")
    val commonYayinla = TextKey("common.yayinla", "Yayınla")

    // ---- pencereler (alt sayfa, onay penceresi, kaydedilmemiş değişiklik) ----
    val dialogKapat = TextKey("dialog.kapat", "Kapat")
    val dialogDegisikliklerSilinsinMi = TextKey("dialog.degisiklikler_silinsin_mi", "Değişiklikler silinsin mi?")
    val dialogKaydedilmemisDegisiklikler = TextKey("dialog.kaydedilmemis_degisiklikler", "Kaydetmediğiniz bilgiler kaybolacak.")
    val dialogKaydetmedenCik = TextKey("dialog.kaydetmeden_cik", "Kaydetmeden çık")
    val dialogDuzenlemeyeDevamEt = TextKey("dialog.duzenlemeye_devam_et", "Düzenlemeye devam et")

    // ---- consent ----
    val consentAcikRizaKararlariniziIstediginizZaman = TextKey("consent.acik_riza_kararlarinizi_istediginiz_zaman_degistirebilirsiniz", "Açık rıza kararlarınızı istediğiniz zaman değiştirebilirsiniz.")
    val consentAcikRizaMetinleriniOnaylamakZorunda = TextKey("consent.acik_riza_metinlerini_onaylamak_zorunda_degilsiniz", "Açık rıza metinlerini onaylamak zorunda değilsiniz; onaylamazsanız yalnızca o işlem yapılmaz.")
    val consentAcikRizaSurum = TextKey("consent.acik_riza_surum", "Açık rıza: {0} · sürüm {1}")
    val consentAydinlatmaMetniSurum = TextKey("consent.aydinlatma_metni_surum", "Aydınlatma metni · sürüm {0}")
    val consentCikis = TextKey("consent.cikis", "Çıkış")
    val consentDahaAzGoster = TextKey("consent.daha_az_goster", "Daha az göster")
    val consentDevamEt = TextKey("consent.devam_et", "Devam et")
    val consentDevamEtmedenOnceKisiselVerilerinizin = TextKey("consent.devam_etmeden_once_kisisel_verilerinizin_nasil", "Devam etmeden önce kişisel verilerinizin nasıl işlendiğini okuyun. ")
    val consentDevamEtmekIcinHerMetne = TextKey("consent.devam_etmek_icin_her_metne_karar", "Devam etmek için her metne karar verin")
    val consentKararBekleniyor = TextKey("consent.karar_bekleniyor", "Karar bekleniyor")
    val consentKararTarihi = TextKey("consent.karar_tarihi", "Karar tarihi: {0}")
    val consentOkudumAnladim = TextKey("consent.okudum_anladim", "Okudum, anladım")
    val consentOkundu = TextKey("consent.okundu", "Okundu")
    val consentOnaylamiyorum = TextKey("consent.onaylamiyorum", "Onaylamıyorum")
    val consentOnaylandi = TextKey("consent.onaylandi", "Onaylandı")
    val consentOnaylanmadi = TextKey("consent.onaylanmadi", "Onaylanmadı")
    val consentOnayliyorum = TextKey("consent.onayliyorum", "Onaylıyorum")
    val consentRizamiGeriAl = TextKey("consent.rizami_geri_al", "Rızamı geri al")
    val consentTamaminiOku = TextKey("consent.tamamini_oku", "Tamamını oku")

    // ---- feed ----
    val feedAkis = TextKey("feed.akis", "Gönderi")
    val feedCocugunuzunEtiketlendigiFotografHenuzYok = TextKey("feed.cocugunuzun_etiketlendigi_fotograf_henuz_yok", "Çocuğunuzun etiketlendiği fotoğraf henüz yok")
    val feedCocuklarYuklenemediTekrarDene = TextKey("feed.cocuklar_yuklenemedi_tekrar_dene", "Çocuklar yüklenemedi, tekrar dene")
    val feedDuyuru = TextKey("feed.duyuru", "Duyuru")
    val feedDuyuruYayinlandi = TextKey("feed.duyuru_yayinlandi", "Duyuru yayınlandı")
    val feedDuyurular = TextKey("feed.duyurular", "Duyurular")
    val feedFotografPaylas = TextKey("feed.fotograf_paylas", "Fotoğraf paylaş")
    val feedFotografVeVideo = TextKey("feed.fotograf_ve_video", "Fotoğraf ve video")
    val feedFotografVideo = TextKey("feed.fotograf_video", "Fotoğraf / video")
    val feedFotografYalnizcaEtiketlenenCocuklarinVelilerine = TextKey("feed.fotograf_yalnizca_etiketlenen_cocuklarin_velilerine_gorunur", "Fotoğraf yalnızca etiketlenen çocukların velilerine görünür.")
    val feedHenuzDuyuruYok = TextKey("feed.henuz_duyuru_yok", "Henüz duyuru yok")
    val feedHenuzPaylasimYok = TextKey("feed.henuz_paylasim_yok", "Henüz paylaşım yok")
    val feedIzinYok = TextKey("feed.izin_yok", "{0} (izin yok)")
    val feedKb = TextKey("feed.kb", "{0} · {1} KB")
    val feedKimlerVar = TextKey("feed.kimler_var", "Kimler var?")
    val feedMetin = TextKey("feed.metin", "Metin")
    val feedPaylas = TextKey("feed.paylas", "Paylaş")
    val feedPaylasildiVelilereBildirimGitti = TextKey("feed.paylasildi_velilere_bildirim_gitti", "Paylaşıldı; velilere bildirim gitti")
    val feedVideoPaylas = TextKey("feed.video_paylas", "Video paylaş")
    val feedYeniDuyuru = TextKey("feed.yeni_duyuru", "Yeni duyuru")
    val feedYukleniyor = TextKey("feed.yukleniyor", "Yükleniyor…")
    val feedYeniGonderi = TextKey("feed.yeni_gonderi", "Yeni gönderi")
    val feedAlbumeFotografEkle = TextKey("feed.albume_fotograf_ekle", "Albüme fotoğraf ekle")
    val feedAlbumuneEklenir = TextKey("feed.albumune_eklenir", "{0} albümüne eklenir.")
    val feedFotografVideoSec = TextKey("feed.fotograf_video_sec", "Fotoğraf ve video seç")
    val feedTumOkul = TextKey("feed.tum_okul", "Tüm okul")
    val feedKimeGidecek = TextKey("feed.kime_gidecek", "Kime gidecek?")
    val feedSecilenSiniflarinVelileri = TextKey("feed.secilen_siniflarin_velileri", "Gönderi seçilen sınıflardaki çocukların velilerine görünür.")
    val feedTumOkulunVelileri = TextKey("feed.tum_okulun_velileri", "Gönderi okuldaki bütün velilere görünür.")
    val feedIzinsizCocuklar = TextKey("feed.izinsiz_cocuklar", "Fotoğraf izni olmayan çocuklar: {0}. Bu çocukları gönderide göstermeyin.")
    val feedDahaEkle = TextKey("feed.daha_ekle", "Fotoğraf / video ekle")
    val feedSeciliSayisi = TextKey("feed.secili_sayisi", "{0} fotoğraf, {1} video")
    val feedKaldir = TextKey("feed.kaldir", "Kaldır")
    val feedYukleniyorSayi = TextKey("feed.yukleniyor_sayi", "Yükleniyor {0}/{1}")
    val feedVideoCokBuyuk = TextKey("feed.video_cok_buyuk", "{0} eklenmedi: video en fazla {1} MB olabilir")
    val feedEnFazlaDosya = TextKey("feed.en_fazla_dosya", "Bir gönderide en fazla {0} fotoğraf / video olabilir")
    val feedHenuzGonderiYok = TextKey("feed.henuz_gonderi_yok", "Henüz gönderi yok")
    val feedSinifindaGonderiYok = TextKey("feed.sinifinda_gonderi_yok", "Çocuğunuzun sınıfında henüz gönderi yok")
    val feedSayfa = TextKey("feed.sayfa", "{0}/{1}")

    // ---- fees ----
    val feesAc = TextKey("fees.ac", "Aç")
    val feesAdOrOcak2027 = TextKey("fees.ad_or_ocak_2027", "Ad (ör. Ocak 2027)")
    val feesAidatHatirlatmasi = TextKey("fees.aidat_hatirlatmasi", "Aidat hatırlatması")
    val feesAidatKaydiYok = TextKey("fees.aidat_kaydi_yok", "Aidat kaydı yok")
    val feesBorcIcinHatirlatma = TextKey("fees.borc_icin_hatirlatma", "{0} borç için hatırlatma")
    val feesBuSuzgecteBorcYok = TextKey("fees.bu_suzgecte_borc_yok", "Bu süzgeçte borç yok")
    val feesDonemAc = TextKey("fees.donem_ac", "Dönem aç")
    val feesDonemAcildiBorclarYazildi = TextKey("fees.donem_acildi_borclar_yazildi", "Dönem açıldı, borçlar yazıldı")
    val feesDonemAcilincaTumAktifCocuklara = TextKey("fees.donem_acilinca_tum_aktif_cocuklara_bu", "Dönem açılınca tüm aktif çocuklara bu tutarda borç yazılır.")
    val feesGecikmis = TextKey("fees.gecikmis", "{0} gecikmiş")
    val feesHatirlat = TextKey("fees.hatirlat", "Hatırlat ({0})")
    val feesHatirlat2 = TextKey("fees.hatirlat_2", "Hatırlat")
    val feesHenuzAidatDonemiAcilmadi = TextKey("fees.henuz_aidat_donemi_acilmadi", "Henüz aidat dönemi açılmadı")
    val feesMesaj = TextKey("fees.mesaj", "Mesaj")
    val feesNotOrHavaleNakit = TextKey("fees.not_or_havale_nakit", "Not (ör. havale, nakit)")
    val feesOdemeTarihi = TextKey("fees.odeme_tarihi", "Ödeme tarihi: {0}")
    val feesOdendi = TextKey("fees.odendi", "Ödendi: {0}")
    val feesOdendi2 = TextKey("fees.odendi_2", "Ödendi")
    val feesOdendi3 = TextKey("fees.odendi_3", "{0}: ödendi")
    val feesOdendi4 = TextKey("fees.odendi_4", "{0} ödendi")
    val feesOdenmedi = TextKey("fees.odenmedi", "{0} ödenmedi")
    val feesOdenmediYap = TextKey("fees.odenmedi_yap", "Ödenmedi yap")
    val feesSonHatirlatma = TextKey("fees.son_hatirlatma", "Son hatırlatma: {0}")
    val feesSonOdeme = TextKey("fees.son_odeme", "{0} · son ödeme {1}")
    val feesSonOdeme2 = TextKey("fees.son_odeme_2", "Son ödeme: {0}")
    val feesTutarOr1250000 = TextKey("fees.tutar_or_12_500_00", "Tutar (₺, ör. 12.500,00)")
    val feesVelisineHatirlatma = TextKey("fees.velisine_hatirlatma", "{0} velisine hatırlatma")
    val feesVeliyeHatirlatmaGonderildi = TextKey("fees.veliye_hatirlatma_gonderildi", "{0} veliye hatırlatma gönderildi")
    val feesYeniAidatDonemi = TextKey("fees.yeni_aidat_donemi", "Yeni aidat dönemi")
    val feesYerTutucularVeliCocukDonem = TextKey("fees.yer_tutucular_veli_cocuk_donem_tutar", "Yer tutucular: {veli} {cocuk} {donem} {tutar} {sonOdeme}")
    val feesOncekiAy = TextKey("fees.onceki_ay", "Önceki ay")
    val feesSonrakiAy = TextKey("fees.sonraki_ay", "Sonraki ay")
    val feesHepsineHatirlat = TextKey("fees.hepsine_hatirlat", "Hepsine hatırlat")
    val feesHatirlatmaSonucu = TextKey("fees.hatirlatma_sonucu", "{0} veliye hatırlatma gönderildi ({1} borç)")
    val feesHatirlatmaAtlandi = TextKey("fees.hatirlatma_atlandi", "{0} borç son 24 saatte hatırlatıldığı için atlandı")
    val feesHatirlatilacakYok = TextKey("fees.hatirlatilacak_yok", "Hatırlatılacak ödenmemiş aidat yok")
    val feesGunGecikti = TextKey("fees.gun_gecikti", "{0} gün gecikti")
    val feesBekliyor = TextKey("fees.bekliyor", "Bekliyor")
    val feesBeklenen = TextKey("fees.beklenen", "Beklenen")
    val feesTahsilEdilen = TextKey("fees.tahsil_edilen", "Tahsil edilen")
    val feesKalan = TextKey("fees.kalan", "Kalan")
    val feesBuAyAidatYok = TextKey("fees.bu_ay_aidat_yok", "Bu ay için aidat kaydı yok")
    val feesTekSeferlikBorc = TextKey("fees.tek_seferlik_borc", "Tek seferlik borç")
    val feesTekSeferlikAciklama = TextKey("fees.tek_seferlik_aciklama", "Tek seferlik borç (ör. kayıt ücreti) bütün aktif çocuklara bu tutarda yazılır. Aylık aidatları sunucu her ay kendisi yazar.")
    val feesTekSeferlikYazildi = TextKey("fees.tek_seferlik_yazildi", "Tek seferlik borç yazıldı")
    val feesAidatGecmisi = TextKey("fees.aidat_gecmisi", "Aidat geçmişi")
    val feesAylikAidat = TextKey("fees.aylik_aidat", "Aylık aidat")
    val feesOdemeGunu = TextKey("fees.odeme_gunu", "Ödeme günü")
    val feesHerAyinGunu = TextKey("fees.her_ayin_gunu", "Her ayın {0}. günü")
    val feesOdenmemisAy = TextKey("fees.odenmemis_ay", "Ödenmemiş ay")
    val feesToplamBorc = TextKey("fees.toplam_borc", "Toplam borç")
    val feesAidatGirilmemis = TextKey("fees.aidat_girilmemis", "Aylık aidat girilmemiş")
    val feesAidatiDuzenle = TextKey("fees.aidati_duzenle", "Aidatı düzenle")
    val feesOdemeGunuAciklama = TextKey("fees.odeme_gunu_aciklama", "Ödeme günü 1-31 arasıdır; ayda o gün yoksa ayın son günü geçerlidir. Değişiklik gelecek aylara ve bu ayın henüz ödeme almamış aidatına uygulanır.")
    val feesAidatKaydedildi = TextKey("fees.aidat_kaydedildi", "Aidat kaydedildi")
    val feesBorcOzeti = TextKey("fees.borc_ozeti", "{0} ay ödenmedi · {1}")
    val feesBorcuYok = TextKey("fees.borcu_yok", "Borcu yok")
    val feesGecersizGun = TextKey("fees.gecersiz_gun", "1-31 arasında bir gün yazın")

    // ---- health ----
    val healthAciklamaIstegeBagli = TextKey("health.aciklama_istege_bagli", "Açıklama (isteğe bağlı)")
    val healthAsiEkle = TextKey("health.asi_ekle", "Aşı ekle")
    val healthAsiKaydi = TextKey("health.asi_kaydi", "Aşı kaydı")
    val healthAsiKaydiEklendi = TextKey("health.asi_kaydi_eklendi", "Aşı kaydı eklendi")
    val healthAsiKaydiGuncellendi = TextKey("health.asi_kaydi_guncellendi", "Aşı kaydı güncellendi")
    val healthAsiKaydiYokYapilanYa = TextKey("health.asi_kaydi_yok_yapilan_ya_da", "Aşı kaydı yok. Yapılan ya da yaklaşan aşıları ekleyerek öğretmenin de görmesini sağlayabilirsiniz.")
    val healthAsiKaydiniDuzelt = TextKey("health.asi_kaydini_duzelt", "Aşı kaydını düzelt")
    val healthAsiOrKkk = TextKey("health.asi_or_kkk", "Aşı (ör. KKK)")
    val healthAsiVeIlacKaydiIcin = TextKey("health.asi_ve_ilac_kaydi_icin_saglik", "Aşı ve ilaç kaydı için sağlık verisi açık rızası gerekiyor.")
    val healthBaslamadi = TextKey("health.baslamadi", "Başlamadı")
    val healthBitti = TextKey("health.bitti", "Bitti")
    val healthDevamEdiyor = TextKey("health.devam_ediyor", "Devam ediyor")
    val healthDoz = TextKey("health.doz", "Doz: {0}")
    val healthDozOr2Doz = TextKey("health.doz_or_2_doz", "Doz (ör. 2. doz)")
    val healthDozOr5Ml = TextKey("health.doz_or_5_ml", "Doz (ör. 5 ml)")
    val healthDuzelt = TextKey("health.duzelt", "Düzelt")
    val healthGizlilikVeIzinler = TextKey("health.gizlilik_ve_izinler", "Gizlilik ve izinler")
    val healthGundeBirdenCokDozIcin = TextKey("health.gunde_birden_cok_doz_icin_her", "Günde birden çok doz için her saat ayrı talimat olarak girilir.")
    val healthIlacinAdi = TextKey("health.ilacin_adi", "İlacın adı")
    val healthKaydiSilindi = TextKey("health.kaydi_silindi", "{0} kaydı silindi")
    val healthKaydiSilinecek = TextKey("health.kaydi_silinecek", "{0}{1} kaydı silinecek.")
    val healthKayitSilinsinMi = TextKey("health.kayit_silinsin_mi", "Kayıt silinsin mi?")
    val healthKayitliIlacTalimatiYok = TextKey("health.kayitli_ilac_talimati_yok", "Kayıtlı ilaç talimatı yok")
    val healthSaatSsDd = TextKey("health.saat_ss_dd", "Saat (SS:DD)")
    val healthSil = TextKey("health.sil", "Sil")
    val healthSonTarih = TextKey("health.son_tarih", "Son tarih: {0}")
    val healthSonTarih2 = TextKey("health.son_tarih_2", "Son tarih")
    val healthTalimat = TextKey("health.talimat", "Talimat")
    val healthTalimatOgretmeneIletildi = TextKey("health.talimat_ogretmene_iletildi", "Talimat öğretmene iletildi")
    val healthTalimatIptalEdilsinMi = TextKey("health.talimat_iptal_edilsin_mi", "Talimat iptal edilsin mi?")
    val healthTalimatiIptalEt = TextKey("health.talimati_iptal_et", "Talimatı iptal et")
    val healthTalimatiIptalEdildi = TextKey("health.talimati_iptal_edildi", "{0} talimatı iptal edildi")
    val healthTalimatIptalAciklama = TextKey("health.talimat_iptal_aciklama", "{0} ({1}) talimatı iptal edilecek. Kayıt silinmez; verilmiş dozlarla birlikte geçmişte kalır.")
    val healthIptalGerekcesi = TextKey("health.iptal_gerekcesi", "İptal gerekçesi")
    val healthIptalEt = TextKey("health.iptal_et", "İptal et")
    val healthIptalEdildi = TextKey("health.iptal_edildi", "İptal edildi")
    val healthIptalEden = TextKey("health.iptal_eden", "{0} iptal etti: {1}")
    val healthYapilanAsiIcinYapildigiGunu = TextKey("health.yapilan_asi_icin_yapildigi_gunu_yaklasan", "Yapılan aşı için yapıldığı günü, yaklaşan aşı için son tarihi yazın.")
    val healthYapildi = TextKey("health.yapildi", "Yapıldı: {0}")
    val healthYapildigiGun = TextKey("health.yapildigi_gun", "Yapıldığı gün")
    val healthYeniIlacTalimati = TextKey("health.yeni_ilac_talimati", "Yeni ilaç talimatı")

    // ---- main ----
    val mainSinif = TextKey("main.sinif", "Sınıf")

    // ---- media ----
    val mediaFotograf = TextKey("media.fotograf", "Fotoğraf")
    val mediaVideo = TextKey("media.video", "Video")

    // ---- messages ----
    val messagesBuCocugunKayitliVelisiYok = TextKey("messages.bu_cocugun_kayitli_velisi_yok", "Bu çocuğun kayıtlı velisi yok")
    val messagesHangiCocukIcin = TextKey("messages.hangi_cocuk_icin", "Hangi çocuk için?")
    val messagesHangiVeli = TextKey("messages.hangi_veli", "{0} · hangi veli?")
    val messagesHenuzMesajYok = TextKey("messages.henuz_mesaj_yok", "Henüz mesaj yok")
    val messagesIlkMesajiYazin = TextKey("messages.ilk_mesaji_yazin", "İlk mesajı yazın")
    val messagesMesajiniziYazin = TextKey("messages.mesajinizi_yazin", "Mesajınızı yazın")
    val messagesOgretmeneYaz = TextKey("messages.ogretmene_yaz", "Öğretmene yaz")
    val messagesSecilecekKimseYok = TextKey("messages.secilecek_kimse_yok", "Seçilecek kimse yok")
    val messagesVeliyeYaz = TextKey("messages.veliye_yaz", "Veliye yaz")
    val messagesPlatformBaslik = TextKey("messages.platform_baslik", "Platform · Sistem mesajı")
    val messagesSistemMesaji = TextKey("messages.sistem_mesaji", "Sistem mesajı")
    val messagesGonderildi = TextKey("messages.gonderildi", "Gönderildi")
    val messagesGoruldu = TextKey("messages.goruldu", "Görüldü")
    val messagesGorulduSaat = TextKey("messages.goruldu_saat", "Görüldü {0}")
    val messagesDun = TextKey("messages.dun", "Dün")

    // ---- more ----
    val moreDaha = TextKey("more.daha", "Daha")
    val moreDavetKoduylaCocukEkle = TextKey("more.davet_koduyla_cocuk_ekle", "Davet koduyla çocuk ekle")
    val moreDavetKoduAciklama = TextKey("more.davet_kodu_aciklama", "Kurumun verdiği kodu yazın. Çocuk hesabınıza eklenir; başka bir kurumdaysa üstteki seçiciden geçebilirsiniz.")
    val moreCocukEklendi = TextKey("more.cocuk_eklendi", "Çocuk hesabınıza eklendi")
    val contextCocukSec = TextKey("context.cocuk_sec", "Çocuk ya da kurum seç")
    val moreDil = TextKey("more.dil", "Dil")

    // ---- notifications ----
    val notificationsBildirimYok = TextKey("notifications.bildirim_yok", "Bildirim yok")
    val notificationsTumunuOkunduSay = TextKey("notifications.tumunu_okundu_say", "Tümünü okundu say")

    // ---- polls ----
    val pollsAnket = TextKey("polls.anket", "Anket")
    val pollsAnketYayinlandi = TextKey("polls.anket_yayinlandi", "Anket yayınlandı")
    val pollsBirdenCokSecilebilir = TextKey("polls.birden_cok_secilebilir", "Birden çok seçilebilir")
    val pollsBirdenCokSecilebilsin = TextKey("polls.birden_cok_secilebilsin", "Birden çok seçilebilsin")
    val pollsHenuzAnketYok = TextKey("polls.henuz_anket_yok", "Henüz anket yok")
    val pollsKapandi = TextKey("polls.kapandi", "Kapandı")
    val pollsKisiOyVerdi = TextKey("polls.kisi_oy_verdi", "{0} kişi oy verdi")
    val pollsOyVer = TextKey("polls.oy_ver", "Oy ver")
    val pollsOyumuDegistir = TextKey("polls.oyumu_degistir", "Oyumu değiştir")
    val pollsOyunuzKaydedildi = TextKey("polls.oyunuz_kaydedildi", "Oyunuz kaydedildi")
    val pollsSecenek = TextKey("polls.secenek", "Seçenek {0}")
    val pollsSecenekEkle = TextKey("polls.secenek_ekle", "Seçenek ekle")
    val pollsSon = TextKey("polls.son", "Son: {0}")
    val pollsSoru = TextKey("polls.soru", "Soru")
    val pollsYeniAnket = TextKey("polls.yeni_anket", "Yeni anket")
    val pollsOyVerenler = TextKey("polls.oy_verenler", "Oy verenler")
    val pollsSecenekOySayisi = TextKey("polls.secenek_oy_sayisi", "{0} · {1} oy")
    val pollsOyVerenleriGor = TextKey("polls.oy_verenleri_gor", "{0}: {1} oy. Oy verenleri gör")
    val pollsVeliYaDaCocukAra = TextKey("polls.veli_ya_da_cocuk_ara", "Veli ya da çocuk ara")
    val pollsBuSecenegeOyYok = TextKey("polls.bu_secenege_oy_yok", "Bu seçeneğe henüz oy veren yok")
    val pollsEslesenVeliYok = TextKey("polls.eslesen_veli_yok", "Aramayla eşleşen veli yok")
    val pollsAnonimYalnizcaSayilar = TextKey("polls.anonim_yalnizca_sayilar", "Anonim anket: kimin neye oy verdiği gösterilmez, yalnızca sayılar görünür")
    val pollsKapsamDisiVeli = TextKey("polls.kapsam_disi_veli", "{0} veli, erişiminiz dışındaki çocuklara bağlı olduğu için listelenmedi")
    val pollsOyTarihi = TextKey("polls.oy_tarihi", "Oy: {0}")
    val pollsAnonimAnket = TextKey("polls.anonim_anket", "Anonim anket")
    val pollsAnonimVeliNotu = TextKey("polls.anonim_veli_notu", "Oyunuz anonim: öğretmenler ve yönetim kimin neye oy verdiğini göremez")
    val pollsAnonimAciklama = TextKey("polls.anonim_aciklama", "Kimin neye oy verdiği kimseye (yönetim dahil) gösterilmez, yalnızca sayılar görünür. Yayınlandıktan sonra değiştirilemez.")

    // ---- staff ----
    val staffDegisiklikKaydi = TextKey("staff.degisiklik_kaydi", "Değişiklik kaydı")
    val staffGerekceIstegeBagli = TextKey("staff.gerekce_istege_bagli", "Gerekçe (isteğe bağlı)")
    val staffGeriAc = TextKey("staff.geri_ac", "Geri aç")
    val staffGeriAcildi = TextKey("staff.geri_acildi", "Geri açıldı: ")
    val staffHemenOturumdanDuserVeBir = TextKey("staff.hemen_oturumdan_duser_ve_bir_daha", "{0} hemen oturumdan düşer ve bir daha giriş yapamaz. Hesap ve geçmiş kayıtları silinmez; gerekirse geri açılabilir.")
    val staffHenuzPersonelYok = TextKey("staff.henuz_personel_yok", "Henüz personel yok")
    val staffHesabiGeriAcildi = TextKey("staff.hesabi_geri_acildi", "{0} hesabı geri açıldı")
    val staffHesapGeriAcilsinMi = TextKey("staff.hesap_geri_acilsin_mi", "Hesap geri açılsın mı?")
    val staffHicGirmedi = TextKey("staff.hic_girmedi", "hiç girmedi")
    val staffOrIstenAyrildi = TextKey("staff.or_isten_ayrildi", "Ör. işten ayrıldı")
    val staffSifreBelirlemedi = TextKey("staff.sifre_belirlemedi", "Şifre belirlemedi")
    val staffSistemdenCikar = TextKey("staff.sistemden_cikar", "Sistemden çıkar")
    val staffSistemdenCikarildi = TextKey("staff.sistemden_cikarildi", "{0} sistemden çıkarıldı")
    val staffSistemdenCikarildi2 = TextKey("staff.sistemden_cikarildi_2", "Sistemden çıkarıldı")
    val staffSistemdenCikarildi3 = TextKey("staff.sistemden_cikarildi_3", "Sistemden çıkarıldı: ")
    val staffSistemdenCikarilsinMi = TextKey("staff.sistemden_cikarilsin_mi", "Sistemden çıkarılsın mı?")
    val staffSonGiris = TextKey("staff.son_giris", "Son giriş: ")
    val staffYenidenGirisYapabilir = TextKey("staff.yeniden_giris_yapabilir", "{0} yeniden giriş yapabilir.")
    val staffYoneticiHesabiniYalnizcaYoneticiDegistirebilir = TextKey("staff.yonetici_hesabini_yalnizca_yonetici_degistirebilir", "Yönetici hesabını yalnızca yönetici değiştirebilir.")
    val staffEpostaProfilden = TextKey("staff.eposta_profilden", "Bu kişi e-postasını kendi profilinden değiştirebilir")
    val staffEpostaKullaniliyor = TextKey("staff.eposta_kullaniliyor", "Bu e-posta başka bir hesapta kullanılıyor")
    val staffGecerliEposta = TextKey("staff.gecerli_eposta", "Geçerli bir e-posta adresi yazın")
    val staffBilgileriDuzenle = TextKey("staff.bilgileri_duzenle", "Bilgileri düzenle")
    val staffKaydedildi = TextKey("staff.kaydedildi", "{0} kaydedildi")
    val staffAdSoyad = TextKey("staff.ad_soyad", "Ad soyad")
    val staffAdGerekli = TextKey("staff.ad_gerekli", "Ad gerekli")
    val staffEpostaNotu = TextKey("staff.eposta_notu", "E-posta değişirse kişi bundan sonra yeni adresle giriş yapar; iki adrese de bilgi e-postası gider.")

    // ---- today ----
    val todayAlerji = TextKey("today.alerji", "Alerji: {0}")
    val todayBildir = TextKey("today.bildir", "Bildir")
    val todayBuGunGelmeyecek = TextKey("today.bu_gun_gelmeyecek", "Bu gün gelmeyecek")
    val todayBuGunIcinMenuGirilmemis = TextKey("today.bu_gun_icin_menu_girilmemis", "Bu gün için menü girilmemiş")
    val todayBulutYolu = TextKey("today.bulut_yolu", "Günün bulut yolu")
    val todayGelisSaati = TextKey("today.gelis_saati", "Geliş saati")
    val todayGelmeyecek = TextKey("today.gelmeyecek", "{0}: gelmeyecek")
    val todayKreseGeldi = TextKey("today.krese_geldi", "Kreşe geldi")
    val todayGununMenusu = TextKey("today.gunun_menusu", "Günün menüsü")
    val todayIlaclar = TextKey("today.ilaclar", "İlaçlar")
    val todayKaydeden = TextKey("today.kaydeden", "Kaydeden: {0}")
    val todayNotunuz = TextKey("today.notunuz", "Notunuz")
    val todayOgretmenHenuzGirmedi = TextKey("today.ogretmen_henuz_girmedi", "Öğretmen henüz girmedi")
    val todayOgretmenNotu = TextKey("today.ogretmen_notu", "Öğretmen notu")
    val todayOgretmeneBildirildi = TextKey("today.ogretmene_bildirildi", "Öğretmene bildirildi")
    val todayOgretmeneBildirilecekIstersenizKisaBir = TextKey("today.ogretmene_bildirilecek_isterseniz_kisa_bir_not", "Öğretmene bildirilecek. İsterseniz kısa bir not ekleyin.")
    val todayServisVeTeslim = TextKey("today.servis_ve_teslim", "Servis ve teslim")
    val todaySonFotograflar = TextKey("today.son_fotograflar", "Son fotoğraflar")
    val todayUyku = TextKey("today.uyku", "Uyku")
    val todayVerildi = TextKey("today.verildi", "Verildi {0}")
    val todayYemekVeUyku = TextKey("today.yemek_ve_uyku", "Yemek ve uyku")
    val todayYoklama = TextKey("today.yoklama", "Yoklama")

    /** Bütün anahtarlar: sunucu ve Platform Yönetimi düzenleyicisi bu listeyi kullanır. */
    // ---- design ----
    val akisAdSoyad = TextKey("akis.ad_soyad", "Ad soyad")
    val akisAdSoyadIstegeBagli = TextKey("akis.ad_soyad_istege_bagli", "Ad soyad (isteğe bağlı)")
    val akisAidatTakibi = TextKey("akis.aidat_takibi", "Aidat takibi")
    val akisAlacak = TextKey("akis.alacak", "{0} alacak")
    val akisAlacakKaydedildi = TextKey("akis.alacak_kaydedildi", "Kaydedildi: {0} alacak")
    val akisAlbumler = TextKey("akis.albumler", "Albümler")
    val akisAlerji = TextKey("akis.alerji", "Alerji: {0}")
    val akisAnaSayfa = TextKey("akis.ana_sayfa", "Ana sayfa")
    val akisAnketBaslik = TextKey("akis.anket_baslik", "Anket: {0}")
    val akisAnneYaDaBaba = TextKey("akis.anne_ya_da_baba", "Anne ya da baba")
    val akisAyarlar = TextKey("akis.ayarlar", "Ayarlar")
    val akisBaskaBiri = TextKey("akis.baska_biri", "Başka biri")
    val akisBaskaBiriAlacak = TextKey("akis.baska_biri_alacak", "Başka biri alacak")
    val akisBekleyenDozYok = TextKey("akis.bekleyen_doz_yok", "Bekleyen doz yok")
    val akisBildirim = TextKey("akis.bildirim", "Bildirim")
    val akisBugunIlacYok = TextKey("akis.bugun_ilac_yok", "Bugün ilaç yok")
    val akisBugunkuTeslimler = TextKey("akis.bugunku_teslimler", "Bugünkü teslimler")
    val akisBugunkuYemek = TextKey("akis.bugunku_yemek", "Bugünkü yemek")
    val akisCikislar = TextKey("akis.cikislar", "Çıkışlar")
    val akisCocuk = TextKey("akis.cocuk", "Çocuk")
    val akisCocukAra = TextKey("akis.cocuk_ara", "Çocuk ara")
    val akisCocukSayisi = TextKey("akis.cocuk_sayisi", "{0} çocuk")
    val akisCocuklar = TextKey("akis.cocuklar", "Çocuklar")
    val akisCocuklarimVeKurumlarim = TextKey("akis.cocuklarim_ve_kurumlarim", "Çocuklarım ve kurumlarım")
    val akisDegistir = TextKey("akis.degistir", "Değiştir")
    val akisDevam = TextKey("akis.devam", "Devam")
    val akisDigerYetkililer = TextKey("akis.diger_yetkililer", "Diğer yetkili kişiler")
    val akisDozBekliyor = TextKey("akis.doz_bekliyor", "{0} doz bekliyor")
    val akisDozlarVerildi = TextKey("akis.dozlar_verildi", "Dozlar verildi")
    val akisDuyuruBaslik = TextKey("akis.duyuru_baslik", "Duyuru: {0}")
    val akisDuyuruYap = TextKey("akis.duyuru_yap", "Duyuru yap")
    val akisEposta = TextKey("akis.eposta", "E-posta")
    val akisEtkinligiAc = TextKey("akis.etkinligi_ac", "Etkinliği aç")
    val akisEtkinlik = TextKey("akis.etkinlik", "Etkinlik")
    val akisEtkinlikTakvimi = TextKey("akis.etkinlik_takvimi", "Etkinlik takvimi")
    val akisGeldiSayisi = TextKey("akis.geldi_sayisi", "{0}/{1} geldi")
    val akisGirildiSayisi = TextKey("akis.girildi_sayisi", "{0}/{1} girildi")
    val akisGonderiler = TextKey("akis.gonderiler", "Gönderiler")
    val akisGunlukRapor = TextKey("akis.gunluk_rapor", "Günlük rapor")
    val akisHenuzIsaretlenmedi = TextKey("akis.henuz_isaretlenmedi", "Henüz işaretlenmedi")
    val akisHesap = TextKey("akis.hesap", "Hesap")
    val akisIletisim = TextKey("akis.iletisim", "İletişim")
    val akisKaydedildi = TextKey("akis.kaydedildi", "Kaydedildi")
    val akisKayitlar = TextKey("akis.kayitlar", "Kayıtlar")
    val akisKimAlacak = TextKey("akis.kim_alacak", "Bugün {0}'i kim alacak?")
    val akisKimAlacakSec = TextKey("akis.kim_alacak_sec", "Kim alacak? Seçin")
    val akisKimNeYedi = TextKey("akis.kim_ne_yedi", "Kim ne yedi")
    val akisKisiEkle = TextKey("akis.kisi_ekle", "Kişi ekle")
    val akisKisiYok = TextKey("akis.kisi_yok", "Henüz kimse eklenmedi")
    val akisListedeYok = TextKey("akis.listede_yok", "Listede yok")
    val akisListeyiAc = TextKey("akis.listeyi_ac", "Listeyi aç")
    val akisMedyaSayisi = TextKey("akis.medya_sayisi", "{0} fotoğraf / video")
    val akisOgle = TextKey("akis.ogle", "Öğle: {0}")
    val akisPlanKaydi = TextKey("akis.plan_kaydi", "{0} · {1} kaydedildi. Öğretmen görür.")
    val akisPlanNotu = TextKey("akis.plan_notu", "Seçiminiz hemen kaydedilir ve öğretmen görür.")
    val akisPlanlama = TextKey("akis.planlama", "Planlama")
    val akisProfil = TextKey("akis.profil", "Profil")
    val akisProfilFotografi = TextKey("akis.profil_fotografi", "Profil fotoğrafı")
    val akisSinifSec = TextKey("akis.sinif_sec", "Sınıf seç")
    val akisSinifYok = TextKey("akis.sinif_yok", "Size atanmış sınıf yok.")
    val akisSonGun = TextKey("akis.son_gun", "Son gün: {0}")
    val akisTelefonIstegeBagli = TextKey("akis.telefon_istege_bagli", "Telefon (isteğe bağlı)")
    val akisTema = TextKey("akis.tema", "Tema")
    val akisTemaAcik = TextKey("akis.tema_acik", "Açık")
    val akisTemaKoyu = TextKey("akis.tema_koyu", "Koyu")
    val akisTemaNotu = TextKey("akis.tema_notu", "Seçim bu cihazda saklanır.")
    val akisTemaSistem = TextKey("akis.tema_sistem", "Sistem")
    val akisTeslimAlabilecekler = TextKey("akis.teslim_alabilecekler", "Teslim alabilecek kişiler")
    val akisTeslimEdildiSaat = TextKey("akis.teslim_edildi_saat", "Teslim edildi · {0}")
    val akisTeslimSayisi = TextKey("akis.teslim_sayisi", "{0}/{1} teslim")
    val akisVeliBildirimiYok = TextKey("akis.veli_bildirimi_yok", "Veli bugün için kimin alacağını bildirmedi.")
    val akisVeliPlani = TextKey("akis.veli_plani", "Veli: {0}")
    val akisYakinlik = TextKey("akis.yakinlik", "Yakınlık")
    val akisYakinlikIstegeBagli = TextKey("akis.yakinlik_istege_bagli", "Yakınlık (isteğe bağlı)")
    val akisYeni = TextKey("akis.yeni", "Yeni")
    val akisYeniFotograflar = TextKey("akis.yeni_fotograflar", "Yeni fotoğraflar")
    val akisYoklamayiAc = TextKey("akis.yoklamayi_ac", "Yoklamayı aç")
    val v2formsSaat = TextKey("v2forms.saat", "Saat")
    val v2formsSonOdemeGunu = TextKey("v2forms.son_odeme_gunu", "Son ödeme günü")
    val v2formsKapanisIstegeBagli = TextKey("v2forms.kapanis_istege_bagli", "Kapanış (isteğe bağlı)")
    val v2homeYoklamaHenuzAlinmadi = TextKey("v2home.yoklama_henuz_alinmadi", "Yoklama henüz alınmadı")
    val v2homeYoklamaIsaretleninceGorunur = TextKey("v2home.yoklama_isaretlenince_gorunur", "Öğretmen yoklamayı işaretleyince burada görünecek.")
    val v2homeTumSiniflar = TextKey("v2home.tum_siniflar", "Tüm sınıflar")
    val v2homeSinifAra = TextKey("v2home.sinif_ara", "Sınıf ara")
    val v2homeSinifBulunamadi = TextKey("v2home.sinif_bulunamadi", "Bu adla bir sınıf yok.")
    val v2peopleUlkeKodu = TextKey("v2people.ulke_kodu", "Ülke kodu")
    val v2peopleUlkeAra = TextKey("v2people.ulke_ara", "Ülke ya da kod ara")
    val v2peopleTelefonNumarasi = TextKey("v2people.telefon_numarasi", "Telefon numarası")
    val v2peopleGecerliTelefon = TextKey("v2people.gecerli_telefon", "Geçerli bir telefon numarası girin")
    val v2peopleDilAra = TextKey("v2people.dil_ara", "Dil ara")
    val v2peopleSonucYok = TextKey("v2people.sonuc_yok", "Sonuç yok")
    val v2peopleProfilFotografi = TextKey("v2people.profil_fotografi", "Profil fotoğrafı")
    val v2peopleFotografSec = TextKey("v2people.fotograf_sec", "Fotoğraf seç")
    val v2peopleFotografiKaldir = TextKey("v2people.fotografi_kaldir", "Fotoğrafı kaldır")
    val v2peopleFotografGuncellendi = TextKey("v2people.fotograf_guncellendi", "Profil fotoğrafınız güncellendi")
    val v2peopleFotografKaldirildi = TextKey("v2people.fotograf_kaldirildi", "Profil fotoğrafınız kaldırıldı")
    val v2peopleYalnizcaFotograf = TextKey("v2people.yalnizca_fotograf", "JPEG, PNG ya da WebP bir fotoğraf seçin")
    val v2peopleFotografCokBuyuk = TextKey("v2people.fotograf_cok_buyuk", "Fotoğraf en fazla {0} MB olabilir")
    val v2peopleFotografNotu = TextKey("v2people.fotograf_notu", "Fotoğrafınızı yalnızca siz değiştirebilirsiniz; kurumunuzdaki kişiler görür.")
    val v2peopleVeliler = TextKey("v2people.veliler", "Veliler")
    val v2peopleVeliAra = TextKey("v2people.veli_ara", "Veli ya da çocuk adıyla ara")
    val v2peopleHenuzVeliYok = TextKey("v2people.henuz_veli_yok", "Henüz veli yok")
    val v2peopleVeli = TextKey("v2people.veli", "Veli")
    val v2peopleCocuklari = TextKey("v2people.cocuklari", "Çocukları")
    val v2peopleTelefon = TextKey("v2people.telefon", "Telefon")
    val v2peopleAra = TextKey("v2people.ara", "Ara")
    val v2peopleMesajGonder = TextKey("v2people.mesaj_gonder", "Mesaj gönder")
    val v2peopleAraKisi = TextKey("v2people.ara_kisi", "Ara: {0}")
    val v2peopleMesajGonderKisi = TextKey("v2people.mesaj_gonder_kisi", "Mesaj gönder: {0}")
    val v2peopleNumaraKopyalandi = TextKey("v2people.numara_kopyalandi", "Bu cihaz arama yapamıyor; numara kopyalandı: {0}")
    val v2peopleAramaAcilamadi = TextKey("v2people.arama_acilamadi", "Arama açılamadı: {0}")
    val v2peopleHangiCocukIcin = TextKey("v2people.hangi_cocuk_icin", "Hangi çocuk için yazıyorsunuz?")
    val v2peopleHesapKapali = TextKey("v2people.hesap_kapali", "Hesap kapalı")
    val v2peopleAyrildi = TextKey("v2people.ayrildi", "Ayrıldı")
    val v2peopleCocuk = TextKey("v2people.cocuk", "Çocuk")
    val v2peopleSinif = TextKey("v2people.sinif", "Sınıf")
    val v2peopleDogumTarihi = TextKey("v2people.dogum_tarihi", "Doğum tarihi")
    val v2peopleVelisiYok = TextKey("v2people.velisi_yok", "Bu çocuğun bağlı velisi yok")
    val v2peopleBilgiler = TextKey("v2people.bilgiler", "Bilgiler")
    val v2peopleEposta = TextKey("v2people.eposta", "E-posta")
    val v2peopleSiniflari = TextKey("v2people.siniflari", "Sınıfları")
    val v2peopleIzinler = TextKey("v2people.izinler", "İzinler")
    val v2peopleCikarmaOnayMetni = TextKey("v2people.cikarma_onay_metni", "{0} oturumdan düşer ve giriş yapamaz. Kayıtlar silinmez; geri açılabilir.")
    val v2peopleKimAldi = TextKey("v2people.kim_aldi", "Kim aldı?")
    val v2peopleTeslimAlaninAdiIstege = TextKey("v2people.teslim_alanin_adi_istege", "Teslim alanın adı (isteğe bağlı)")
    val v2peopleTeslimSecin = TextKey("v2people.teslim_secin", "Listeden birini ya da yakınlığı seçin; ad isteğe bağlı.")
    val v2peopleKisiBulunamadi = TextKey("v2people.kisi_bulunamadi", "Kişi bulunamadı")
    val v2peopleSiz = TextKey("v2people.siz", "(siz)")
    val v2peopleAlerjiler = TextKey("v2people.alerjiler", "Alerjiler")
    val v2peopleVelisiniAc = TextKey("v2people.velisini_ac", "{0} ayrıntısı")
    val designTamam = TextKey("design.tamam", "Tamam")
    val designTemizle = TextKey("design.temizle", "Temizle")
    val authGiris = TextKey("auth.giris", "Giriş")
    val authVeliGirisi = TextKey("auth.veli_girisi", "Veli girişi")
    val authPersonelGirisi = TextKey("auth.personel_girisi", "Personel girişi")
    val authPersonelHesabi = TextKey("auth.personel_hesabi", "Bu hesap personel hesabı. Lütfen Personel girişini kullanın.")
    val authVeliHesabi = TextKey("auth.veli_hesabi", "Bu hesap veli hesabı. Lütfen Veli girişini kullanın.")
    val authPersonelGirisineGec = TextKey("auth.personel_girisine_gec", "Personel girişine geç")
    val authVeliGirisineGec = TextKey("auth.veli_girisine_gec", "Veli girişine geç")
    val authHosGeldiniz = TextKey("auth.hos_geldiniz", "Hoş geldiniz")
    val authOgretmenVePersonel = TextKey("auth.ogretmen_ve_personel", "Öğretmen ve personel")
    val authVeliGirisAciklama = TextKey("auth.veli_giris_aciklama", "Okula kayıtlı e-posta adresiniz ve şifrenizle girin.")
    val authPersonelGirisAciklama = TextKey("auth.personel_giris_aciklama", "Kurumun size verdiği e-posta ile girin. Yetkileriniz rolünüze göre açılır.")
    val feesGecmis = TextKey("fees.gecmis", "Geçmiş")
    val feesOdemelerOkuldaYapilir = TextKey("fees.odemeler_okulda_yapilir", "Ödemeler okulda yapılır. Okul ödemeyi kaydedince burada “Ödendi” olarak görürsünüz.")
    val designGecersizDeger = TextKey("design.gecersiz_deger", "Bu değer geçerli değil")
    val calendarGunKisaltmalari = TextKey("calendar.gun_kisaltmalari", "Pzt,Sal,Çar,Per,Cum,Cmt,Paz")
    val calendarTarih = TextKey("calendar.tarih", "Tarih")
    val calendarSaat = TextKey("calendar.saat", "Saat")
    val calendarYer = TextKey("calendar.yer", "Yer")
    val calendarTarihGgAaYyyy = TextKey("calendar.tarih_gg_aa_yyyy", "Tarih (GG.AA.YYYY)")
    val notificationsOkunmamis = TextKey("notifications.okunmamis", "{0} okunmamış")
    val notificationsOkunmamisFiltre = TextKey("notifications.okunmamis_filtre", "Okunmamış")
    val classroomIzinli = TextKey("classroom.izinli", "İzinli")
    val moreMenu = TextKey("more.menu", "Menü")
    val moreGrupGunluk = TextKey("more.grup_gunluk", "Her gün")
    val moreGrupGuncelle = TextKey("more.grup_guncelle", "Güncelle ve bildir")
    val moreGrupOlustur = TextKey("more.grup_olustur", "Oluştur ve paylaş")
    val moreGrupSinif = TextKey("more.grup_sinif", "Sınıf ve takip")
    val moreGrupYonetim = TextKey("more.grup_yonetim", "Yönetim")
    val moreCikisOnay = TextKey("more.cikis_onay", "Bu cihazdaki oturumunuz kapanır. Yeniden giriş yapabilirsiniz.")
    val todayCocukBugun = TextKey("today.cocuk_bugun", "{0} bugün")
    val todayGunaydin = TextKey("today.gunaydin", "Günaydın {0}")
    val todayIyiGunler = TextKey("today.iyi_gunler", "İyi günler {0}")
    val todayIyiAksamlar = TextKey("today.iyi_aksamlar", "İyi akşamlar {0}")
    val todayBugunOkulda = TextKey("today.bugun_okulda", "Bugün okulda")
    val todayOkulda = TextKey("today.okulda", "Okulda")
    val designBirSorunOldu = TextKey("design.bir_sorun_oldu", "Bir sorun oldu")
    val designHizliIslemler = TextKey("design.hizli_islemler", "Hızlı işlemler")
    val designHizliIslemNotu = TextKey("design.hizli_islem_notu", "Her işlemin menüde de kendi ekranı var.")
    val designYeniIslem = TextKey("design.yeni_islem", "Yeni işlem")
    val designEkle = TextKey("design.ekle", "Ekle")

    // ---- duyuru okundu ----
    val feedGorduSayisi = TextKey("feed.gordu_sayisi", "{0}/{1} gördü")
    val feedGorduAciklama = TextKey("feed.gordu_aciklama", "{1} veliden {0} kişi gördü. Listeyi aç")
    val feedKimlerGordu = TextKey("feed.kimler_gordu", "Kimler gördü?")
    val feedGorduSekme = TextKey("feed.gordu_sekme", "Gördü ({0})")
    val feedHenuzGormediSekme = TextKey("feed.henuz_gormedi_sekme", "Henüz görmedi ({0})")
    val feedOkurAra = TextKey("feed.okur_ara", "Veli, çocuk ya da sınıf ara")
    val feedHenuzKimseGormedi = TextKey("feed.henuz_kimse_gormedi", "Henüz kimse görmedi")
    val feedHerkesGordu = TextKey("feed.herkes_gordu", "Herkes gördü")
    val feedAramaylaEslesenVeliYok = TextKey("feed.aramayla_eslesen_veli_yok", "Aramayla eşleşen veli yok")
    val feedKitledeVeliYok = TextKey("feed.kitlede_veli_yok", "Bu duyurunun gittiği sınıflarda hesabı açık veli yok")
    val feedGorduSaat = TextKey("feed.gordu_saat", "Gördü · {0}")
    val feedOkunduKurali = TextKey("feed.okundu_kurali", "Duyurunun gittiği sınıflardaki çocukların velileri; birden çok çocuğu olan veli bir kez sayılır.")

    // ---- etkinlik izin listesi ----
    val calendarIzinListesi = TextKey("calendar.izin_listesi", "İzin listesi")
    val calendarIzinListesiniAc = TextKey("calendar.izin_listesini_ac", "{0}: {1}. İzin listesini aç")
    val calendarIzinVerdiSekme = TextKey("calendar.izin_verdi_sekme", "İzin verdi ({0})")
    val calendarVermediSekme = TextKey("calendar.vermedi_sekme", "Vermedi ({0})")
    val calendarBekliyorSekme = TextKey("calendar.bekliyor_sekme", "Bekliyor ({0})")
    val calendarCocukYaDaSinifAra = TextKey("calendar.cocuk_ya_da_sinif_ara", "Çocuk ya da sınıf ara")
    val calendarHenuzIzinVerenYok = TextKey("calendar.henuz_izin_veren_yok", "Henüz izin veren yok")
    val calendarIzinVermeyenYok = TextKey("calendar.izin_vermeyen_yok", "İzin vermeyen yok")
    val calendarBekleyenYok = TextKey("calendar.bekleyen_yok", "Bekleyen yok; bütün veliler yanıtladı")
    val calendarAramaylaEslesenCocukYok = TextKey("calendar.aramayla_eslesen_cocuk_yok", "Aramayla eşleşen çocuk yok")
    val calendarYanitlayan = TextKey("calendar.yanitlayan", "{0} yanıtladı · {1}")
    val calendarVelininYanitiBekleniyor = TextKey("calendar.velinin_yaniti_bekleniyor", "Velinin yanıtı bekleniyor")
    val calendarEtkinlikteCocukYok = TextKey("calendar.etkinlikte_cocuk_yok", "Bu etkinliğin sınıflarında çocuk yok")
    val calendarIzinListesiKurali = TextKey("calendar.izin_listesi_kurali", "Etkinliğin sınıflarındaki kayıtlı çocuklar. Karar etkinlik başlayana kadar değişebilir.")

    val all: List<TextKey> by lazy {
        PasswordResetTexts.all + LessonPlanText.all + listOf(
            akisAdSoyad,
            akisAdSoyadIstegeBagli,
            akisAidatTakibi,
            akisAlacak,
            akisAlacakKaydedildi,
            akisAlbumler,
            akisAlerji,
            akisAnaSayfa,
            akisAnketBaslik,
            akisAnneYaDaBaba,
            akisAyarlar,
            akisBaskaBiri,
            akisBaskaBiriAlacak,
            akisBekleyenDozYok,
            akisBildirim,
            akisBugunIlacYok,
            akisBugunkuTeslimler,
            akisBugunkuYemek,
            akisCikislar,
            akisCocuk,
            akisCocukAra,
            akisCocukSayisi,
            akisCocuklar,
            akisCocuklarimVeKurumlarim,
            akisDegistir,
            akisDevam,
            akisDigerYetkililer,
            akisDozBekliyor,
            akisDozlarVerildi,
            akisDuyuruBaslik,
            akisDuyuruYap,
            akisEposta,
            akisEtkinligiAc,
            akisEtkinlik,
            akisEtkinlikTakvimi,
            akisGeldiSayisi,
            akisGirildiSayisi,
            akisGonderiler,
            akisGunlukRapor,
            akisHenuzIsaretlenmedi,
            akisHesap,
            akisIletisim,
            akisKaydedildi,
            akisKayitlar,
            akisKimAlacak,
            akisKimAlacakSec,
            akisKimNeYedi,
            akisKisiEkle,
            akisKisiYok,
            akisListedeYok,
            akisListeyiAc,
            akisMedyaSayisi,
            akisOgle,
            akisPlanKaydi,
            akisPlanNotu,
            akisPlanlama,
            akisProfil,
            akisProfilFotografi,
            akisSinifSec,
            akisSinifYok,
            akisSonGun,
            akisTelefonIstegeBagli,
            akisTema,
            akisTemaAcik,
            akisTemaKoyu,
            akisTemaNotu,
            akisTemaSistem,
            akisTeslimAlabilecekler,
            akisTeslimEdildiSaat,
            akisTeslimSayisi,
            akisVeliBildirimiYok,
            akisVeliPlani,
            akisYakinlik,
            akisYakinlikIstegeBagli,
            akisYeni,
            akisYeniFotograflar,
            akisYoklamayiAc,
            v2formsSaat,
            v2formsSonOdemeGunu,
            v2formsKapanisIstegeBagli,
            v2homeYoklamaHenuzAlinmadi,
            v2homeYoklamaIsaretleninceGorunur,
            v2homeTumSiniflar,
            v2homeSinifAra,
            v2homeSinifBulunamadi,
            v2peopleUlkeKodu,
            v2peopleUlkeAra,
            v2peopleTelefonNumarasi,
            v2peopleGecerliTelefon,
            v2peopleDilAra,
            v2peopleSonucYok,
            v2peopleProfilFotografi,
            v2peopleFotografSec,
            v2peopleFotografiKaldir,
            v2peopleFotografGuncellendi,
            v2peopleFotografKaldirildi,
            v2peopleYalnizcaFotograf,
            v2peopleFotografCokBuyuk,
            v2peopleFotografNotu,
            v2peopleVeliler,
            v2peopleVeliAra,
            v2peopleHenuzVeliYok,
            v2peopleVeli,
            v2peopleCocuklari,
            v2peopleTelefon,
            v2peopleAra,
            v2peopleMesajGonder,
            v2peopleAraKisi,
            v2peopleMesajGonderKisi,
            v2peopleNumaraKopyalandi,
            v2peopleAramaAcilamadi,
            v2peopleHangiCocukIcin,
            v2peopleHesapKapali,
            v2peopleAyrildi,
            v2peopleCocuk,
            v2peopleSinif,
            v2peopleDogumTarihi,
            v2peopleVelisiYok,
            v2peopleBilgiler,
            v2peopleEposta,
            v2peopleSiniflari,
            v2peopleIzinler,
            v2peopleCikarmaOnayMetni,
            v2peopleKimAldi,
            v2peopleTeslimAlaninAdiIstege,
            v2peopleTeslimSecin,
            v2peopleKisiBulunamadi,
            v2peopleSiz,
            v2peopleAlerjiler,
            v2peopleVelisiniAc,
            designTamam,
            designTemizle,
            authGiris,
            authVeliGirisi,
            authPersonelGirisi,
            authPersonelHesabi,
            authVeliHesabi,
            authPersonelGirisineGec,
            authVeliGirisineGec,
            authHosGeldiniz,
            authOgretmenVePersonel,
            authVeliGirisAciklama,
            authPersonelGirisAciklama,
            feesGecmis,
            feesOdemelerOkuldaYapilir,
            feesOncekiAy,
            feesSonrakiAy,
            feesHepsineHatirlat,
            feesHatirlatmaSonucu,
            feesHatirlatmaAtlandi,
            feesHatirlatilacakYok,
            feesGunGecikti,
            feesBekliyor,
            feesBeklenen,
            feesTahsilEdilen,
            feesKalan,
            feesBuAyAidatYok,
            feesTekSeferlikBorc,
            feesTekSeferlikAciklama,
            feesTekSeferlikYazildi,
            feesAidatGecmisi,
            feesAylikAidat,
            feesOdemeGunu,
            feesHerAyinGunu,
            feesOdenmemisAy,
            feesToplamBorc,
            feesAidatGirilmemis,
            feesAidatiDuzenle,
            feesOdemeGunuAciklama,
            feesAidatKaydedildi,
            feesBorcOzeti,
            feesBorcuYok,
            feesGecersizGun,
            designGecersizDeger,
            calendarGunKisaltmalari,
            calendarTarih,
            calendarSaat,
            calendarYer,
            calendarTarihGgAaYyyy,
            notificationsOkunmamis,
            notificationsOkunmamisFiltre,
            classroomIzinli,
            moreMenu,
            moreGrupGunluk,
            moreGrupGuncelle,
            moreGrupOlustur,
            moreGrupSinif,
            moreGrupYonetim,
            moreCikisOnay,
            todayCocukBugun,
            todayGunaydin,
            todayIyiGunler,
            todayIyiAksamlar,
            todayBugunOkulda,
            todayOkulda,
            designBirSorunOldu,
            designHizliIslemler,
            calendarGunEtkinlikSayisi,
            calendarGunTekEtkinlik,
            calendarBuGunEtkinlikYok,
            calendarEtkinlikSayisi,
            calendarTekEtkinlik,
            feedYeniGonderi,
            feedAlbumeFotografEkle,
            feedAlbumuneEklenir,
            feedFotografVideoSec,
            designHizliIslemNotu,
            designYeniIslem,
            designEkle,
            authAdinizSoyadiniz,
            authDavetKodu,
            authDavetKodumVar,
            authEPosta,
            authGelistirmeSunucusu,
            authGirisYap,
            authHesabimiAc,
            authDavetCocuklari,
            mainCocukEklensinMi,
            mainCocukEklemeAciklama,
            mainOnayla,
            mainReddet,
            mainVe,
            authDogrulamaKodu,
            authKodGonder,
            authKoduYenidenGonder,
            authDavetNumarayaBagli,
            authKodGonderildi,
            authCocuguEkle,
            moreTelefonNumarami,
            moreYeniNumara,
            moreNumaraAciklama,
            moreNumaraDegisti,
            moreNumarayiDegistir,
            moreEpostaAdresim,
            moreYeniEposta,
            moreMevcutSifre,
            moreEpostaAciklama,
            moreEpostaKodGonderildi,
            moreEpostaDegisti,
            moreEpostayiDegistir,
            authKoduKontrolEt,
            authKresinizinSizeGonderdigiDavetKodunu,
            authSifre,
            authSifreEnAzKarakter,
            authVeliUygulamasiVeKurumPaneli,
            calendarEkle,
            closureAciklama,
            closureBaslik,
            closureDestek,
            calendarEtkinlik,
            calendarEtkinlikEklendi,
            calendarEtkinlikler,
            calendarGirilmedi,
            calendarIcinIzin,
            calendarIzinFormuOnayRetBekleyen,
            calendarIzinVerildi,
            calendarIzinVerilmedi,
            calendarIzinVeriyorum,
            calendarIzinVermiyorum,
            calendarKararinizIletildi,
            calendarMenuKaydedildi,
            calendarOncekiAy,
            calendarSonrakiAy,
            calendarTakvim,
            calendarVelidenIzinFormuIste,
            calendarYaklasanEtkinlikYok,
            calendarYemekListesi,
            calendarYeniEtkinlik,
            calendarYerIstegeBagli,
            classroomAnne,
            classroomBaba,
            classroomBaglantiGelinceGonderilecek,
            classroomBekleniyor,
            classroomBuGunVerilecekIlacYok,
            classroomBuSiniftaKayitliCocukYok,
            classroomBugunGelenHerkeseUygulandi,
            classroomBuyukanne,
            classroomBuyukbaba,
            classroomCocukBulunamadi,
            classroomGecmisGunlerDegistirilemez,
            classroomGecmisGununKayitlariYeniKayit,
            classroomGeldi,
            classroomGeldi2,
            classroomGelis,
            classroomGelmedi,
            classroomHenuzGirilmediDuzenlemekIcinDokunun,
            classroomHerkeseUygula,
            classroomIlac,
            classroomKalanlarGeldi,
            classroomKaydedildi,
            classroomKaydediliyor,
            classroomKaydet,
            classroomKayitYok,
            classroomKimeTeslimEdildi,
            classroomOkulaUlasti,
            classroomServis,
            classroomTeslim,
            classroomTeslimAlaninAdi,
            classroomTeslimEdildi,
            classroomTumOgrenciler,
            classroomUyku,
            classroomUykuDakika,
            classroomVeliBildirdiGelmeyecek,
            classroomVeliyeBildirildi,
            classroomVeliyeNot,
            classroomVerildi,
            classroomYakinligi,
            classroomYalnizcaBugunGeldiIsaretliCocuklara,
            classroomYemek,
            classroomYoklama,
            classroomYoklamaKaydedildi,
            commonAciklama,
            commonAgustos,
            commonAidat,
            commonAidatYonetimi,
            commonAnketler,
            commonAralik,
            commonAsiKarti,
            commonAz,
            commonBaslangic,
            commonBaslik,
            commonBeklenmeyenBirHataOlustu,
            commonBekliyor,
            commonBildirimler,
            commonBitis,
            commonBugun,
            commonCarsamba,
            commonCikisYap,
            commonCogu,
            commonCuma,
            commonCumartesi,
            commonDosyaYuklenemedi,
            commonEkim,
            commonEylul,
            commonGeri,
            commonGiren,
            commonGonder,
            commonHaziran,
            commonHenuzKayitYok,
            commonHepsi,
            commonHic,
            commonIkindi,
            commonIkindi2,
            commonIlacTalimatlari,
            commonIstekBasarisizOldu,
            commonKahvalti,
            commonKahvalti2,
            commonKasim,
            commonKaydet,
            commonKime,
            commonKvkkVeGizlilik,
            commonMart,
            commonMayis,
            commonMesajlar,
            commonNisan,
            commonNotIstegeBagli,
            commonOcak,
            commonOgle,
            commonOgle2,
            commonOgleYemegi,
            commonOncekiGun,
            commonPazar,
            commonPazartesi,
            commonPersembe,
            commonPersonel,
            commonRuhHali,
            commonSaatDk,
            commonSali,
            commonSonrakiGun,
            commonSubat,
            commonSunucudanBeklenmeyenBirYanitGeldi,
            commonSunucuyaUlasilamadiInternetBaglantiniziKontrol,
            commonTekrarDene,
            commonTemmuz,
            commonTumKurum,
            commonTumu,
            commonUyumadi,
            commonVazgec,
            commonYarisi,
            commonYayinla,
            dialogKapat,
            dialogDegisikliklerSilinsinMi,
            dialogKaydedilmemisDegisiklikler,
            dialogKaydetmedenCik,
            dialogDuzenlemeyeDevamEt,
            consentAcikRizaKararlariniziIstediginizZaman,
            consentAcikRizaMetinleriniOnaylamakZorunda,
            consentAcikRizaSurum,
            consentAydinlatmaMetniSurum,
            consentCikis,
            consentDahaAzGoster,
            consentDevamEt,
            consentDevamEtmedenOnceKisiselVerilerinizin,
            consentDevamEtmekIcinHerMetne,
            consentKararBekleniyor,
            consentKararTarihi,
            consentOkudumAnladim,
            consentOkundu,
            consentOnaylamiyorum,
            consentOnaylandi,
            consentOnaylanmadi,
            consentOnayliyorum,
            consentRizamiGeriAl,
            consentTamaminiOku,
            feedAkis,
            feedTumOkul,
            feedKimeGidecek,
            feedSecilenSiniflarinVelileri,
            feedTumOkulunVelileri,
            feedIzinsizCocuklar,
            feedDahaEkle,
            feedSeciliSayisi,
            feedKaldir,
            feedYukleniyorSayi,
            feedVideoCokBuyuk,
            feedEnFazlaDosya,
            feedHenuzGonderiYok,
            feedSinifindaGonderiYok,
            feedSayfa,
            feedCocugunuzunEtiketlendigiFotografHenuzYok,
            feedCocuklarYuklenemediTekrarDene,
            feedDuyuru,
            feedDuyuruYayinlandi,
            feedDuyurular,
            feedFotografPaylas,
            feedFotografVeVideo,
            feedFotografVideo,
            feedFotografYalnizcaEtiketlenenCocuklarinVelilerine,
            feedHenuzDuyuruYok,
            feedHenuzPaylasimYok,
            feedIzinYok,
            feedKb,
            feedKimlerVar,
            feedMetin,
            feedPaylas,
            feedPaylasildiVelilereBildirimGitti,
            feedVideoPaylas,
            feedYeniDuyuru,
            feedYukleniyor,
            feesAc,
            feesAdOrOcak2027,
            feesAidatHatirlatmasi,
            feesAidatKaydiYok,
            feesBorcIcinHatirlatma,
            feesBuSuzgecteBorcYok,
            feesDonemAc,
            feesDonemAcildiBorclarYazildi,
            feesDonemAcilincaTumAktifCocuklara,
            feesGecikmis,
            feesHatirlat,
            feesHatirlat2,
            feesHenuzAidatDonemiAcilmadi,
            feesMesaj,
            feesNotOrHavaleNakit,
            feesOdemeTarihi,
            feesOdendi,
            feesOdendi2,
            feesOdendi3,
            feesOdendi4,
            feesOdenmedi,
            feesOdenmediYap,
            feesSonHatirlatma,
            feesSonOdeme,
            feesSonOdeme2,
            feesTutarOr1250000,
            feesVelisineHatirlatma,
            feesVeliyeHatirlatmaGonderildi,
            feesYeniAidatDonemi,
            feesYerTutucularVeliCocukDonem,
            healthAciklamaIstegeBagli,
            healthAsiEkle,
            healthAsiKaydi,
            healthAsiKaydiEklendi,
            healthAsiKaydiGuncellendi,
            healthAsiKaydiYokYapilanYa,
            healthAsiKaydiniDuzelt,
            healthAsiOrKkk,
            healthAsiVeIlacKaydiIcin,
            healthBaslamadi,
            healthBitti,
            healthDevamEdiyor,
            healthDoz,
            healthDozOr2Doz,
            healthDozOr5Ml,
            healthDuzelt,
            healthGizlilikVeIzinler,
            healthGundeBirdenCokDozIcin,
            healthIlacinAdi,
            healthKaydiSilindi,
            healthKaydiSilinecek,
            healthKayitSilinsinMi,
            healthKayitliIlacTalimatiYok,
            healthSaatSsDd,
            healthSil,
            healthSonTarih,
            healthSonTarih2,
            healthTalimat,
            healthTalimatOgretmeneIletildi,
            healthTalimatIptalEdilsinMi,
            healthTalimatiIptalEt,
            healthTalimatiIptalEdildi,
            healthTalimatIptalAciklama,
            healthIptalGerekcesi,
            healthIptalEt,
            healthIptalEdildi,
            healthIptalEden,
            healthYapilanAsiIcinYapildigiGunu,
            healthYapildi,
            healthYapildigiGun,
            healthYeniIlacTalimati,
            mainSinif,
            mediaFotograf,
            mediaVideo,
            messagesBuCocugunKayitliVelisiYok,
            messagesHangiCocukIcin,
            messagesHangiVeli,
            messagesHenuzMesajYok,
            messagesIlkMesajiYazin,
            messagesMesajiniziYazin,
            messagesOgretmeneYaz,
            messagesSecilecekKimseYok,
            messagesVeliyeYaz,
            messagesPlatformBaslik,
            messagesSistemMesaji,
            messagesGonderildi,
            messagesGoruldu,
            messagesGorulduSaat,
            messagesDun,
            moreDaha,
            moreDavetKoduylaCocukEkle,
            moreDavetKoduAciklama,
            moreCocukEklendi,
            contextCocukSec,
            moreDil,
            notificationsBildirimYok,
            notificationsTumunuOkunduSay,
            pollsAnket,
            pollsAnketYayinlandi,
            pollsBirdenCokSecilebilir,
            pollsBirdenCokSecilebilsin,
            pollsHenuzAnketYok,
            pollsKapandi,
            pollsKisiOyVerdi,
            pollsOyVer,
            pollsOyumuDegistir,
            pollsOyunuzKaydedildi,
            pollsSecenek,
            pollsSecenekEkle,
            pollsSon,
            pollsSoru,
            pollsYeniAnket,
            pollsOyVerenler,
            pollsSecenekOySayisi,
            pollsOyVerenleriGor,
            pollsVeliYaDaCocukAra,
            pollsBuSecenegeOyYok,
            pollsEslesenVeliYok,
            pollsAnonimYalnizcaSayilar,
            pollsKapsamDisiVeli,
            pollsOyTarihi,
            pollsAnonimAnket,
            pollsAnonimVeliNotu,
            pollsAnonimAciklama,
            staffDegisiklikKaydi,
            staffGerekceIstegeBagli,
            staffGeriAc,
            staffGeriAcildi,
            staffHemenOturumdanDuserVeBir,
            staffHenuzPersonelYok,
            staffHesabiGeriAcildi,
            staffHesapGeriAcilsinMi,
            staffHicGirmedi,
            staffOrIstenAyrildi,
            staffSifreBelirlemedi,
            staffSistemdenCikar,
            staffSistemdenCikarildi,
            staffSistemdenCikarildi2,
            staffSistemdenCikarildi3,
            staffSistemdenCikarilsinMi,
            staffSonGiris,
            staffYenidenGirisYapabilir,
            staffYoneticiHesabiniYalnizcaYoneticiDegistirebilir,
            staffEpostaProfilden,
            staffEpostaKullaniliyor,
            staffGecerliEposta,
            staffBilgileriDuzenle,
            staffKaydedildi,
            staffAdSoyad,
            staffAdGerekli,
            staffEpostaNotu,
            todayAlerji,
            todayBildir,
            todayBuGunGelmeyecek,
            todayBuGunIcinMenuGirilmemis,
            todayBulutYolu,
            todayGelisSaati,
            todayGelmeyecek,
            todayKreseGeldi,
            todayGununMenusu,
            todayIlaclar,
            todayKaydeden,
            todayNotunuz,
            todayOgretmenHenuzGirmedi,
            todayOgretmenNotu,
            todayOgretmeneBildirildi,
            todayOgretmeneBildirilecekIstersenizKisaBir,
            todayServisVeTeslim,
            todaySonFotograflar,
            todayUyku,
            todayVerildi,
            todayYemekVeUyku,
            todayYoklama,
            feedGorduSayisi,
            feedGorduAciklama,
            feedKimlerGordu,
            feedGorduSekme,
            feedHenuzGormediSekme,
            feedOkurAra,
            feedHenuzKimseGormedi,
            feedHerkesGordu,
            feedAramaylaEslesenVeliYok,
            feedKitledeVeliYok,
            feedGorduSaat,
            feedOkunduKurali,
            calendarIzinListesi,
            calendarIzinListesiniAc,
            calendarIzinVerdiSekme,
            calendarVermediSekme,
            calendarBekliyorSekme,
            calendarCocukYaDaSinifAra,
            calendarHenuzIzinVerenYok,
            calendarIzinVermeyenYok,
            calendarBekleyenYok,
            calendarAramaylaEslesenCocukYok,
            calendarYanitlayan,
            calendarVelininYanitiBekleniyor,
            calendarEtkinlikteCocukYok,
            calendarIzinListesiKurali,
        ) + HomeworkText.all + MeetingTexts.all + GuardianInviteTexts.all
    }
}
