# Arayüz tasarım dökümü

Bu belge mevcut arayüzün durumunu çıkarır; kod ya da ekranlar değiştirilmedi. Amaç, yeni tasarım şablonları ve ortak bileşen
kütüphanesi için başlangıç noktası olmaktır. Kapsamda öncelik **mobil/masaüstü uygulamadadır** (Compose Multiplatform:
iOS, Android, macOS, Windows). Web (Kurum Paneli ve Platform Yönetimi) en sonda kısaca ele alınır.

Ekranların bugünkü görüntüleri: "Kreş ekranları" artifact'i (rol ve cihaza göre).

## Kısa sonuç

- **Arayüzün tamamı hazır Material 3 bileşenleriyle kurulmuş.** Bize özel bileşen sayısı 10. Hepsi de Material
  parçalarının üstüne ince bir kat: `Page`, `SectionCard`, `StatusPill`, `ChoiceRow`, `DateSwitcher`, `Avatar`,
  `LabeledValue`, `EmptyState`, `ErrorState`, `ConfirmDialog` (`composeApp/.../ui/common/Components.kt`).
  "Basma kalıp" görüntünün ana nedeni bu: aşağıdakilerin hepsi Material'ın varsayılanında duruyor.
  - Yazı tipi: özel font yok, sistem yazı tipi kullanılıyor; yazı ölçüleri Material'ın varsayılanı.
  - Biçim ve gölge: köşe yuvarlakları 8/14/20 dp olarak ayarlı, ama gölge yok sayılacak kadar az (0,5 dp).
  - İkonlar: Material'ın 20 genel ikonu. Konuya da uymuyorlar: Sınıf için "surat", Aidat için "alışveriş sepeti",
    Akış için "yıldız".
- **Hareket yok.**
  - Sayfa geçişlerinde özel animasyon tanımlanmamış. Navigation kütüphanesinin varsayılan solma geçişi kullanılıyor;
    sağdan sola, alttan üste gibi bir ayrım yok.
  - Sekmeler kaydırmayla değişmiyor (HorizontalPager yok).
  - Başlık kaydırınca küçülmüyor (large title yok).
- **Alttan açılan panel hiç yok.** Bütün formlar (duyuru, etkinlik, ilaç, aşı, yemek raporu, ödeme, teslim)
  ekranın ortasında açılan Material uyarı penceresi (`AlertDialog`) içinde. Uzun formlar için en zayıf nokta bu.
- **Yükleniyor, boş ve hata durumları çıplak:**
  - yükleniyor: yalnızca dönen daire (Lottie yok, iskelet yükleme yok);
  - boş durum: gri bir cümle;
  - hata: metin ve bir buton.
- **Karanlık mod yok.** Tema yalnızca açık renk şemasından kuruluyor.
- **Kurum rengi az yerde görünüyor.** Ana renk butonlarda, seçili alt menü öğesinde, menü ikonlarında ve giriş
  başlığında. Başlık çubuğu, kartlar ve arka plan nötr kalıyor.
- **Ekran sayısı gerçekten az.** Veli tarafında 12, personel tarafında 7 ile 13 arası ekran var. Detay ekranı neredeyse
  hiç yok: duyuru, etkinlik, çocuk profili, mesaj kişisi, aidat ayrıntısı listede ya da pencerede kalıyor. Uyku, bülten,
  döküman, galeri albümü, profil ve ayarlar ekranları yok (bkz. Ekran envanteri).

## Parça parça döküm

Kısaltmalar: **M3** = hazır Material 3 bileşeni, **Özel** = bizim yazdığımız bileşen.

### 1. Üst başlık (top app bar), large title

