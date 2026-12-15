/**
 * Blog yazıları: depoda duran düz içerik (veritabanı ya da CMS yok). Yeni yazı için listeye bir öğe eklemek yeterlidir;
 * /blog listesi, /blog/[slug] sayfası ve site haritası bu listeden üretilir.
 *
 * ÖRNEK İÇERİK: aşağıdaki dört yazı sitenin yapısını göstermek için yazılmış örnek metinlerdir. Yayından önce
 * gözden geçirilmeli; KVKK yazısı hukuki görüş değildir, hukuk danışmanına okutulmalıdır.
 */

export type PostBlock =
  | { type: "p"; text: string }
  | { type: "h2"; text: string }
  | { type: "ul"; items: string[] }
  | { type: "tip"; text: string };

export interface BlogPost {
  /** Adresteki ad: /blog/<slug>. Küçük harf, Türkçe karaktersiz, tireli. */
  slug: string;
  title: string;
  /** Liste kartı ve arama motoru açıklaması (en çok ~160 karakter). */
  description: string;
  /** Yayın tarihi, YYYY-AA-GG. */
  date: string;
  /** Okuma süresi, dakika. */
  readingMinutes: number;
  category: "Aile iletişimi" | "KVKK" | "Öğretmenler için" | "Yönetim";
  body: PostBlock[];
}

