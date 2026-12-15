/**
 * Tanıtım sitesinin metinleri. Site çok sayfalıdır: Ana sayfa, Özellikler, Ekranlar, Blog, SSS, İletişim (ve Yasal).
 * Bölümler bu listelerden çizilir; metin değişikliği yalnızca burada (blog yazıları `features/blog/posts.ts`) yapılır.
 */
import type { IconName } from "@/components/ui/icon";

/** Üst menü: her öğe ayrı bir sayfa açar (sayfa içi kaydırma bağlantısı yoktur). */
export const navLinks = [
  { href: "/ozellikler", label: "Özellikler" },
  { href: "/ekranlar", label: "Ekranlar" },
  { href: "/blog", label: "Blog" },
  { href: "/sss", label: "SSS" },
  { href: "/iletisim", label: "İletişim" },
] as const;

/** "İndir" düğmesinin hedefi: ana sayfadaki indirme bölümü. */
export const downloadHref = "/#indir";

/** Bir menü öğesi şu anki adres için etkin mi (alt sayfalar dahil: /blog/yazi → Blog). */
export function isActiveLink(href: string, pathname: string | null): boolean {
  if (!pathname) return false;
  return pathname === href || pathname.startsWith(`${href}/`);
}

/**
 * Tek sayfalık eski sitenin bağlantıları (ör. "/#iletisim"). Adresin # kısmı sunucuya gitmediği için tarayıcıda
 * ana sayfa açılınca yeni sayfaya geçirilir. "#indir" ana sayfada kaldığı için listede yoktur.
 */
export const legacyAnchors: Record<string, string> = {
  "#ozellikler": "/ozellikler",
  "#veliler": "/ozellikler#veliler",
  "#kresler": "/ozellikler#kresler",
  "#gizlilik": "/ozellikler#gizlilik",
  "#sss": "/sss",
  "#iletisim": "/iletisim",
};

export interface FeatureItem {
  title: string;
  text: string;
  icon: IconName;
  /** Şeker Bulut vurgu rengi (CSS değişkeni). */
  color: string;
}

/** Ana sayfadaki kısa özet (8 kart). */
export const features: FeatureItem[] = [
  { title: "Yoklama ve devam", text: "Öğretmen tek dokunuşla yoklama alır, internet yokken bile. Veli çocuğunun geldiğini anında görür.", icon: "att", color: "var(--lp-c4)" },
  { title: "Günlük rapor", text: "Yemeğini nasıl yedi, kaç saat uyudu, nasıl bir gün geçirdi. Akşam soracak soru kalmaz.", icon: "meal", color: "var(--lp-c1)" },
  { title: "İlaç ve aşı takibi", text: "Veli ilaç talimatını yazar, öğretmen verince işaretler. Aşı durumu tek ekranda.", icon: "med", color: "var(--lp-c5)" },
  { title: "Teslim ve servis", text: "Çocuğu kim aldı, servise bindi mi, eve teslim edildi mi. Her adım kayıtlı.", icon: "bus", color: "var(--lp-c2)" },
  { title: "Duyuru ve fotoğraf", text: "Etkinlik fotoğrafları sadece o çocuğun velilerine gider. Duyurular okunma bilgisiyle.", icon: "gal", color: "var(--lp-brand)" },
  { title: "Aidat takibi", text: "Kimin ödediği, kimin geciktiği tek listede. Hatırlatma tek tuşla.", icon: "fee", color: "var(--lp-c3)" },
  { title: "Anket", text: "Tek seçim, çoklu seçim ya da yorum. Gezi tarihi gibi kararlar dakikalar içinde.", icon: "poll", color: "var(--lp-c1)" },
  { title: "Takvim ve yemek listesi", text: "Aylık yemek listesi ve etkinlik takvimi velinin cebinde.", icon: "cal", color: "var(--lp-c4)" },
];

export interface ModuleItem extends FeatureItem {
  /** Sayfa içi bağlantı kimliği (/ozellikler#yoklama). */
  id: string;
  /** Velinin gördüğü. */
  parent: string;
  /** Kreş personelinin yaptığı. */
  school: string;
}

