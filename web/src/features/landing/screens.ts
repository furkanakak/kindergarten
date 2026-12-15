/**
 * Ekranlar sayfasındaki görüntüler (web/public/ekranlar). Görüntüler uygulamanın masaüstü (Compose) sürümünden, yerel
 * demo verisiyle çekildi: telefon 390×844, masaüstü 1280×800. Adlar ve kurumlar demo verisidir (Papatya Kreşi).
 * Yenilemek için: composeApp › desktopTest › ScreenshotTour (-Pkres.screenshots.dir=...), sonra webp'ye çevirip
 * aynı adlarla buraya koyun.
 */
export interface Screen {
  /** /ekranlar/<file> */
  file: string;
  width: number;
  height: number;
  title: string;
  text: string;
  /** Görüntünün metin karşılığı (ekran okuyucu). */
  alt: string;
}

export const phoneScreens: { group: string; id: string; lead: string; screens: Screen[] }[] = [
  {
    group: "Veli uygulaması",
    id: "veli",
    lead: "Veli, çocuğunun gününü telefonundan izler: bugün ne oldu, kim alacak, hangi etkinlik var.",
    screens: [
      { file: "veli-bugun.webp", width: 520, height: 1126, title: "Bugün", text: "Çocuğunuzun günü tek ekranda: devam, yemek, günlük rapor, ilaç ve teslim.", alt: "Veli ana ekranı: çocuğun adı, kardeş seçimi ve devam, yemek, günlük rapor, ilaç kartları" },
      { file: "veli-gunluk-rapor.webp", width: 520, height: 1126, title: "Günlük rapor", text: "Yemek, uyku ve günün menüsü; öğretmen doldurunca telefonunuza düşer.", alt: "Günlük rapor ekranı: yemek ve uyku bölümü ile kahvaltı, öğle ve ikindi menüsü" },
      { file: "veli-akis.webp", width: 520, height: 1126, title: "Gönderiler", text: "Birden fazla fotoğraf ve video tek gönderide; sınıfa ya da tüm okula, yalnızca o velilere.", alt: "Gönderi ekranı: öğretmenin paylaştığı çizim fotoğraflı gönderi" },
      { file: "veli-mesajlar.webp", width: 520, height: 1126, title: "Mesajlar", text: "Öğretmenle uygulama içinden yazışma; kişisel numara gerekmez.", alt: "Veli ile öğretmen arasındaki mesajlaşma ekranı" },
      { file: "veli-teslim.webp", width: 520, height: 1126, title: "Teslim", text: "Bugün çocuğu kimin alacağını seçersiniz; teslim alabilecek kişiler listelidir.", alt: "Teslim ekranı: bugün kim alacak seçimi ve teslim alabilecek kişiler listesi" },
      { file: "veli-etkinlikler.webp", width: 520, height: 1126, title: "Etkinlik takvimi", text: "Gezi, seminer ve veli toplantıları aylık takvimde.", alt: "Aralık ayı etkinlik takvimi ve yaklaşan etkinlikler listesi" },
      { file: "veli-aidat.webp", width: 520, height: 1126, title: "Aidat", text: "Ödemeler, gecikmeler ve geçmiş tek listede.", alt: "Aidat ekranı: güncel borç ve aylık aidat geçmişi" },
      { file: "veli-anketler.webp", width: 520, height: 1126, title: "Anketler", text: "Kurumun sorularına tek dokunuşla yanıt verirsiniz.", alt: "Anketler ekranı: tek seçimli ve çok seçimli iki anket" },
    ],
  },
  {
    group: "Öğretmen ve yönetici",
    id: "personel",
    lead: "Kreş personeli aynı uygulamayla sınıfını yönetir: yoklama, yemek, ilaç, teslim, aidat.",
    screens: [
      { file: "ogretmen-bugun.webp", width: 520, height: 1126, title: "Öğretmenin günü", text: "Yoklama, yemek, ilaç ve teslim için günün özeti.", alt: "Öğretmen ana ekranı: sınıf kartı ve yoklama, yemek, ilaç, teslim özetleri" },
      { file: "ogretmen-yoklama.webp", width: 520, height: 1126, title: "Yoklama", text: "Her çocuk için geldi ya da gelmedi; internet yokken de alınır.", alt: "Yoklama ekranı: sınıf listesi ve her çocuk için geldi, gelmedi düğmeleri" },
      { file: "ogretmen-yemek.webp", width: 520, height: 1126, title: "Bugünkü yemek", text: "Bütün sınıfa tek dokunuşla uygulanan hazır seçenekler.", alt: "Bugünkü yemek ekranı: kahvaltı, öğle ve ikindi için hepsi, çoğu, yarısı, az, hiç seçenekleri" },
      { file: "ogretmen-ilac.webp", width: 520, height: 1126, title: "İlaç", text: "Günün ilaçları saatiyle; verince işaretlenir.", alt: "İlaç ekranı: saatli iki ilaç talimatı ve verildi düğmeleri" },
      { file: "ogretmen-teslim.webp", width: 520, height: 1126, title: "Teslim", text: "Okula ulaştı ve teslim edildi kayıtları.", alt: "Teslim ekranı: her çocuk için okula ulaştı ve teslim edildi düğmeleri" },
      { file: "yonetici-aidat.webp", width: 520, height: 1126, title: "Aidat yönetimi", text: "Ay ay ödenen, ödenmeyen ve geciken aidatlar.", alt: "Aidat yönetimi ekranı: aylara göre ödenen, ödenmeyen ve gecikmiş sayıları" },
    ],
  },
];

export const desktopScreens: Screen[] = [
  { file: "masaustu-bugun.webp", width: 1280, height: 800, title: "Yöneticinin günü", text: "Bütün sınıfların yoklama, yemek, ilaç ve teslim özeti; menü solda.", alt: "Masaüstü uygulamasında yönetici ana ekranı: tüm sınıflar için yoklama, yemek, ilaç, teslim ve etkinlik kartları" },
  { file: "masaustu-yoklama.webp", width: 1280, height: 800, title: "Yoklama", text: "Geniş ekranda sınıf listesi; geldi ve gelmedi tek tıkla.", alt: "Masaüstü uygulamasında yoklama ekranı: sınıf listesi ve geldi, gelmedi düğmeleri" },
  { file: "masaustu-akis.webp", width: 1280, height: 800, title: "Gönderiler", text: "Sınıflara göre süzülen gönderiler ve albümler.", alt: "Masaüstü uygulamasında gönderi ekranı: sınıf süzgeçleri ve fotoğraflı paylaşım" },
];