| | |
| --- | --- |
| Şu an | M3 `TopAppBar`, `Page` bileşeninin içinde. Bütün ekranlar bunu kullanıyor. Başlık `titleLarge` ve yarı kalın; arka plan sayfa arka planıyla aynı renk; geri oku Material ikonu. |
| Large title | **Yok.** `LargeTopAppBar`, `MediumTopAppBar` ya da `scrollBehavior` kullanılmıyor; başlık kaydırınca küçülmüyor, gölge ya da renk değişimi de olmuyor. |
| Kullanıldığı yer | Her ekran (`ui/common/Components.kt › Page`). "Bugün" ekranında başlık kurumun adı. |
| Düzeltilmeli | <ul><li>Ana sekmelerde büyük başlık, kaydırınca küçülen başlık (iOS'taki large title davranışı).</li><li>Kaydırılınca başlığın altında ince çizgi ya da yarı saydam (blur) zemin.</li><li>Veli "Bugün" ekranında başlık yerine çocuk fotoğrafı, adı ve sınıfıyla bir "selamlama başlığı".</li><li>Sağdaki eylemler için tutarlı ikon düğmeleri; bugün eylem neredeyse hiç yok.</li></ul> |

### 2. Alt menü (navigation bar)

| | |
| --- | --- |
| Şu an | M3 `NavigationBar` ve `NavigationBarItem`. Genişlik 840 dp'nin üstündeyse soldaki M3 `NavigationRail` (`ui/main/MainShell.kt`). |
| Sekmeler | Veli: Bugün · Akış · Takvim · Daha. Öğretmen, müdür ve servis: Sınıf · Akış · Takvim · Daha. Muhasebe: Aidat · Akış · Takvim · Daha. |
| İkonlar | Home, Face, ShoppingCart, Star, DateRange, Menu (Material dolu ikonlar). Seçili ve seçili olmayan ikon aynı; yalnızca arkasındaki hap biçimli vurgu değişiyor. |
| Düzeltilmeli | <ul><li>Konuya özel ikon seti, seçili hâli dolu ve seçilmemiş hâli çizgi olmak üzere çift ikon.</li><li>Seçili sekmede kurum rengi.</li><li>Okunmamış sayısı için rozet; bugün rozet yalnızca "Daha" menüsünde.</li><li>Mesajlar ve bildirimler "Daha" menüsünün içinde kalmış. Veli için Mesajlar ayrı bir sekme olmalı (5 sekme).</li><li>Geniş ekranda rail yerine başlıklı bir yan menü.</li></ul> |

### 3. Sekmeler ve HorizontalPager

| | |
| --- | --- |
| Şu an | M3 `SecondaryTabRow` ve `Tab` (yalnızca yazı; ikon yok). |
| Kullanıldığı yer | <ul><li>Sınıf: Yoklama · Yemek · İlaç · Teslim.</li><li>Akış: Duyurular · Fotoğraf ve video.</li><li>Takvim: Etkinlikler · Yemek listesi.</li></ul> |
| HorizontalPager | **Yok.** Sekme yalnızca dokunmayla değişiyor; parmakla sağa sola kaydırılamıyor, geçişte animasyon yok. |
| Ek seçiciler | <ul><li>Sınıf ve çocuk seçimi: Material `FilterChip` sırası (`ChoiceRow`), yatay kaydırılır.</li><li>Gün değiştirici: ok düğmeleri ve tarih (`DateSwitcher`, özel).</li></ul> |
| Düzeltilmeli | <ul><li>Sekmeler kaydırmayla da değişmeli (`HorizontalPager` ve sekme göstergesinin birlikte kayması).</li><li>Daha belirgin, hap biçimli ya da parçalı (segmented) sekme stili.</li><li>Gün değiştirici yerine haftalık şerit: 7 gün ve renkli nokta işaretleri.</li><li>Sınıf seçimi chip yerine başlıktan açılan bir seçici.</li></ul> |

### 4. Kartlar

| | |
| --- | --- |
| Şu an | Özel `SectionCard`. M3 `Card` üstüne kurulu, beyaz, 14 dp köşe, 0,5 dp gölge, isteğe bağlı başlık. Ayrıca yaklaşık 40 yerde doğrudan M3 `Card` var. |
| Kullanıldığı yer | 15 dosyada `SectionCard`, 13 dosyada `Card`: Bugün, Daha, ilaç, aşı, aidat, anket, duyuru, etkinlik, personel, davet. |
| Görünüm sorunu | <ul><li>Bütün kartlar aynı: beyaz kutu, kalın başlık, altında etiket/değer satırları (`LabeledValue`).</li><li>Kartta görsel öğe yok; ikon, renkli şerit, kapak fotoğrafı ya da durum rengi bulunmuyor.</li><li>Bilgi hiyerarşisi zayıf.</li></ul> |
| Düzeltilmeli | <ul><li>Kart türleri tanımlanmalı:<ul><li>özet kartı (ikon, büyük değer ve kısa etiket; ör. "Uyku 1 sa 20 dk");</li><li>zaman akışı kartı (saat, ikon, olay);</li><li>medya kartı (kapak görseli);</li><li>liste satırı kartı (avatar, başlık, alt bilgi, ok);</li><li>vurgu kartı (kurum rengi zemin).</li></ul></li><li>Gölge ve kenar tek bir yerden tanımlanmalı.</li><li>Kartın tamamına dokunulunca detay ekranı açılmalı.</li></ul> |

### 5. Buton türleri

| Tür | Bileşen | Kullanım |
| --- | --- | --- |
| Ana | M3 `Button` | 23 dosya (kaydet, giriş, gönder, oy ver) |
| İkincil | M3 `OutlinedButton` | 8 dosya (davet kodum var, gelmeyecek, teslim) |
| Metin | M3 `TextButton` | 18 dosya (pencere onay/vazgeç, "Bugün") |
| Yüzen | M3 `ExtendedFloatingActionButton` | 10 dosya (yeni duyuru, yeni etkinlik, yükle, yeni ilaç) |
| İkon | M3 `IconButton` | 3 dosya (geri, gün okları) |
| Tehlike | Kırmızı yazılı `TextButton` | `ConfirmDialog` |

- **Eksikler:**
  - Bize özel buton yok, boyut standardı yok: yalnızca giriş ekranında 48 dp yükseklik ayarlı.
  - Yükleniyor hâli (buton içinde dönen gösterge) yalnızca giriş ekranında var.
  - Tonlu (tonal) buton, ikonlu buton ve tam genişlik alt eylem çubuğu (sticky CTA) yok.
  - Basılınca küçülme gibi bir dokunma tepkisi yok.
- **Düzeltilmeli:** tek bir `KresButton` bileşeni:
  - türler: ana, ikincil, tonlu, metin, tehlike;
  - boyutlar: büyük, orta, küçük;
  - ikon desteği ve yükleniyor hâli;
  - alt kenara yapışık eylem çubuğu.

### 6. Giriş alanları

| | |
| --- | --- |
| Şu an | M3 `OutlinedTextField`, 16 dosyada yaklaşık 45 yerde: giriş, davet, duyuru, etkinlik, menü, yemek raporu, ilaç, aşı, aidat, mesaj, personel. |
| Tarih ve saat | **Seçici yok.** `DatePicker` ve `TimePicker` kullanılmıyor; tarihler metin olarak giriliyor (ör. etkinlik ve aşı tarihi). |
| Diğer | <ul><li>`Switch`: 3 dosya. `Checkbox`: 2 dosya. `RadioButton`: dil seçimi ve anket.</li><li>Açılır seçim listesi (dropdown) yok; seçimler chip ya da pencerede liste olarak yapılıyor.</li></ul> |
| Düzeltilmeli | <ul><li>Özel alan bileşeni: dolgu zeminli ya da yumuşak kenarlı, etiketi üstte, yardım ve hata metni aynı yerde, sol ikon desteği.</li><li>Tarih ve saat seçici (alttan açılan panel içinde).</li><li>Sayısal alanlar için adım düğmesi; ör. uyku dakikası bugün serbest metin.</li><li>Seçenekli alanlar için açılır seçim.</li><li>Arama alanı (personel, çocuk, mesaj listesi).</li><li>Mesaj yazma çubuğu ayrı bir bileşen olmalı: ek dosya, gönder ve çok satır desteğiyle.</li></ul> |

### 7. İkonlar

| | |
| --- | --- |
| Set | `material-icons-core`, Material'ın **en küçük** ikon paketi. Toplam **20 farklı ikon** kullanılıyor. |
| Kullanılanlar | Add (8), ShoppingCart (3), oklar (5), DateRange (2), Home, Face, Star, Settings, PlayArrow, Person, Notifications, Menu, Lock, Favorite, Email, CheckCircle, Send, ExitToApp, ArrowBack |
| Sorun | <ul><li>Konuya uymayan anlamlar: Sınıf → surat, Aidat → alışveriş sepeti, Akış → yıldız, İlaç → kalp, Aşı kartı → takvim.</li><li>Yoklama, yemek, uyku, ilaç, servis, teslim, fotoğraf, duyuru gibi kreş kavramlarının ikonu yok.</li><li>Uygulama ikonu ve logo dışında görsel kimlik yok.</li></ul> |
| Düzeltilmeli | <ul><li>Özel ikon seti, tek çizgi kalınlığında ve hem çizgi (outline) hem dolu hâliyle. Kapsam:<ul><li>sekmeler;</li><li>günlük olaylar: geldi, gitti, yemek, uyku, tuvalet, ilaç, ateş, ruh hâli;</li><li>modüller: duyuru, etkinlik, anket, aidat, aşı, döküman, servis, mesaj;</li><li>boş durum çizimleri.</li></ul></li><li>Compose'da `ImageVector` olarak, web'de SVG olarak aynı kaynaktan üretilmeli.</li></ul> |

### 8. Alttan açılan panel (bottom sheet) ve arka plan bulanıklığı

| | |
| --- | --- |
| Şu an | **Hiç yok.** `ModalBottomSheet` kullanılmıyor. 15 dosyada yaklaşık 30 `AlertDialog` var ve bütün formlar bunların içinde. |
| Pencere içindeki formlar | Yeni duyuru, yeni etkinlik, fotoğraf yükleme, yemek listesi günü, çocuk yemek ve uyku raporu, teslim kaydı, ilaç talimatı, aşı, aidat dönemi, ödeme, hatırlatma, anket, yeni mesaj alıcı seçimi, personel ekleme, gelmeyecek bildirimi. |
| Bulanıklık | **Yok.** Pencerenin arkası Material'ın düz gri örtüsü. |
| Düzeltilmeli | <ul><li>Formlar alttan açılan panele taşınmalı: tutma çubuklu, yarım ve tam yükseklik, klavyeyle birlikte yükselen.</li><li>Uzun formlar (etkinlik, ilaç, aşı, personel) tam ekran form sayfası olmalı.</li><li>Arka planda bulanıklık ya da kurum renginde yarı saydam örtü olmalı. iOS ve Android 12+ gerçek bulanıklığı destekliyor; eski Android için yarı saydam örtüyle yedek gerekir.</li><li>`AlertDialog` yalnızca kısa onaylarda (silme, çıkış) kalmalı.</li></ul> |

### 9. Sayfa geçiş animasyonları

| Yön | Şu an | Olması gereken |
| --- | --- | --- |
| Sağdan sola (ileri) | Yok; Navigation'ın varsayılan solma geçişi | Detay ve alt sayfaya girerken |
| Soldan sağa (geri) | Yok; aynı solma geçişi | Geri dönerken; iOS'ta kenardan kaydırarak geri gelme |
| Alttan üste | Yok | Form, fotoğraf görüntüleyici, "yeni" ekranları |
| Üstten alta | Yok | Bildirim ve uyarı şeridi |

- **Şu an:** `NavHost` için `enterTransition` ya da `exitTransition` tanımı yok, yani bütün geçişler Navigation'ın
  varsayılan solma (fade) geçişi.
- **Diğer hareketler:**
  - `AnimatedVisibility`, `AnimatedContent`, `Crossfade` ve paylaşılan öğe geçişi kullanılmıyor.
  - Tek animasyon, mesajlarda en alta kaydırma.
- **Düzeltilmeli:** geçişler tek bir yerde tanımlanmalı (rota türüne göre "ileri", "modal", "sekme") ve hareket
  süreleri ile eğrileri tasarım değişkeni olmalı. Ayrıca:
  - fotoğraf listesi → görüntüleyici için paylaşılan öğe geçişi;
  - sekmeler arası yumuşak geçiş.

### 10. Yükleniyor, boş ve hata ekranları

| Durum | Şu an | Kullanım |
| --- | --- | --- |
| Yükleniyor | M3 `CircularProgressIndicator`, ekran ortasında (`LoadStateView`) | 21 dosya |
| Boş | Özel `EmptyState`: ortalanmış gri metin | 17 dosya |
| Hata | Özel `ErrorState`: metin ve "Tekrar dene" butonu | 2 dosya doğrudan, 21 dosya `LoadStateView` üzerinden |
| Sunucuya ulaşılamıyor | Metin, "Tekrar dene" ve "Çıkış" (`App.kt`) | açılış |
| Açılış | Dönen daire | açılış |

- **Lottie yok.** Projede Lottie kütüphanesi ya da animasyon dosyası yok; çizim ve görsel de yok
  (`composeResources` klasörü yok).
- **Diğer eksikler:**
  - iskelet yükleme (skeleton/shimmer) yok;
  - aşağı çekip yenileme (pull to refresh) yok;
  - çevrimdışı uyarı şeridi yok.
- **Düzeltilmeli:**
  - Listelerde iskelet yükleme.
  - Boş durumlar için çizim, başlık, açıklama ve eylem butonu (ör. "Henüz duyuru yok · Duyuru yaz").
  - Hata türüne göre ayrı mesaj: bağlantı yok, yetki yok, bulunamadı.
  - Lottie ya da Compose ile yazılmış kısa animasyonlar: başarı tiki, yükleme, boş kutu.
  - Açılışta kurum logolu karşılama ekranı.
  - Her listede aşağı çekip yenileme.

### 11. Dokunma geri bildirimi

| | |
| --- | --- |
| Şu an | Yalnızca Material'ın varsayılan dalga efekti (ripple): butonlarda ve `clickable` satırlarda (9 dosya). |
| Titreşim (haptic) | **Yok.** `HapticFeedback` kullanılmıyor. |
| Basılı hâl | Kartlarda basılma hâli yok; çoğu kart dokunulabilir değil. Uzun basma (`combinedClickable`) yok. |
| Düzeltilmeli | <ul><li>Basılınca hafif küçülme (scale) ve renk değişimi.</li><li>Önemli işlemlerde titreşim: yoklama işaretleme, teslim onayı, kaydetme, hata.</li><li>Listelerde kaydırarak işlem (ör. bildirimi okundu yapma).</li><li>iOS'ta dalga efekti yerine opaklık değişimi (platforma uygun his).</li></ul> |

### 12. Karanlık mod

| | |
| --- | --- |
| Şu an | **Yok.** `KresTheme` yalnızca `lightColorScheme` kuruyor; `isSystemInDarkTheme` ve `darkColorScheme` kullanılmıyor. Fotoğraf görüntüleyicinin arka planı sabit koyu gri. |
| Düzeltilmeli | <ul><li>Her kurum paletinden karanlık şema türetilmeli: ana renk açılır, yüzeyler koyu nötr olur.</li><li>Kontrast denetimi iki şema için de yapılmalı. Marka yönetiminde açık şema için kontrast denetimi zaten var.</li><li>Kullanıcı ayarı: sistem, açık, koyu.</li><li>`StatusColors` (yeşil, turuncu, kırmızı, gri) karanlık şemada ayrı tonlar almalı.</li></ul> |

### 13. Kurum renklerinin uygulandığı yerler

> **Güncel (15 Aralık 2026):** kurum rengi kaldırıldı. Uygulama her kurumda aynı sabit Şeker Bulut paletini kullanır;
> aşağıdaki inceleme eski, kurum paletli tema içindir.

Tema kurumun paletinden kuruluyor (`ui/theme/Theme.kt`, Platform Yönetimi → Marka). Paletteki ana renk, ikincil renk,
yüzey ve yazı renkleri Material rollerine eşleniyor; açık zeminli "container" renkleri ana renkten türetiliyor.

| Yer | Kurum rengi |
| --- | --- |
| Ana butonlar, yüzen buton | Var (primary) |
| Seçili sekme vurgusu, seçili chip | Var: ikincil rengin açık tonu (M3 varsayılanı) |
| "Daha" menüsündeki ikonlar | Var (primary) |
| Giriş ekranı başlığı, gün değiştiricideki "Bugün" | Var (primary) |
| Avatar zemini | Var (ana rengin açık tonu) |
| Üst başlık çubuğu | **Yok**: sayfa arka planı |
| Kartlar | **Yok**: beyaz |
| Alt menü zemini | **Yok**: M3 yüzey rengi |
| Durum renkleri (geldi, gecikmiş, ödendi) | Sabit: yeşil, turuncu, kırmızı, gri (kurumdan bağımsız) |
| Uygulama ikonu, açılış ekranı | Yok (kuruma özel derlemede yalnızca giriş logosu) |

- **Kullanım ölçüsü:** kodda `colorScheme.primary` yalnızca 7 yerde geçiyor; renklerin büyük kısmı nötr gri
  (`onSurfaceVariant`, 42 yer).
- **Düzeltilmeli:**
  - Kurum rengi bilinçli yerlere taşınmalı: büyük başlık zemini ya da degradesi, "Bugün" özet kartı, seçili sekme,
    rozetler, boş durum çizimleri.
  - İkincil renk için kullanım alanı tanımlanmalı. Bugün neredeyse hiç görünmüyor.

### Yazı tipi ve boşluklar (ek)

- **Yazı tipi:** özel font yok; Material'ın varsayılan yazı ölçüleri ve sistem fontu kullanılıyor. En çok
  `bodySmall` (28) ve `bodyMedium` (20) geçiyor. Başlık stilleri (`headline`, `title`) neredeyse hiç kullanılmıyor,
  bu yüzden hiyerarşi düz görünüyor.
- **Boşluklar:** sabit sayılarla yazılmış (16, 12, 10, 8 dp). Ortak boşluk ölçeği ya da tasarım değişkeni (token) yok.
- **Düzeltilmeli:** kurum markasına uygun bir font ailesi (Türkçe karakter desteği şart) ve tasarım değişkenleri:
  renk, yazı, boşluk, köşe, gölge, hareket.

## Ekran envanteri (uygulama)

### Giriş

- **Bugün:** tek bir giriş ekranı var ("Veli Uygulaması ve Kurum Paneli"). E-posta ve şifre alanları, altında
  "Davet kodum var" düğmesi. Veli davet koduyla kaydoluyor (`InviteScreen`).
- **İstenen:** iki ayrı giriş, **Veli** ve **Personel**. Müdür, muhasebe ve servis ayrı uygulama değil; personel
  girişinden sonra rol ve yetkiye göre ekran açılıyor. Sunucu tarafı zaten böyle çalışıyor (`Access` ve `can(...)`).
  Eksik olan yalnızca girişteki ayrım ve ilk ekranın buna göre biçimlenmesi.
- **Eksik:**
  - "Şifremi unuttum" ekranı: şifre linki bugün yalnızca yönetici ya da destek ekibi tarafından üretiliyor.
  - Karşılama ve tanıtım ekranları.
  - Açılış ekranı (splash).

### Veli tarafı (bugün 12 ekran)

| Ekran | Durum |
| --- | --- |
| Bugün: yoklama, servis ve teslim, yemek ve uyku, ilaçlar, günün menüsü, son fotoğraflar | Var, tek uzun sayfa (kartlar) |
| Akış: Duyurular · Fotoğraf ve video | Var |
| Fotoğraf/video görüntüleyici | Var |
| Takvim: Etkinlikler · Yemek listesi | Var |
| Daha (menü) | Var |
| Mesajlar → Konuşma | Var |
| Bildirimler | Var |
| Anketler | Var |
| İlaç talimatları | Var |
| Aşı kartı | Var |
| Aidat | Var |
| KVKK ve gizlilik | Var |
| Dil seçimi | Var |
| Kapanış ekranı (kurum kapatıldıysa) | Var (#7) |

**Veli tarafında eksik ekranlar:**

- **Detay ekranları:**
  - duyuru detayı (bugün kartta tam metin);
  - etkinlik detayı: katılım ve izin, konum, ekler;
  - günlük rapor detayı ve geçmiş günler ("Bugün" yalnızca bugünü gösteriyor, geçmişe gidilemiyor);
  - aidat dönemi ve ödeme detayı;
  - anket detayı ve sonuçları.
- **Çocuk profili:** fotoğraf, sınıf, öğretmenler, alerji ve sağlık özeti, yetkili teslim alacak kişiler, acil durum
  kişileri.
- **Uyku:** ayrı bir ekran ya da zaman çizelgesi yok; uyku yalnızca dakika olarak bir satırda.
- **Günlük zaman akışı:** geldi → kahvaltı → uyku → ilaç → gitti (saatli).
- **Bülten:** haftalık ya da aylık, sınıf ve okul bülteni.
- **Dökümanlar:** sözleşme, form, okul yönetmeliği, ödev ve etkinlik kağıdı.
- **Galeri:** albüm ve etiketli fotoğraflar ("benim çocuğumun fotoğrafları").
- **Profil ve hesap:**
  - profil düzenleme (ad, telefon, fotoğraf);
  - şifre değiştirme;
  - ikinci veli ya da aile üyesi ekleme.
- **Ayarlar:**
  - bildirim tercihleri;
  - tema (açık, koyu);
  - birden çok çocuk ve kurum arasında geçiş. Bugün çocuk seçimi bir chip sırası.
- **Yardım ve iletişim:** okulu ara, adres, çalışma saatleri.

### Personel tarafı (bugün öğretmende 13, müdürde 15, muhasebede 8, serviste 9 ekran)

| Ekran | Öğretmen | Müdür | Muhasebe | Servis |
| --- | --- | --- | --- | --- |
| Sınıf: Yoklama · Yemek · İlaç · Teslim | ✓ | ✓ | – | Yalnızca Yoklama (okuma) ve Teslim |
| Akış, Takvim, Daha | ✓ | ✓ | ✓ | ✓ |
| Mesajlar → Konuşma | ✓ | ✓ | – | – |
| Bildirimler, Anketler, KVKK, Dil | ✓ | ✓ | ✓ | ✓ |
| Aidat yönetimi → Dönem ödemeleri | – | ✓ (Daha menüsünden) | ✓ (ana sekme) | – |
| Personel | – | ✓ | – | – |

Rol ve yetki ayrımı doğru çalışıyor; ama her rolün gördüğü ekranlar sayıca az ve hepsi liste ya da pencere.

**Personel tarafında eksik ekranlar:**

- **Çocuk listesi ve çocuk profili:** sağlık, alerji, teslim alacak kişiler, veliler, belgeler. Bu ekranlar
  bugün yalnızca web'deki Kurum Paneli'nde var (`/cocuklar`).
- **Günlük rapor:** çocuk başına tek ekranda yemek, uyku, tuvalet, ruh hâli ve not girişi. Bugün "Yemek"
  sekmesinde pencere içinde.
- **Uyku:** sınıf için uyku başlat/bitir ekranı (zamanlayıcı). Bugün dakika elle yazılıyor.
- **Sınıf özeti (öğretmen ana sayfası):** gelen ve gelmeyen sayısı, bekleyen ilaç dozları, bugünkü etkinlikler,
  okunmamış mesajlar.
- **Müdür paneli (özet):** kurum geneli yoklama oranı, geciken aidatlar, son duyurular. Bugün müdürün ana sekmesi
  öğretmenle aynı "Sınıf".
- **Bülten ve döküman yayınlama.**
- **Etkinlik detayı:** katılım ve izin listesi.
- **Duyuru detayı:** okundu bilgisi.
- **Personel detayı:** yetkiler ve sınıflar. Bugün liste ve pencere.
- **Raporlar:** devam çizelgesi, aylık yoklama, aidat tahsilat raporu.
- **Kurum ayarları:** modüller, KVKK metinleri. Bugün web'de (`/ayarlar`, `/kvkk`); uygulamada yok.
- **Profil, ayarlar, şifre değiştirme:** veliyle aynı eksikler.

## Web (Kurum Paneli ve Platform Yönetimi), kısa

- **Bileşenler:** Tailwind CSS 4 ve 5 küçük özel bileşen dosyası (`web/src/components/ui`: button, form, layout,
  feedback, remote-image). Hazır bileşen kütüphanesi yok.
- **İkon yok:** ikon kütüphanesi de, SVG ikon da yok; menüler yalnızca yazı. "Basma kalıp HTML" izleniminin web'deki
  ana nedeni bu.
- **Karanlık mod yok** (`dark:` sınıfı hiç kullanılmıyor). Kurum rengi CSS değişkeniyle butonlara ve üst çubuğa
  uygulanıyor.
- **Sayfa sayısı:** Kurum Paneli'nde 17 bölüm (çocuklar, yoklama, günlük rapor, teslim, ilaç, aşı, galeri, duyuru,
  etkinlik, yemek listesi, anket, mesaj, aidat, personel, KVKK, ayarlar, bildirimler); Platform Yönetimi ayrı.
- **Düzeltilmeli:** uygulamayla aynı tasarım değişkenleri ve aynı ikon seti (SVG); tablo, boş durum, yan menü ve form
  bileşenlerinin yeniden tasarlanması.

## Sonraki adım için öneri (bu belgenin kapsamı dışında)

1. **Tasarım değişkenleri:** renk (açık ve koyu, kurum paletinden türetilen), yazı, boşluk, köşe, gölge, hareket.
2. **3 tam şablon:** her biri kendi ikon setiyle, aynı ekran listesi üzerinde. Önerilen ekran listesi:
   - giriş (veli ve personel);
   - Bugün (veli);
   - Sınıf (öğretmen);
   - Akış;
   - etkinlik detayı;
   - çocuk profili;
   - mesajlar;
   - form paneli (alttan açılan);
   - boş, yükleniyor ve hata durumları;
   - karanlık mod.
3. **Seçim ve harmanlama:** Furkan bir şablonu seçer, gerekirse diğerlerinden parça alır.
4. **Ortak bileşen kütüphanesi:** `KresTopBar` (large title), `KresTabs` (pager'lı), `KresCard` türleri,
   `KresButton`, `KresField` ve seçiciler, `KresSheet`, `KresIcon`, durum bileşenleri, geçiş tanımları. Ekranlar
   bu kütüphaneye geçirilir; yeni ekranlar (envanterdeki eksikler) doğrudan bu bileşenlerle yazılır.
