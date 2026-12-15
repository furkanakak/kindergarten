# Karar: web artık uygulama değil, tanıtım sitesi

Tarih: 15 Aralık 2026 · Karar veren: Furkan

## Ne değişti
- Web (`web/`, Next.js) **uygulamanın bir platformu olmaktan çıktı.** Veli ve personel uygulamayı Android, iOS ve
  masaüstü (Windows/macOS/Linux) uygulamasından kullanır.
- Web bir **tanıtım (landing) sitesi** oldu: ürün tanıtımı, özellikler, mağaza bağlantıları (Play Store,
  App Store), masaüstü uygulaması indirme, tanıtım videosu ve iletişim formu.

## Tasarım onayı (15 Aralık 2026)
Furkan "Klasik akış" yerleşimini onayladı. Tanıtım sitesi `web/` altında **"/"** adresindedir:

(İlk sürüm, tek sayfa; aşağıdaki "Çok sayfalı site" bölümü bunun yerini aldı.)
Menü → Giriş (tanıtım, video, dört indirme düğmesi) → Özellikler (8 kart) → Veliler | Kreşler → Gizlilik (4 kart)
→ İndirme ("Tek uygulama, her cihazda"; veli ve personel aynı uygulama) → SSS → İletişime geçin formu → Alt bilgi.
Fiyat ve demo talebi bölümü yoktur.

- Metinler: `web/src/features/landing/content.ts`. Görünüm Şeker Bulut (Baloo 2 / Nunito, uygulamanın renkleri,
  yuvarlak kartlar, bulutlar); 360 px'e kadar daralır.
- Bağlanacak değerler tek dosyada: `web/src/lib/site-config.ts` (marka adı, iletişim e-postası, `storeLinks`
  play / appStore / windows / mac, `videoUrl`). Değeri `null` olan indirme düğmesi "Yakında" yazar ve tıklanamaz;
  adres yazılınca gerçek bağlantı olur. Marka adı şimdilik yer tutucu ("Minik Bulut").
- Henüz yazılmamış metinler sitede "Doldurulacak" diye işaretlidir: SSS'deki "Verilerimiz nerede saklanıyor?"
  yanıtı ve `/yasal` sayfasındaki KVKK aydınlatma metni, gizlilik politikası, kullanım koşulları, çerez politikası.
- İletişim formu `/bff` üzerinden `POST /api/platform/contact-requests` uç noktasına gider (oturumsuz; dakikalık
  SENSITIVE sınırı ve adres başına saatlik `RATE_LIMIT_CONTACT_PER_HOUR`, varsayılan 5). Talepler Platform
  Yönetimi'nde **Talepler / İletişim** sayfasında (`/platform/talepler`) listelenir; durum Yeni / Arandı / Tamamlandı.
  Yalnızca platform yöneticisi ve destek rolü görür.

## Çok sayfalı site (15 Aralık 2026, ikinci karar)
Furkan: tek sayfa değil; üst menüdeki her öğe ayrı bir sayfa açar (menüde sayfa içi `#` bağlantısı yok).

| Adres | İçerik |
| --- | --- |
| `/` | Kısa tanıtım, özet kartlar, Veliler / Kreşler, diğer sayfalara giden kartlar, son blog yazıları, indirme (`#indir`) |
| `/ozellikler` | 15 modül; her biri "Veli için" ve "Kreş için" (yoklama, günlük rapor, yemek, ilaç-aşı, teslim, mesajlar, duyurular, anketler, akış, takvim, aidat, ödev, görüşme defteri, ders programı, KVKK) + Veliler / Kreşler + Gizlilik |
| `/ekranlar` | Telefon ve masaüstü çerçevesinde gerçek ekran görüntüleri (`web/public/ekranlar/*.webp`, liste `features/landing/screens.ts`) |
| `/blog`, `/blog/[slug]` | Depodaki yazılar (`features/blog/posts.ts`; dört yazı ÖRNEK içeriktir, yayından önce gözden geçirilecek), Article yapılandırılmış verisi |
| `/sss`, `/iletisim`, `/yasal` | SSS; iletişim formu (davranışı aynı); yasal metinler |

