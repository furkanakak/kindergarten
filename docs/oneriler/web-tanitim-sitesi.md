# Karar: web artık uygulama değil, tanıtım sitesi olacak

Tarih: 15 Aralık 2026 · Karar veren: Furkan

## Ne değişti
- Web (`web/`, Next.js) **uygulamanın bir platformu olmaktan çıkıyor.** Veli ve personel uygulamayı Android, iOS ve
  masaüstü (Windows/macOS/Linux) uygulamasından kullanır.
- Web bir **tanıtım (landing) sitesine** dönüşecek: ürün tanıtımı, özellikler, mağaza bağlantıları (Play Store,
  App Store), masaüstü uygulaması indirme, belki bir tanıtım videosu. Mağaza ve indirme bağlantıları sonra bağlanacak.

## Şimdilik kurallar (her oturum için)
1. **Web'de hiçbir geliştirme yapılmaz.** Akış şeması, tema seçimi, kenar çubuğu düzeltmesi, animasyonlar ve benzeri
   uygulama işleri web'e taşınmaz; web için dal açılmaz, web değişikliği birleştirilmez ya da gönderilmez.
2. `main`'deki web kodu **olduğu gibi kalır**; silinmez, düzeltilmez.
3. Furkan ayrı hazırlanan **web sitesi tasarım taslağını onaylayınca**, tanıtım sitesi kendi dalında yeni baştan
   yapılır. O zamana kadar web işi beklemededir.
4. Uygulama işleri (akış şeması, 9 animasyon, tema seçimi, kenar çubuğu) yalnızca Compose tarafında yapılır:
   Android, iOS, masaüstü. Sunucu ve `shared` değişiklikleri devam eder.
5. Sunucu sözleşmesi değişince `web/` altındaki üretilmiş dosyalar (`schema.ts`, `access.generated.ts`)
   güncellenmez; web kodu dokunulmadan kalır.

## Bununla ilgisi kalmayan öneriler
- `v2-animasyon-ve-bilgi-mimarisi.md` içindeki "Web" başlıkları ve web'e ait maddeler artık geçerli değildir;
  aynı belgedeki uygulama (Compose) maddeleri geçerlidir.