export const posts: BlogPost[] = [
  {
    slug: "kres-aile-iletisiminde-5-altin-kural",
    title: "Kreş ile aile iletişiminde 5 altın kural",
    description: "Veliyle güven, düzenli ve öngörülebilir iletişimle kurulur. Kreşlerin her gün uygulayabileceği beş basit kural.",
    date: "2026-12-01",
    readingMinutes: 5,
    category: "Aile iletişimi",
    body: [
      { type: "p", text: "Çocuğunu sabah kreşe bırakan bir veli gün boyunca aynı soruyu sorar: \"Acaba şu an ne yapıyor?\" Bu soruya düzenli ve sakin bir yanıt veren kreşler, velinin güvenini çok daha hızlı kazanır. İyi iletişim çok mesaj göndermek değil, doğru bilgiyi doğru zamanda vermektir." },
      { type: "h2", text: "1. Tek kanal belirleyin" },
      { type: "p", text: "Duyurular bir mesaj grubunda, ilaç notları kâğıtta, aidat hatırlatmaları telefonla giderse veli neyin nerede olduğunu kaçırır. Bütün resmi iletişimi tek bir kanalda toplayın ve bunu kayıt sırasında veliye açıkça söyleyin." },
      { type: "h2", text: "2. Her gün aynı saatte, aynı biçimde bilgi verin" },
      { type: "p", text: "Günlük rapor her gün benzer bir saatte ve aynı başlıklarla gelirse veli ne bekleyeceğini bilir. Yemek, uyku ve ruh hali gibi sabit başlıklar, öğretmenin işini de kolaylaştırır." },
      { type: "h2", text: "3. Öğretmenin kişisel numarasını koruyun" },
      { type: "p", text: "Öğretmenin kişisel telefonu velilerde dolaştığında gece mesajları, hafta sonu aramaları ve kayıt dışı yazışmalar başlar. Kurum içi bir mesajlaşma kanalı hem öğretmeni korur hem de yazışmaların kurumda kalmasını sağlar." },
      { type: "h2", text: "4. Kötü haberi de zamanında verin" },
      { type: "p", text: "Küçük bir düşme, iştahsız bir gün ya da arkadaşıyla yaşanan bir anlaşmazlık akşam teslimde değil, olduğu anda ya da kısa süre sonra bildirilmelidir. Veli olayı başka bir veliden duyarsa güven zedelenir." },
      { type: "h2", text: "5. Velinin sesini duyun" },
      { type: "p", text: "Gezi tarihi, etkinlik saati ya da menü gibi konularda kısa anketler veliyi sürecin parçası yapar. Sonuçları paylaşmak, \"fikrimiz soruldu\" duygusunu güçlendirir." },
      { type: "tip", text: "Kayıt döneminde velilere iletişim kurallarınızı anlatan tek sayfalık bir not verin: hangi konuda nereye yazılır, ne zaman yanıt beklenir." },
    ],
  },
  {
    slug: "kreslerde-kvkk-velilerin-bilmesi-gerekenler",
    title: "Kreşlerde KVKK: kurumların ve velilerin bilmesi gerekenler",
    description: "Çocuk fotoğrafı, sağlık bilgisi ve teslim kayıtları kişisel veridir. Kreşlerin KVKK açısından dikkat etmesi gereken temel noktalar.",
    date: "2026-11-24",
    readingMinutes: 6,
    category: "KVKK",
    body: [
      { type: "p", text: "Kreşler her gün çok sayıda kişisel veriyle çalışır: çocuğun adı ve fotoğrafı, alerji ve ilaç bilgisi, veli iletişim bilgileri, çocuğu kimin teslim aldığı. 6698 sayılı Kişisel Verilerin Korunması Kanunu (KVKK) bu verilerin nasıl işleneceğine dair kurallar koyar. Bu yazı genel bir çerçeve sunar; kurumunuza özel değerlendirme için bir hukuk danışmanına başvurun." },
      { type: "h2", text: "Aydınlatma yükümlülüğü" },
      { type: "p", text: "Veliye hangi verinin, hangi amaçla, ne kadar süre işlendiği ve kimlerle paylaşıldığı açıkça anlatılmalıdır. Aydınlatma metni anlaşılır bir dille yazılmalı ve veli tarafından kolayca bulunabilmelidir." },
      { type: "h2", text: "Sağlık verisi özel nitelikli veridir" },
      { type: "p", text: "Alerji, kronik hastalık, ilaç ve aşı bilgileri özel nitelikli kişisel veri sayılır ve daha sıkı korunmalıdır. Bu bilgilere yalnızca işi gereği ihtiyacı olan personel erişmelidir." },
      { type: "h2", text: "Fotoğraf paylaşımı" },
      { type: "p", text: "Toplu etkinlik fotoğraflarını bütün velilerin bulunduğu bir gruba göndermek, her çocuğun görüntüsünü diğer ailelerle paylaşmak anlamına gelir. Daha güvenli yol, bir fotoğrafı yalnızca içindeki çocukların velilerine göstermektir." },
      { type: "h2", text: "Erişim yetkileri" },
      { type: "ul", items: [
        "Öğretmen yalnızca kendi sınıfının bilgilerini görmeli.",
        "Muhasebe aidat bilgisini görmeli, sağlık bilgisini görmemeli.",
        "Servis personeli yalnızca güzergâhındaki çocukların teslim bilgisine erişmeli.",
        "Kurumdan ayrılan personelin erişimi aynı gün kapatılmalı.",
      ] },
      { type: "h2", text: "Saklama süresi" },
      { type: "p", text: "Çocuk kreşten ayrıldıktan sonra verilerin ne kadar süre saklanacağı belirlenmeli, süre dolunca veriler silinmeli ya da anonim hale getirilmelidir." },
      { type: "tip", text: "Yılda bir kez \"kim neyi görebiliyor?\" listesini gözden geçirin. Rol değiştiren ya da ayrılan personel en sık atlanan risktir." },
    ],
  },
  {
    slug: "gunluk-rapor-yazarken-ogretmenler-icin-ipuclari",
    title: "Günlük rapor yazarken öğretmenler için 7 ipucu",
    description: "Kısa, somut ve olumlu bir günlük rapor veliyi rahatlatır. Öğretmenlerin raporu hızlı ve anlamlı yazması için pratik öneriler.",
    date: "2026-11-17",
    readingMinutes: 4,
    category: "Öğretmenler için",
    body: [
      { type: "p", text: "Günlük rapor, velinin gün boyunca merak ettiği her şeyin kısa bir özetidir. İyi bir rapor uzun olmak zorunda değildir; önemli olan somut ve tutarlı olmasıdır." },
      { type: "h2", text: "Hızlı ve anlamlı bir rapor için" },
      { type: "ul", items: [
        "Sabit başlıkları hazır seçeneklerle doldurun: yemek (hepsini, yarısını, az), uyku süresi, ruh hali.",
        "Not alanına günün tek bir somut anını yazın: \"Bugün kuleyi tek başına bitirdi ve çok sevindi.\"",
        "Genel ifadelerden kaçının: \"iyiydi\" yerine ne yaptığını yazın.",
        "Olumsuz bir durumu yargılamadan, olduğu gibi aktarın ve ne yaptığınızı ekleyin.",
        "Raporu gün içinde, olaylar tazeyken doldurun; akşam toplu yazmak ayrıntıları unutturur.",
        "Aynı cümleyi her çocuk için kopyalamayın; veliler bunu fark eder.",
        "Sağlıkla ilgili bir gözlem varsa (ateş, kızarıklık) rapora ek olarak veliye ayrıca haber verin.",
      ] },
      { type: "h2", text: "Velinin gözünden" },
      { type: "p", text: "Veli raporu çoğu zaman işten çıkarken ya da yolda okur. Kısa ve net bir rapor, akşam çocuğuyla konuşmak için bir başlangıç noktası verir: \"Bugün kule yapmışsın, anlatır mısın?\"" },
      { type: "tip", text: "Haftada bir, rapora çocuğun gelişimiyle ilgili küçük bir gözlem ekleyin. Veliler bu notları en çok saklananlar arasında sayar." },
    ],
  },
  {
    slug: "kreste-teslim-guvenligi",
    title: "Kreşte teslim güvenliği: çocuğu kim alabilir?",
    description: "Çocuğun yalnızca yetkili kişilere teslim edilmesi için kreşlerin kurabileceği basit ve kayıtlı bir teslim düzeni.",
    date: "2026-11-10",
    readingMinutes: 4,
    category: "Yönetim",
    body: [
      { type: "p", text: "Akşam teslim saatleri kreşin en yoğun anlarıdır. Kapıda bekleyen veliler, servis saatleri ve çocukların heyecanı arasında \"bu kişi çocuğu almaya yetkili mi?\" sorusunun her seferinde doğru yanıtlanması gerekir." },
      { type: "h2", text: "Yetkili kişi listesi" },
      { type: "p", text: "Kayıt sırasında veliden çocuğu alabilecek kişilerin listesini isteyin ve bu listeyi veli güncelleyebilsin. Listede olmayan biri geldiğinde çocuk teslim edilmez, veliyle iletişime geçilir." },
      { type: "h2", text: "Her teslim kayıtlı olsun" },
      { type: "ul", items: [
        "Kim teslim aldı, saat kaçta?",
        "Servise bindi mi, eve bırakıldı mı?",
        "Teslimi hangi personel yaptı?",
      ] },
      { type: "p", text: "Bu kayıtlar hem veliyi rahatlatır hem de bir anlaşmazlık durumunda kurumu korur." },
      { type: "h2", text: "Beklenmedik durumlar" },
      { type: "p", text: "Velinin son dakikada başka birini göndermesi gerektiğinde bunu telefonla değil, kayıtlı bir kanaldan bildirmesini isteyin. Sözlü talimatlar yoğun saatte kolayca karışır." },
      { type: "tip", text: "Yeni başlayan personele ilk hafta teslim kurallarını yazılı olarak verin ve ilk teslimlerde deneyimli bir öğretmenle birlikte çalıştırın." },
    ],
  },
];

/** Yeniden eskiye sıralı yazılar. */
export function sortedPosts(): BlogPost[] {
  return [...posts].sort((a, b) => b.date.localeCompare(a.date));
}

export function findPost(slug: string): BlogPost | undefined {
  return posts.find((p) => p.slug === slug);
}

/** "2026-12-01" → "1 Aralık 2026". */
export function formatPostDate(date: string): string {
  return new Intl.DateTimeFormat("tr-TR", { day: "numeric", month: "long", year: "numeric", timeZone: "UTC" }).format(new Date(`${date}T00:00:00Z`));
}