- Menü: Özellikler, Ekranlar, Blog, SSS, İletişim + "İndir" (`/#indir`); bulunulan sayfa `aria-current`; dar ekranda
  "Menü" düğmesiyle açılan panel. Eski bağlantılar (`/#iletisim`, `/#sss`, `/#ozellikler`, `/#veliler`, `/#kresler`)
  tarayıcıda yeni sayfalara geçirilir. Her sayfanın başlık, açıklama, kanonik adres ve paylaşım kartı bilgisi
  `lib/seo.ts`'ten; `sitemap.xml` ve `robots.txt` üretilir (`siteConfig.siteUrl`).
- Ekran görüntüleri `ScreenshotTour` ile (demo sunucusu, iPhone 390×844 ve Mac 1280×800) çekilip webp'ye çevrildi;
  gerçekçi görünen telefon numaraları bulanıklaştırıldı.
- **Renkler uygulamayla birebir aynı** (ayrı web paleti yok): asıl kaynak composeApp `ui/theme/SekerBulut.kt`
  (+ `shared` `BrandPalettes.default`, Orman yeşili `#2F7D6D`). Web tarafındaki karşılığı `web/src/lib/seker-bulut-tokens.ts`;
  CSS değişkenleri `npm run tokens:generate` ile `features/landing/landing-tokens.css`'e üretilir. Vitest, Kotlin
  dosyalarını okuyup değerlerin ve üretilen CSS'in güncel olduğunu, yazı renklerinin WCAG AA sağladığını denetler.
- **Tema**: Sistem / Açık / Koyu (üst menüde ve mobil menüde). İlk ziyarette sistem tercihi izlenir, seçim
  `localStorage`'da (`lp-theme`) kalır; `<head>`'deki küçük betik sayfa boyanmadan `<html data-lp-theme>` yazar
  (parlama yok). Bu özniteliği yalnızca landing.css okur; Platform Yönetimi etkilenmez.

## Kurallar (her oturum için)
1. Web'de yalnızca **tanıtım sitesi** ("/", "/ozellikler", "/ekranlar", "/blog", "/sss", "/iletisim", "/yasal") ve **Platform Yönetimi** (`/platform`) geliştirilir.
   Akış şeması, tema seçimi, kenar çubuğu, animasyonlar gibi uygulama işleri web'e taşınmaz.
2. Eski veli / personel web ekranları (`(app)` grubu, `/giris`, `/davet`, `/sifre`) yerinde durur ama giriş noktası
   değildir: hiçbir yerden bağlantı verilmez, düzeltilmez, geliştirilmez. Yalnızca eski ana sayfası
   (`(app)/page.tsx`) "/" ile çakıştığı için kaldırıldı; ileride bu ekranların tamamı silinebilir.
3. Tanıtım sitesi oturum gerektirmez; ara katman (`web/src/proxy.ts`, `LANDING_PATHS`) bu adresleri hiç yönlendirmez.
   Yeni tanıtım sayfası eklenince `LANDING_PATHS`'e ve `lib/seo.ts` › `publicPages`'e de yazılır (testler denetler).
4. Uygulama işleri (akış şeması, 9 animasyon, tema seçimi, kenar çubuğu) yalnızca Compose tarafında yapılır:
   Android, iOS, masaüstü. Sunucu ve `shared` değişiklikleri devam eder.
5. Sunucu sözleşmesi değişince `api/openapi.json` (`./gradlew :server:exportOpenApi`) ve web'in üretilmiş dosyaları
   (`npm run api:generate`: `schema.ts`, `access.generated.ts`, `labels.generated.ts`) güncellenir; Platform
   Yönetimi ve iletişim formu bu tiplere dayanır.

## Bununla ilgisi kalmayan öneriler
- `v2-animasyon-ve-bilgi-mimarisi.md` içindeki "Web" başlıkları ve web'e ait maddeler artık geçerli değildir;
  aynı belgedeki uygulama (Compose) maddeleri geçerlidir.
