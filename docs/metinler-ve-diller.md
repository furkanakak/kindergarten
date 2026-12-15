# Metinler, diller ve marka

Uygulamadaki metinler ve kurumların markası sunucudan yönetilir. İkisi için de mağazaya yeni sürüm göndermek gerekmez.

## Metinler

Yöntem, Apsiyon Android uygulamasındaki kaynak yönetimini örnek alır ve bizim koda göre yazılmıştır:

| | Apsiyon (örnek alınan) | Bu proje |
|---|---|---|
| Anahtar | Tipli anahtar nesnesi, `Key()` ile metne çevrilir | `TextKey`, `AppText.commonKaydet()` |
| Sunucu | Dil başına "şu tarihten sonra değişenler" | Dil başına sürüm numarası: `GET /api/texts/{locale}?since=N` |
| Cihaz | Dil başına yerel tablo ve son güncelleme tarihi | `CacheStore` içinde dil başına paket ve sürüm |
| Çevrimdışı | Önbellek; yoksa anahtarın kendisi | Önbellek → gömülü çeviri → gömülü Türkçe (ekran asla anahtar göstermez) |
| Dil seçimi | Kayıtlı seçim → cihaz dili → varsayılan | Aynı sıra; sağdan sola diller destekli |

### Nasıl çalışır

1. Uygulama açılırken cihazdaki paket hemen uygulanır, ekran ağı beklemez.
2. Ardından sunucuya `since=<cihazdaki sürüm>` ile sorulur. Yalnızca değişen metinler ve gömülü metne geri dönen anahtarlar (`removed`) gelir.
3. Paket değiştiyse ekranlar yeni metinlerle yeniden kurulur.

### Kod

- `shared/src/commonMain/kotlin/app/kres/shared/i18n/`
  - `AppText.kt`: bütün anahtarlar ve Türkçe kaynak metinler.
  - `EmbeddedTexts.kt`: uygulamaya gömülü çeviriler (şimdilik İngilizce).
  - `Texts.kt`: geçerli paket ve `{0}` yer tutucularının doldurulması.
- `composeApp/.../data/repository/TextRepository.kt`: indirme, önbellek ve dil seçimi.
- `server/.../core/TextPacks.kt`: sürümleme ve denetimler. Değişiklikler `text_overrides` tablosunda tutulur.

### Yeni metin eklemek

1. `AppText` içine bir satır ekleyin: `val staffYeniMetin = TextKey("staff.yeni_metin", "Türkçesi")`.
2. Ekranda `AppText.staffYeniMetin()` kullanın.
3. Çevirisini `EmbeddedTexts` içine yazın. Yazmazsanız Platform Yönetimi'nden de verilebilir; o zamana kadar Türkçe görünür.

Anahtar kimliği bir kez yayınlandıktan sonra değiştirilmez. Sunucudaki değişiklikler o kimliğe bağlıdır.

### Platform Yönetimi → Diller ve metinler

- Dil ekleme (ör. `de`, `ar`, `pt-BR`), kapatma ve sağdan sola işaretleme yapılabilir.
- Arama ve "yalnızca çevrilmemişler" süzgeci vardır. Değişiklikler toplu yayınlanır; her yayın dilin sürümünü bir artırır.
- Sunucu şunları denetler: bilinmeyen anahtarları reddeder, `{0}` gibi yer tutucuların korunmasını ister, boş metne izin vermez. Türkçe kapatılamaz.
- Platform yöneticisi ve destek metin düzenleyebilir. Dil eklemeyi ve kapatmayı yalnızca platform yöneticisi yapar.

### Henüz çevrilmeyenler

- **Sunucudan gelen metinler** Türkçedir: hata mesajları ile rol ve izin adları. İleride `Accept-Language` başlığıyla çevrilebilir.
- **Web (Kurum Paneli ve Platform Yönetimi)** metinleri henüz bu sisteme bağlı değil. Aynı uç noktalar web için de kullanılabilir.

## Marka

- Her kurumun adı, kısa adı (giriş adresi) ve logosu Platform Yönetimi'nde, kurum ayrıntısındaki "Marka" kartından yönetilir; müdür logoyu Kurum ayarlarından da değiştirebilir.
- Renk kuruma göre değişmez: uygulama ve web her kurumda aynı sabit Şeker Bulut paletini (yeşil ana renk, açık ve koyu tema) kullanır. Kurum başına palet ve logodan renk çıkarma yoktur.
- Uygulama son kurumun markasını cihazda saklar, böylece açılışta ve çevrimdışıyken de marka görünür.
- Web'de kurum, `/giris?kurum=<kısa ad>` adresiyle markalı giriş ekranı açar.