/** Özellikler sayfası: modüller, veli ve kreş açısından. */
export const modules: ModuleItem[] = [
  {
    id: "yoklama", title: "Yoklama ve devam", icon: "att", color: "var(--lp-c4)",
    text: "Sınıf listesinde her çocuk için geldi, gelmedi ya da izinli. Bağlantı yokken alınan yoklama, internet gelince kendiliğinden gönderilir.",
    parent: "Çocuğunuzun sınıfa girdiğini anında görür, devamsızlık geçmişine bakarsınız.",
    school: "Öğretmen yoklamayı saniyeler içinde alır; yönetici aylık devam özetini görür.",
  },
  {
    id: "gunluk-rapor", title: "Günlük rapor", icon: "sleep", color: "var(--lp-c1)",
    text: "Yemek, uyku, ruh hali ve öğretmenin kısa notu. Hazır seçeneklerle doldurulur, akşam velinin telefonuna düşer.",
    parent: "Akşam \"bugün ne yedi, uyudu mu?\" sorusunun yanıtı hazırdır.",
    school: "Öğretmen bütün sınıfın raporunu hazır seçeneklerle birkaç dakikada doldurur.",
  },
  {
    id: "yemek", title: "Yemek listesi", icon: "meal", color: "var(--lp-c2)",
    text: "Haftalık ve aylık yemek listesi; kahvaltı, öğle yemeği ve ara öğün ayrı ayrı.",
    parent: "Akşam yemeğini planlarken o gün kreşte ne yendiğini bilirsiniz.",
    school: "Liste bir kez girilir, bütün velilere aynı anda ulaşır.",
  },
  {
    id: "ilac", title: "İlaç ve aşı", icon: "med", color: "var(--lp-c5)",
    text: "Veli ilaç talimatını (doz, saat, süre) yazar; öğretmen verdiğinde saatiyle işaretler. Aşı kartı tek ekranda.",
    parent: "İlacın verildiğini saatiyle görürsünüz; kâğıt not kaybolmaz.",
    school: "Günün ilaç listesi öğretmenin önündedir; kim, ne zaman verdi kayıtlıdır.",
  },
  {
    id: "teslim", title: "Teslim ve servis", icon: "pick", color: "var(--lp-c2)",
    text: "Çocuğu kimlerin alabileceği önceden tanımlanır. Teslim, servise biniş ve eve bırakılış saatiyle kaydedilir.",
    parent: "Çocuğunuzu kimin, saat kaçta aldığını bilirsiniz; servis durumunu izlersiniz.",
    school: "Tanımlı olmayan birine teslim edilmez; teslim zinciri kayıt altındadır.",
  },
  {
    id: "mesajlar", title: "Mesajlar", icon: "msg", color: "var(--lp-c4)",
    text: "Veli ile öğretmen ya da yönetim arasında uygulama içi yazışma. Kişisel telefon numarası paylaşmak gerekmez.",
    parent: "Öğretmene doğru kanaldan, mesai saatinde ulaşırsınız.",
    school: "Öğretmenin kişisel numarası velilerde dolaşmaz; yazışmalar kurumda kalır.",
  },
  {
    id: "duyurular", title: "Duyurular", icon: "ann", color: "var(--lp-brand)",
    text: "Kurumun ya da sınıfın tamamına duyuru; kimin okuduğu görülür.",
    parent: "Önemli duyurular kalabalık mesaj gruplarında kaybolmaz.",
    school: "Okunma bilgisiyle kimin haberdar olmadığını görür, yalnızca onlara hatırlatırsınız.",
  },
  {
    id: "anketler", title: "Anketler", icon: "poll", color: "var(--lp-c1)",
    text: "Tek seçim, çoklu seçim ya da yorum. Sonuçlar anında sayılır.",
    parent: "Gezi tarihi, etkinlik saati gibi konularda fikrinizi tek dokunuşla verirsiniz.",
    school: "Kararlar dakikalar içinde, kâğıt toplamadan verilir.",
  },
  {
    id: "akis", title: "Galeri ve akış", icon: "gal", color: "var(--lp-c3)",
    text: "Etkinlik fotoğrafları ve paylaşımlar. Bir fotoğrafı yalnızca içindeki çocukların velileri görür.",
    parent: "Çocuğunuzun gününden kareler görürsünüz; başka çocukların fotoğrafı size gelmez.",
    school: "Fotoğraf paylaşırken çocukları işaretlemek yeterlidir; gizlilik kendiliğinden uygulanır.",
  },
  {
    id: "etkinlikler", title: "Etkinlik takvimi", icon: "event", color: "var(--lp-c5)",
    text: "Gezi, gösteri, veli toplantısı ve tatil günleri tek takvimde.",
    parent: "Yaklaşan etkinlikleri önceden bilir, planınızı yaparsınız.",
    school: "Takvim herkese aynı anda ulaşır; değişiklik anında görünür.",
  },
  {
    id: "aidat", title: "Aidat takibi", icon: "fee", color: "var(--lp-c3)",
    text: "Aylık aidat, ödeme durumu ve gecikmeler. Muhasebe rolü yalnızca bu bölümü görür.",
    parent: "Ödemelerinizi ve kalan tutarı tek ekranda görürsünüz.",
    school: "Kimin ödediği, kimin geciktiği tek listede; hatırlatma tek tuşla.",
  },
  {
    id: "odev", title: "Ödevler", icon: "doc", color: "var(--lp-c2)",
    text: "Evde yapılacak küçük çalışmalar ve getirilecek malzemeler, teslim tarihiyle.",
    parent: "Hangi gün ne hazırlanacağını unutmazsınız.",
    school: "Ödev bir kez yazılır, sınıfın bütün velilerine gider.",
  },
  {
    id: "gorusme", title: "Görüşme defteri", icon: "form", color: "var(--lp-c1)",
    text: "Veli görüşmeleri ve gelişim notları tarihiyle kayıt altında.",
    parent: "Öğretmenle konuştuklarınızın özeti kaybolmaz.",
    school: "Her çocuk için görüşme geçmişi tek yerde; öğretmen değişse de bilgi kalır.",
  },
  {
    id: "ders-programi", title: "Haftalık ders programı", icon: "cal", color: "var(--lp-c4)",
    text: "Sınıfın haftalık etkinlik ve ders planı: hangi gün sanat, hangi gün müzik ya da spor.",
    parent: "Çocuğunuzla o gün yaptıkları hakkında konuşacak konu bulursunuz.",
    school: "Plan bir kez girilir, haftalar boyunca kullanılır.",
  },
  {
    id: "kvkk", title: "KVKK ve gizlilik", icon: "lock", color: "var(--lp-brand)",
    text: "Aydınlatma metni ve açık rıza uygulamanın içinde. Her rol yalnızca işi için gerekeni görür.",
    parent: "Hangi bilginin neden işlendiğini okur, rızanızı uygulama içinden yönetirsiniz.",
    school: "Müdür, öğretmen, muhasebe ve servis için ayrı yetkiler; platform ekibi çocuk verisini göremez.",
  },
];

