# Karar: web artık uygulama değil, tanıtım sitesi

Tarih: 15 Aralık 2026 · Karar veren: Furkan

## Ne değişti
- Web (`web/`, Next.js) **uygulamanın bir platformu olmaktan çıktı.** Veli ve personel uygulamayı Android, iOS ve
  masaüstü (Windows/macOS/Linux) uygulamasından kullanır.
- Web bir **tanıtım (landing) sitesi** oldu: ürün tanıtımı, özellikler, mağaza bağlantıları (Play Store,
  App Store), masaüstü uygulaması indirme, tanıtım videosu ve iletişim formu.

## Tasarım onayı (15 Aralık 2026)
Furkan "Klasik akış" yerleşimini onayladı. Tanıtım sitesi `web/` altında **"/"** adresindedir:

Menü → Giriş (tanıtım, video, dört indirme düğmesi) → Özellikler (8 kart) → Veliler | Kreşler → Gizlilik (4 kart)
→ İndirme ("Tek uygulama, her cihazda"; veli ve personel aynı uygulama) → SSS → İletişime geçin formu → Alt bilgi.
Fiyat ve demo talebi bölümü yoktur.

- Metinler: `web/src/features/landing/content.ts`. Görünüm Şeker Bulut (Baloo 2 / Nunito, pastel pembe, yuvarlak
  kartlar, bulutlar); açık ve koyu tema sistem tercihinden gelir; 360 px'e kadar daralır.
- Bağlanacak değerler tek dosyada: `web/src/lib/site-config.ts` (marka adı, iletişim e-postası, `storeLinks`
  play / appStore / windows / mac, `videoUrl`). Değeri `null` olan indirme düğmesi "Yakında" yazar ve tıklanamaz;
  adres yazılınca gerçek bağlantı olur. Marka adı şimdilik yer tutucu ("Minik Bulut").
- Henüz yazılmamış metinler sitede "Doldurulacak" diye işaretlidir: SSS'deki "Verilerimiz nerede saklanıyor?"
  yanıtı ve `/yasal` sayfasındaki KVKK aydınlatma metni, gizlilik politikası, kullanım koşulları, çerez politikası.
- İletişim formu `/bff` üzerinden `POST /api/platform/contact-requests` uç noktasına gider (oturumsuz; dakikalık
  SENSITIVE sınırı ve adres başına saatlik `RATE_LIMIT_CONTACT_PER_HOUR`, varsayılan 5). Talepler Platform
  Yönetimi'nde **Talepler / İletişim** sayfasında (`/platform/talepler`) listelenir; durum Yeni / Arandı / Tamamlandı.
  Yalnızca platform yöneticisi ve destek rolü görür.

## Kurallar (her oturum için)
1. Web'de yalnızca **tanıtım sitesi** ("/", "/yasal") ve **Platform Yönetimi** (`/platform`) geliştirilir.
   Akış şeması, tema seçimi, kenar çubuğu, animasyonlar gibi uygulama işleri web'e taşınmaz.
2. Eski veli / personel web ekranları (`(app)` grubu, `/giris`, `/davet`, `/sifre`) yerinde durur ama giriş noktası
   değildir: hiçbir yerden bağlantı verilmez, düzeltilmez, geliştirilmez. Yalnızca eski ana sayfası
   (`(app)/page.tsx`) "/" ile çakıştığı için kaldırıldı; ileride bu ekranların tamamı silinebilir.
3. "/" ve "/yasal" oturum gerektirmez; ara katman (`web/src/proxy.ts`) bu adresleri hiç yönlendirmez.
4. Uygulama işleri (akış şeması, 9 animasyon, tema seçimi, kenar çubuğu) yalnızca Compose tarafında yapılır:
   Android, iOS, masaüstü. Sunucu ve `shared` değişiklikleri devam eder.
5. Sunucu sözleşmesi değişince `api/openapi.json` (`./gradlew :server:exportOpenApi`) ve web'in üretilmiş dosyaları
   (`npm run api:generate`: `schema.ts`, `access.generated.ts`, `labels.generated.ts`) güncellenir; Platform
   Yönetimi ve iletişim formu bu tiplere dayanır.

## Bununla ilgisi kalmayan öneriler
- `v2-animasyon-ve-bilgi-mimarisi.md` içindeki "Web" başlıkları ve web'e ait maddeler artık geçerli değildir;
  aynı belgedeki uygulama (Compose) maddeleri geçerlidir.
