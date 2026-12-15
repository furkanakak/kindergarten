/**
 * Tanıtım sitesinin (web "/") bağlanacak değerleri tek yerde. Mağaza bağlantıları, masaüstü indirmeleri ve tanıtım
 * videosu henüz yok: `null` olan bağlantı sitede "Yakında" diye, tıklanamaz gösterilir; adres yazılınca düğme kendiliğinden
 * gerçek bağlantıya döner. Marka adı da buradan okunur; adı değiştirmek için yalnızca bu dosya değişir.
 */
export type StoreKey = "play" | "appStore" | "windows" | "mac";

export interface SiteConfig {
  /** Sitenin ve uygulamanın tanıtımdaki adı (şimdilik yer tutucu ad). */
  brandName: string;
  /** Sitenin yayın adresi (sondaki eğik çizgi olmadan): site haritası, kanonik adresler ve paylaşım kartları. */
  siteUrl: string;
  /** Kısa tanım: alt bilgi ve arama motoru açıklaması. */
  tagline: string;
  /** Kreşlerin yazacağı e-posta adresi. */
  contactEmail: string;
  /** İndirme bağlantıları; `null` = henüz yok ("Yakında"). */
  storeLinks: Record<StoreKey, string | null>;
  /** Tanıtım videosunun gömülebilir adresi; `null` = yer tutucu gösterilir. */
  videoUrl: string | null;
}

export const siteConfig: SiteConfig = {
  brandName: "Minik Bulut",
  siteUrl: "https://minikbulut.com",
  tagline: "Kreş ve anaokulları için veli iletişimi ve çocuk takibi.",
  contactEmail: "iletisim@minikbulut.com",
  storeLinks: {
    play: null,
    appStore: null,
    windows: null,
    mac: null,
  },
  videoUrl: null,
};

/** İndirme düğmelerinin sırası ve yazıları (Giriş, İndirme bölümü ve alt bilgi aynı listeyi kullanır). */
export const stores: { key: StoreKey; caption: string; name: string }[] = [
  { key: "play", caption: "Android için", name: "Google Play" },
  { key: "appStore", caption: "iPhone ve iPad için", name: "App Store" },
  { key: "windows", caption: "Bilgisayar için", name: "Windows" },
  { key: "mac", caption: "Bilgisayar için", name: "Mac" },
];