export const parentPoints = [
  "Günlük rapor: yemek, uyku, ruh hali",
  "Sadece çocuğunuzun olduğu fotoğraflar",
  "İlaç talimatı ve verildi bilgisi",
  "Servis ve teslim durumu",
];

export const schoolPoints = [
  "Tek dokunuşla yoklama, internet yokken de",
  "Aidat takibi ve hatırlatma",
  "Duyuru, anket, takvim, yemek listesi",
  "Müdür, öğretmen, muhasebe, servis için ayrı yetkiler",
];

export const privacyCards: { title: string; text: string; icon: IconName }[] = [
  { title: "Fotoğraf gizliliği", text: "Bir fotoğrafı yalnızca içindeki çocukların velileri görür.", icon: "cam" },
  { title: "Kurum verisi kurumda", text: "Platform ekibi çocukların bilgilerini göremez.", icon: "lock" },
  { title: "Teslim zinciri", text: "Çocuğu kimin aldığı, saatiyle birlikte kayıtlıdır.", icon: "pick" },
  { title: "KVKK", text: "Aydınlatma metni ve açık rıza uygulamanın içinde.", icon: "health" },
];

/** Ana sayfadaki "Daha fazlası" kartları: her biri bir sayfaya götürür. */
export const homeTeasers: { href: string; title: string; text: string; icon: IconName; color: string; cta: string }[] = [
  { href: "/ozellikler", title: "Bütün özellikler", text: "Yoklamadan ders programına 15 modül, veli ve kreş açısından tek tek.", icon: "star", color: "var(--lp-c2)", cta: "Özellikleri incele" },
  { href: "/ekranlar", title: "Ekranlara göz atın", text: "Telefon ve bilgisayar uygulamasından gerçek ekran görüntüleri.", icon: "phone", color: "var(--lp-c4)", cta: "Ekranları gör" },
  { href: "/blog", title: "Blog", text: "Kreş ile aile iletişimi, KVKK ve günlük rapor üzerine pratik yazılar.", icon: "news", color: "var(--lp-c1)", cta: "Yazıları oku" },
  { href: "/iletisim", title: "Kreşiniz için konuşalım", text: "Sorunuzu ya da talebinizi yazın, size dönelim.", icon: "msg", color: "var(--lp-brand)", cta: "İletişime geç" },
];

export interface FaqItem {
  question: string;
  answer: string;
  /** Yanıt henüz yazılmadı: sitede "doldurulacak" diye işaretli görünür. */
  placeholder?: boolean;
}

export const faqs: FaqItem[] = [
  { question: "Veli ve personel için ayrı uygulama mı var?", answer: "Hayır. Tek uygulama var, girişte rolünüze göre veli ya da personel ekranı açılır." },
  { question: "Çocuğumun fotoğraflarını kimler görebilir?", answer: "Sadece o fotoğraftaki çocukların velileri ve yetkili öğretmenler." },
  { question: "İki çocuğum farklı kreşlerde, tek uygulama yeter mi?", answer: "Evet. Uygulama içinden kurumlar arasında geçiş yapılır." },
  { question: "Öğretmenler bilgisayardan kullanabilir mi?", answer: "Evet. Windows ve Mac uygulaması var, telefondan da kullanılabilir." },
  { question: "İnternet yokken yoklama alınır mı?", answer: "Evet. Bağlantı gelince kendiliğinden gönderilir." },
  { question: "Verilerimiz nerede saklanıyor?", answer: "Buraya barındırma ve KVKK bilgisi yazılacak.", placeholder: true },
];
