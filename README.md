# Kreş platformu

Kreş ve anaokulları için çok kurumlu (SaaS) bir platform: veliyle kurum arasındaki günlük akışı (yoklama, rapor,
fotoğraf, ilaç, mesaj, aidat...) tek yerde toplar. Tek sunucu, tek API sözleşmesi; mobil, masaüstü ve web istemcileri.

> **Karar (15 Aralık 2026):** web artık uygulama platformu değil; tanıtım sitesine dönüşecek. Furkan site tasarımını onaylayana kadar `web/` altında geliştirme yapılmaz. Ayrıntı: [docs/oneriler/web-tanitim-sitesi.md](docs/oneriler/web-tanitim-sitesi.md).

> **Karar (15 Aralık 2026):** renk kuruma göre değişmez. Uygulama ve web her kurumda aynı sabit Şeker Bulut paletini (yeşil ana renk, açık ve koyu tema) kullanır. Kurum başına palet seçimi ve logodan renk çıkarma iptal edildi; white label yalnız kurum adı, kısa ad ve logodan oluşur.

**İçindekiler**

1. [Ürün: üç taraf, roller ve izinler](#1-ürün-üç-taraf-roller-ve-izinler)
2. [Modüller ve durumları](#2-modüller-ve-durumları)
3. [Repo yapısı](#3-repo-yapısı)
4. [Mimari](#4-mimari)
5. [API özeti](#5-api-özeti)
6. [Yerelde kurulum ve çalıştırma](#6-yerelde-kurulum-ve-çalıştırma)
7. [KVKK ve veri](#7-kvkk-ve-veri)
8. [Canlıya alma: yapılacaklar](#8-canlıya-alma-yapılacaklar)
9. [Belgeler](#9-belgeler)

---

## 1. Ürün: üç taraf, roller ve izinler

Ürünün üç yüzü vardır (`shared/.../model/AccessRules.kt` › `AppSurface`):

| Yüz | Kim kullanır | Nerede |
| --- | --- | --- |
| **Veli Uygulaması** | Veli | Mobil, masaüstü, web (`/`) |
| **Kurum Paneli** | Müdür, öğretmen, personel (ör. muhasebe), servis | Mobil, masaüstü, web (`/`) |
| **Platform Yönetimi** | Bizim ekip | Web (`/platform`) |

Ürün dilinde **yalnızca iki giriş** vardır: **veli** ve **personel**. Veli Uygulaması ile Kurum Paneli aynı
uygulamadır; müdür, muhasebe ya da servis için ayrı uygulama yoktur. Kimin hangi ekranı göreceğini dört şey belirler:

1. **Rol** (`Role`, `Models.kt`)
2. **Paket** (`Permission`, `Platform.kt`; müdürün personele verdiği muhasebe ya da servis paketi)
3. **Kişinin açık modülleri** (`StaffModule`, `Modules.kt`; rol + paket + müdürün kişiye özel açtıkları)
4. **Kurumun açtığı özellikler** (`Feature`, `Platform.kt`)

Kuralların hepsi `shared/.../model/` altındadır: `AccessRules.kt`, `Modules.kt` › `staffModules` ve `Platform.kt` ›
`effectivePermissions` / `effectiveRoles`. Her uç nokta rolünü, iznini, özelliğini ve modülünü `Api.kt` içinde taşır;
sunucu her istekte bunları sırayla denetler (`ApiRouting`: rol → izin → özellik → modül, sonra
`server/.../core/Access.kt` ile çocuk kapsamı). Uygulama ve web aynı tanımla yalnızca ekranları gizler. Kapalı
modüle gelen istek `403 module_hidden` alır. Platform Yönetimi ayrı bir girişle (`/platform/giris`) ve ayrı oturumla
çalışır; çocuk, veli, sağlık, fotoğraf ve mesaj içeriğine hiç erişemez (yalnızca sayılar ve depolama toplamı).

### Kurum rolleri

| Rol (kod) | Ürün adı | Ne yapar |
| --- | --- | --- |
| `TEACHER` | Öğretmen | **Temel rol.** Bütün sınıflar ve bütün modüller (aidat ve raporlar dahil); görür, ekler, düzenler, siler |
| `ADMIN` | Müdür | Öğretmen + yalnız müdüre ait işler: çocuk kaydını silme (30 gün geri alınabilir), öğretmen / personel kaydını kapatma, çocuğu ve öğretmeni sınıfa atama, personel ekleme ve rol verme, ön kayıt onayı / reddi, kurum ayarları ve modül açma / kapatma, servis rotalarını kurma, kişiye özel modül açma |
| `STAFF` | Paket personeli | Yalnızca verilen paketin modülleri (ör. yalnız muhasebe) |
| `DRIVER` | Servis görevlisi | Servis paketi rolüne dahildir: yalnızca kendi rotası |
| `GUARDIAN` | Veli | Yalnızca kendi çocuğu. İlaç talimatını ve onayları yalnız veli verir; teslim alacak kişiyi veli ekler |

Öğretmen olan kişide hiçbir şey gizlenmez: paketler öğretmen rolüne eklenir ve roller birleşir.

### Paketler ve modüller

| Modül (`StaffModule`) | Öğretmen, müdür | Yalnız muhasebe (`FEES`) | Yalnız servis (`TRANSPORT`) |
| --- | --- | --- | --- |
| Duyuru, etkinlik ve takvim; belgeler; mesajlar; bildirimler | ✅ | ✅ | ✅ |
| Yoklama | ✅ | ✅ (bütün çocuklar) | ✅ (rotasındaki çocuklar) |
| Aylık menü, bülten | ✅ | ✅ | — |
| Aidat ve muhasebe özeti, raporlar, ön kayıt | ✅ | ✅ | — |
| Teslim durumu ve teslim alacak kişiler | ✅ | — | ✅ |
| Sağlık kartı, ilaç, aşı | ✅ | — | — |
| Günlük yemek / uyku / gelişim, fotoğraf-video, anket, veli onayları | ✅ | — | — |

- Muhasebe çocuk listesini ve veli iletişimini görür; servis rotasındaki çocukları, velinin ve acil durum kişisinin
  telefonunu görür. Sağlık ayrıntısı ikisine de kapalıdır.
- **Kişiye özel modül:** müdür gizli bir modülü tek kişiye açar (`PUT /api/staff/{userId}/modules`, gerekçeli, kayda
  geçer). Öğretmen ve müdür zaten her modülü gördüğü için yalnız muhasebe ve servise uygulanır.
- **Mesajlar:** öğretmen ve müdür çocuğun sınıf konuşmasında yazar. Muhasebe ve servis veliyle **birebir** konuşma açar;
  sınıf konuşmasındaki bakım içeriğini görmez. Müdür birebir konuşmaları da görür.
- Muhasebe paketli servis yoklamayı bütün çocuklar için görür, teslimi ise yine yalnızca rotasındaki çocuklar için yapar
  (`Access.staffChildScope` ve `Access.pickup`).

Diğer yetkiler kimseye ayrıca verilmez, rolden hesaplanır:

| Yetki | Kimde |
| --- | --- |
| `ENROLLMENT` Kayıt bilgisi ve davet | Öğretmen, müdür, muhasebe paketi |
| `ORG_BROADCAST` Kurum geneli paylaşım | Öğretmen, müdür; muhasebe ve servis duyuru modülüyle |
| `MENU` Yemek listesi | Öğretmen, müdür, muhasebe paketi |
| `REPORTS` Raporlar | Öğretmen, müdür, muhasebe paketi |
| `FEES` Aidat | Öğretmen, müdür, muhasebe paketi |
| `SETTINGS` Kurum ayarları | Yalnızca müdür |
| `STAFF` Personel yönetimi | Yalnızca müdür |

### Her rolde geçerli kurallar

- **Silinmez, iptal edilir:** aidat ödemesi (`POST /api/fees/payments/{id}/cancel`), yoklama (değişiklik kayda geçer)
  ve ilaç talimatı (`POST /api/medications/{id}/cancel`) gerekçeyle iptal edilir; geçmişte kalır.
- **İşlem kaydı:** ödeme, aidat planı, yoklama değişikliği, ilaç talimatı ve dozu, çocuk kaydı silme / geri alma kimin,
  ne zaman yaptığıyla yazılır (`GET /api/audit`, yalnız müdür). Yetki değişiklikleri ayrıca
  `GET /api/staff/access-log`.
- Fotoğraf izni olmayan çocuğun göründüğü medya velilerle paylaşılmaz.
- Anonim ankette (`anonymous: true`) kimin yanıtladığı öğretmen ve müdür dahil kimseye görünmez.
- Başkasının girdiği kaydı (duyuru, aşı) müdür ve öğretmen düzeltebilir; veli yalnızca kendi girdiğini.
- **Kurum ayarı:** "Öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görsün" (`PUT /api/organization/health-scope`,
  varsayılan kapalı). Açıkken öğretmen başka sınıfın sağlık kartını, ilacını ve aşısını göremez; müdür etkilenmez.

### Platform rolleri (`PlatformRole`)

| Rol | Ne yapar |
| --- | --- |
| `ADMIN` (Platform yöneticisi) | Her şey: kurum, paket, ödeme takibi, destek, kapatma ve silme |
| `SUPPORT` (Destek) | Kurum durumu, notlar, destek işlemleri, duyurular, marka, metinler |
| `FINANCE` (Finans) | Ödeme takibi, ücretlendirme dönemi ve abonelik tarihleri |

---

## 2. Modüller ve durumları

Kurum bazında açılıp kapatılan modüller `Feature` enum'undadır. Kapalı modülün ekranı gizlenir, API'si `403` döner.
Kurum yöneticisi yalnızca **paketine dahil** modülleri açabilir; platform ekibi kuruma özel ek modül açabilir.

**Durum etiketleri:**
✅ **Var**: sunucu, uygulama ve web'de çalışıyor.
🔧 **Geliştiriliyor (sunucu)**: sunucu tarafı yapılıyor; arayüzü yeni tasarım onaylanınca gelecek.

### Var olan modüller

| Modül | Ne sağlar | Kim | Durum |
| --- | --- | --- | --- |
| Yoklama (`ATTENDANCE`) | Sınıfın günlük yoklaması (toplu kayıt); veli "bugün gelmiyor" bildirir | Öğretmen, servis, veli | ✅ |
| Günlük rapor (`DAILY_REPORT`) | Kahvaltı / öğle / ara öğün, uyku süresi, ruh hâli, not; varsayılan + istisnalarla toplu giriş; veli geçmişi görür | Öğretmen, veli | ✅ |
| İlaç takibi (`MEDICATION`) | Veli talimat girer, öğretmen "verildi" işaretler, veliye bildirim gider | Veli, öğretmen | ✅ |
| Aşı takibi (`VACCINATION`) | Çocuğun aşı kayıtları ve planı | Veli, yönetici (yazma); öğretmen (okuma) | ✅ |
| Fotoğraf ve video (`MEDIA`) | Süreli linkle doğrudan depolamaya yükleme, çocuk etiketleme, galeri; veli yalnızca kendi çocuğunun etiketli olduğu medyayı görür | Öğretmen, veli | ✅ |
| Duyurular (`ANNOUNCEMENTS`) | Sınıfa ya da (`ORG_BROADCAST` ile) tüm kuruma duyuru | Personel, herkes okur | ✅ |
| Etkinlik ve izin formu (`EVENTS`) | Etkinlik takvimi; veli izin verir ya da vermez | Personel, veli | ✅ |
| Yemek listesi (`MENU`) | Aylık yemek listesi | `MENU` izni, herkes okur | ✅ |
| Teslim zinciri (`HANDOVER`) | "Okula ulaştı / veliye teslim edildi" kayıtları | Öğretmen, servis, veli | ✅ |
| Anket (`POLLS`) | Seçenekli anket (tek ya da çok seçim, kapanış tarihi); veli oy verir, oyunu değiştirebilir | Personel, veli | ✅ |
| Mesajlaşma (`MESSAGES`) | Veli ile sınıf personeli arasında konuşmalar, okundu bilgisi | Veli, öğretmen, yönetici | ✅ |
| Aidat (`FEES`) | Dönem açma (tüm aktif çocuklara borç yazılır), ödendi/ödenmedi, şablonlu hatırlatma; veli kendi borcunu görür | `FEES` izni, veli | ✅ |
| Bildirimler | Uygulama içi bildirim kutusu + anlık bildirim altyapısı (`NotificationType`). Tek yönlü: kurum gönderir, veli alır; kurum tarafının (personel) bildirim alanı yok | Veli | ✅ |
| KVKK onayları | Aydınlatma metni ve açık rıza (`MEDIA`, `HEALTH`); sürümlü, onaylanmadan uygulama açılmaz | Herkes; `SETTINGS` yayınlar | ✅ |
| Personel ve paket yönetimi | Personel hesabı, rol, paket, öğretmenin sınıfı, şifre linki, sistemden çıkarma / geri açma, değişiklik kaydı | Müdür | ✅ |
| Servis rotaları | Müdür rotayı ve görevlisini kurar; servis yalnızca kendi rotasını, yoklama durumunu ve teslim zincirini görür | Müdür, servis paketi | ✅ (sunucu) |
| Kayıt ve davet | Çocuk kaydı, veliye davet kodu | `ENROLLMENT` izni | ✅ |
| Marka (white label) | Kurum adı, kısa ad (`/giris?kurum=...`) ve logo; renk her kurumda aynı (sabit Şeker Bulut paleti); yeni sürüm gerekmez | Platform (destek) | ✅ |
| Uzaktan metin ve dil | Ekran metinleri sunucudan değişir, yeni dil eklenir; cihaz sürümlü paket indirir (bkz. [metinler ve diller](docs/metinler-ve-diller.md)) | Platform (destek, yönetici) | ✅ |
| Kurum yaşam döngüsü | Deneme → Aktif / Pasif → Kapatıldı → 30 gün bekleme → kalıcı silme; bekleme süresinde yönetici verileri ZIP olarak dışa aktarır; uyarı e-postaları | Platform, kurum yöneticisi | ✅ |
| Platform yönetimi | Kurumlar ve kullanım sayıları, paketler, kuruma özel modül, notlar, kurum yöneticisi açma, şifre linki, kurum yöneticileriyle mesajlaşma, ödeme takibi (aylık / yıllık dönemler, elle ödendi işareti; fatura yok), değişiklik kaydı, silme kayıtları | Platform ekibi | ✅ |

### Geliştirilen modüller

Sunucu tarafı ayrı PR'larla geliyor; arayüzleri **yeni tasarım onaylanınca** eklenecek. ✅ (sunucu): uç noktalar,
göç, yetki ve testler hazır, ekran yok.
Uç noktalar eklendikçe [OpenAPI şeması](#5-api-özeti) güncellenir.

| Modül | Kapsam | Durum |
| --- | --- | --- |
| Bülten (`BULLETIN`) | Dönemlik bülten: taslak → yayın; yayınlanınca veliler bildirim alır; kitle kurum ya da sınıf | ✅ (sunucu) |
| Döküman paylaşımı (`DOCUMENTS`) | PDF, görsel, Word, Excel (≤ 25 MB) doğrudan depolamaya yüklenir; kitle kurum, sınıf ya da tek çocuk; süreli indirme linki | ✅ (sunucu) |
| Uyku takibi (`SLEEP`) | Sınıfta toplu "uyudu / uyandı", düzeltme, çocuğun gününde ve geçmişinde uyku kayıtları | ✅ (sunucu) |
| Anket türleri | Tek seçmeli, çok seçmeli, yazılı yanıt; seçmeli ankete isteğe bağlı yorum. Personel yorumları adla görür, veli yalnızca kendisininkini | ✅ (sunucu) |
| Aidat takibi (genişletilmiş) | Çocuk başına aylık plan ve ödeme günü; "ayı oluştur"; Bekliyor / Ödendi / Gecikti; ödeme tarihi, yöntemi (nakit / havale / kart) ve notu; kısmi ödeme; "Hatırlat" (`{kalan}` dahil); aylık muhasebe özeti. **Ödeme entegrasyonu yok** (tahsilat uygulama dışında) | ✅ (sunucu) |
| Teslim alacak kişiler (`HANDOVER`) | Veliler + yetkili kişiler listesi; teslimde listeden seçilen kişi doğrulanır, listede olmayan teslim velilere ayrıca bildirilir | ✅ (sunucu) |
| Sağlık kartı (`HEALTH_CARD`) | Kan grubu, doktor, alerjiler (şiddet, tepki), kronik durumlar, sıralı acil durum kişileri; sağlık rızası ister; çocuk kaydındaki alerji özeti buradan gelir | ✅ (sunucu) |
| Ön kayıt (`PRE_REGISTRATION`) | Kurum bağlantısından oturumsuz başvuru (aydınlatma onayı zorunlu), liste, müdür onayı → çocuk kaydı + veli daveti e-postası; ret; 180/365 gün saklama | ✅ (sunucu) |
| Veli onayları (`APPROVALS`) | Gezi izni, fotoğraf izni (belirli kullanım için; uygulamadaki paylaşım KVKK rızasına bağlı kalır), diğer; çocuk başına onay / ret + not; son günden sonra değişmez | ✅ (sunucu) |
| Gelişim takibi (`DEVELOPMENT`) | Öğretmen çocuğu beş alanda (motor, dil, bilişsel, sosyal-duygusal, öz bakım) dört seviyeyle değerlendirir; veli görür | ✅ (sunucu) |
| Müdür raporları | Devam (çocuk başına gün ve oran), aidat (aylara göre beklenen / tahsil / kalan), gelişim (alan ortalamaları, son seviyeler) | ✅ (sunucu) |
| Profil fotoğrafı | Kullanıcı kendi fotoğrafını; veli kendi çocuğunun, personel velinin fotoğraf izni varsa çocuğun fotoğrafını koyar | ✅ (sunucu) |
| Etkinlik kapak görseli | Hazır setten (11 tema; çizimi istemci yapar) ya da yüklenen görsel | ✅ (sunucu) |
| Bildirim merkezi | Sayfalı kutu, kategoriler, okunmamış sayısı, silme, kategori başına anlık bildirim tercihi | ✅ (sunucu) |
| Mesaj oluşturucu | Şablonlar, kişiye özel yer tutucular (`{veli}`, `{cocuk}`, `{sinif}` …), önizleme, uygulama bildirimi + SMS (adaptör; sağlayıcı yok) | ✅ (sunucu) |
| Video küçük resimleri | İstemci videonun bir karesini çıkarıp yükler (sunucuda video işleme yok) | ✅ (sunucu) |
| Anlık bildirim adaptörleri | FCM ve APNs; iOS cihazları APNs ayarlıysa doğrudan APNs'e, değilse FCM'e gider | ✅ (sunucu) |
| Çevrimdışı yoklama | Cihaz kuyruğundaki yoklamalar `opId` ile bir kez uygulanır; sonradan değişmiş kayıt ezilmez, çakışma olarak döner; en fazla 7 gün geriye | ✅ (sunucu) |
| İstek sınırı | Uç nokta başına katman (standart, açık, hassas, toplu); 429 + `Retry-After` | ✅ |

### Yeni arayüz tasarımı

Bugünkü arayüz Material 3 varsayılanlarıyla kurulu. Yeni tasarım için **3 şablon** hazırlanıyor ve onay bekliyor;
onaylanan şablondan ortak bileşen kütüphanesi çıkarılacak. Bugünkü durumun dökümü:
[docs/tasarim-dokumu.md](docs/tasarim-dokumu.md).
Ekranların bugünkü görüntüleri: ["Kreş ekranları" artifact'i](https://claude.ai/artifact/C3xXmmbvG6BcpNjxJs27Rs) ve
[docs/screenshots](docs/screenshots/README.md).

---

## 3. Repo yapısı

```
kindergarten/
├── shared/       Ortak sözleşme (Kotlin Multiplatform)
├── server/       Ktor API sunucusu
├── composeApp/   Mobil + masaüstü uygulama (Compose Multiplatform)
├── iosApp/       iOS kabuğu (Xcode projesi)
├── web/          Next.js web: BFF + veli/kurum paneli + Platform Yönetimi
├── api/          Üretilmiş OpenAPI şeması
├── deploy/       Docker Compose, Caddy, yedek betiği
├── docs/         Belgeler
├── gradle/       Sürüm kataloğu ve Gradle wrapper
└── .github/      CI iş akışları
```

| Klasör | Rolü |
| --- | --- |
| `shared/` | **Sözleşme.** `api/Api.kt` (kurum uç noktaları), `api/PlatformApi.kt` (Platform Yönetimi), `api/Endpoint.kt` (uç nokta DSL'i), `model/` (veri modelleri, `AccessRules.kt` rol kuralları, `Platform.kt` modül/izin/KVKK), `i18n/` (metin anahtarları, gömülü Türkçe ve çeviriler, dil paketleri). Sunucu, uygulama ve web bu modülden beslenir. |
| `server/` | **Ktor 3** sunucusu. Exposed (SQL), Flyway göçleri (`src/main/resources/db/migration`), PostgreSQL (yerelde gömülü). `features/` uç nokta işleyicileri, `core/` yetki, oturum, KVKK, yaşam döngüsü, dışa aktarma; `storage/` yerel disk / S3; `notify/` e-posta ve anlık bildirim; `seed/` yerel demo verisi; `openapi/` şema üretici; `tools/` ilk platform hesabını açan komut. |
| `composeApp/` | **Compose Multiplatform** uygulaması: Android, iOS, masaüstü (Windows, macOS, Linux). `shared`'e doğrudan bağlıdır; aynı `Api.*` tanımlarını çağırır. Bkz. [composeApp/README.md](composeApp/README.md). |
| `iosApp/` | iOS için Xcode projesi; Kotlin kodunu framework olarak gömer. |
| `web/` | **Next.js 16** + TypeScript + Tailwind. Tarayıcıya hizmet veren BFF (`/bff`, `/session`), Veli Uygulaması ve Kurum Paneli (`/`), Platform Yönetimi (`/platform`). Tipler OpenAPI'den üretilir. Bkz. [web/README.md](web/README.md). |
| `api/` | `openapi.json` (elle düzenlenmez, `:server:exportOpenApi` üretir) ve istemci kuralları: [api/README.md](api/README.md). |
| `deploy/` | Tek sunucu kurulumu: `docker-compose.yml` (api, db, backup, caddy), `Caddyfile` (HTTPS), `backup.sh` (günlük `pg_dump`, 14 gün). |
| `docs/` | KVKK, canlıya geçiş, metinler ve diller, tasarım dökümü, web açık konular, ekran görüntüleri. |
| `gradle/` | `libs.versions.toml` (sürüm kataloğu) ve wrapper. |

Önemli sürümler (`gradle/libs.versions.toml`, `web/package.json`): Kotlin 2.2.0, Compose Multiplatform 1.8.2,
Ktor 3.2.3, Exposed 0.61.0, Flyway 11.10.0, gömülü PostgreSQL 16, Next.js 16.5.1, React 19.

---

## 4. Mimari

```mermaid
flowchart LR
    subgraph Istemciler["İstemciler"]
        APP["Mobil / masaüstü uygulama<br/>(composeApp, iosApp)"]
        BR["Tarayıcı"]
    end

    subgraph WEB["web/ (Next.js)"]
        SES["/session/*<br/>giriş, kayıt, şifre, çıkış"]
        BFF["/bff/api/* vekili<br/>httpOnly çerez → Bearer"]
    end

    subgraph SRV["server/ (Ktor 3)"]
        ROUTE["ApiRouting<br/>oturum → rol → izin → modül → KVKK"]
        FEAT["features/*"]
        ADP["Adaptörler<br/>ObjectStorage · Mailer · PushSender"]
    end

    DB[("PostgreSQL<br/>yerel: gömülü · canlı: dış")]
    OBJ[("Nesne depolama<br/>yerel disk · S3 / Cloudflare R2")]
    EXT["Resend (e-posta)<br/>FCM (anlık bildirim)"]

    APP -- "Authorization: Bearer JWT" --> ROUTE
    BR --> SES
    BR --> BFF
    SES --> ROUTE
    BFF --> ROUTE
    ROUTE --> FEAT
    FEAT --> DB
    FEAT --> ADP
    ADP --> OBJ
    ADP --> EXT
    APP -. "süreli imzalı link<br/>PUT / GET" .-> OBJ
    BR -. "süreli imzalı link<br/>PUT / GET" .-> OBJ
```

### Parçalar

- **Mobil ve masaüstü uygulama** Ktor API'yi doğrudan çağırır: `Authorization: Bearer <token>`. Token cihazda güvenli
  depoda durur (Android Keystore, iOS Keychain).
- **Web**, tarayıcıyı API'ye doğrudan göndermez (BFF deseni, `web/src/server/*`):
  - `/session/login`, `/session/redeem`, `/session/password`, `/session/logout` ve `/session/platform/*` Ktor'dan aldığı
    JWT'yi **httpOnly** çereze yazar (`kres_session`, `kres_platform_session`); token tarayıcıya hiç verilmez.
  - `/bff/api/*` vekili çerezi `Authorization` başlığına çevirip Ktor'a iletir. Değiştirici isteklerde kaynak (Origin)
    denetlenir (CSRF). Platform çerezi yalnızca `/api/platform/...` isteklerine gider.
  - Ktor adresi `API_BASE_URL` ile verilir (`web/.env.example`).
- **Oturum:** JWT + sunucudaki oturum satırı (`AuthSessions`). Her istekte oturumun iptal edilmediği denetlenir;
  çıkış, şifre değişikliği, personelin sistemden çıkarılması ya da kurumun askıya alınması oturumları hemen düşürür.
- **Veritabanı:** PostgreSQL. Yerelde gömülü PostgreSQL 16 (`server/.data/postgres`), canlıda dış veritabanı
  (`DATABASE_MODE=external`). Şema Flyway ile açılışta kurulur.
- **Nesne depolama** (`ObjectStorage`): yerelde disk (`LocalObjectStorage`, imzalı süreli linkler), canlıda S3 uyumlu
  depolama, ör. Cloudflare R2 (`S3ObjectStorage`, presigned URL). İstemciler dosyayı **doğrudan** depolamaya yükler ve
  oradan indirir; sunucu yalnızca süreli link üretir.
- **Adaptörler:** neye bağlanılacağına yalnızca ortam değişkenleri karar verir; kod her ortamda aynıdır.

  | Arayüz | Yerel | Canlı | Değişken |
  | --- | --- | --- | --- |
  | `ObjectStorage` | `LocalObjectStorage` | `S3ObjectStorage` | `STORAGE_DRIVER=local\|s3` |
  | `Mailer` | `LogMailer` (günlüğe) | `ResendMailer` | `MAIL_DRIVER=log\|resend` |
  | `PushSender` | `LogPushSender` (günlüğe) | `FcmPushSender`; iOS için isteğe bağlı `ApnsPushSender` | `PUSH_DRIVER=log\|fcm`, `APNS_*` |
  | `SmsSender` | `LogSmsSender` (günlüğe) | yok: SMS kapalı (sağlayıcı ücretli, canlıya geçişte) | `SMS_DRIVER=log\|none` |

- **Arka plan işi:** sunucu saatte bir yaşam döngüsünü denetler (deneme bitişi, uyarı e-postaları, zamanı gelen kalıcı silmeler).

### Sözleşme önce (contract-first)

Bütün HTTP API `shared/.../api/Api.kt` ve `PlatformApi.kt` içinde `Endpoint` DSL'i ile tanımlanır: yol, metot, istek
ve yanıt tipi, etiket, roller, izin, modül, KVKK ve yaşam döngüsü kuralı. Bu tek tanımdan:

1. **Sunucu rotaları:** `handle(Api.x) { ... }`; `ApiRouting` her istekte sırayla oturumu, rolü, izni, modülü ve KVKK
   onayını denetler. İşleyicisi yazılmamış bir uç nokta varsa sunucu **açılmaz** (`verifyComplete`).
2. **Kotlin istemcisi:** `composeApp` aynı `Api.*` nesnelerini çağırır; URL elle yazılmaz.
3. **OpenAPI:** sunucu `/openapi.json` adresinde yayınlar; `./gradlew :server:exportOpenApi` dosyayı `api/openapi.json`
   olarak yazar. Erişim kuralları makine okunur alanlardadır (`x-realm`, `x-kres-roles`, `x-kres-permission`,
   `x-kres-feature`, `x-kres-platform-roles`).
4. **Web tipleri:** `web/` içinde `npm run api:generate`, `api/openapi.json` dosyasından tipleri, erişim tablosunu ve
   enum etiketlerini üretir.

---

## 5. API özeti

Kaynak ve güncel liste: **OpenAPI şeması**. Sunucu çalışırken `http://localhost:8080/openapi.json`, depoda
[`api/openapi.json`](api/openapi.json) (kurallar: [api/README.md](api/README.md)).

> Yeni modüllerin uç noktaları ekleniyor; bu tablolar özet niteliğindedir. **Esas olan OpenAPI şemasıdır.**

Bütün yollar `/api` ile başlar. Kurum uç noktaları kurum oturumu, `/api/platform/...` uç noktaları platform oturumu ister;
biri diğerinde `401` alır. Kapalı modül `403`, eksik KVKK onayı `403 consent_required` döner.

### Oturum

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| POST | `/auth/login` | E-posta ve şifreyle giriş |
| GET | `/auth/invites/{code}` | Davet kodunun hangi çocuğa ait olduğu |
| POST | `/auth/invites/redeem` | Veli davet koduyla hesap açar |
| GET | `/auth/password-tokens/{token}` | Şifre linkinin kime ait olduğu |
| POST | `/auth/password-tokens/complete` | Linkle yeni şifre; eski oturumlar kapanır |
| POST | `/auth/logout` | Oturumu sunucuda kapatır |
| GET | `/me` | Kullanıcı, kurum, izinler, açık modüller, gruplar, çocuklar |
| POST | `/me/devices` | Anlık bildirim için cihaz kaydı |
| GET | `/organizations/{organizationId}/branding` | Giriş ekranı için kurum markası |
| GET | `/brand/{slug}` | Kurum markası, kısa adla |
| GET | `/meta` | Enum etiketleri, yükleme kuralları, bildirim türleri |
| POST | `/organization/export` | Kurumun bütün verisi tek ZIP (yönetici; kapatıldıktan sonra 30 gün de çalışır) |

### Metinler

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/texts/languages` | Etkin diller ve paket sürümleri |
| GET | `/texts/{locale}?since=N` | Dil paketi (yalnızca değişenler) |

### KVKK

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/legal/documents` | Yürürlükteki metinler ve kullanıcının kararı |
| POST | `/legal/decisions` | Onayla ya da açık rızayı reddet |
| POST | `/legal/documents` | Yeni sürüm yayınla (`SETTINGS`) |

### Kurum, kayıt ve davet

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/organization/settings` | Kurum bilgisi ve modüller (`SETTINGS`) |
| PUT | `/organization/features` | Paketteki modülleri aç / kapat (`SETTINGS`) |
| GET | `/groups` | Erişilebilen sınıflar |
| GET | `/groups/{groupId}/participants` | Sınıftaki çocuklar |
| GET | `/participants/{participantId}` | Çocuk ayrıntısı ve velileri |
| POST | `/participants` | Yeni çocuk kaydı (`ENROLLMENT`) |
| PUT | `/participants/{participantId}` | Kaydı güncelle / arşivle (`ENROLLMENT`) |
| POST | `/invites` | Veli davet kodu üret (`ENROLLMENT`) |
| GET | `/participants/{participantId}/invites` | Çocuğun davet kodları (`ENROLLMENT`) |
| GET | `/participants/{participantId}/today` | Çocuğun günü tek ekranda |
| DELETE | `/participants/{participantId}` | Çocuk kaydını sil (müdür; 30 gün geri alınabilir, sonra kalıcı silinir) |
| GET | `/participants/deleted` | Silinen ve hâlâ geri alınabilen kayıtlar (müdür) |
| POST | `/participants/{participantId}/restore` | Silinen kaydı geri al (müdür) |
| GET | `/audit` | İşlem kaydı: ödeme, yoklama, ilaç, çocuk kaydı (müdür) |
| PUT | `/organization/health-scope` | "Öğretmen sağlık verisini yalnız kendi sınıfında görsün" ayarı (müdür) |

### Personel

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/staff` | Personel, izinleri, sınıfları |
| POST | `/staff` | Personel hesabı aç; şifre linki döner |
| PUT | `/staff/{userId}` | Rol, paket, öğretmenin sınıfı |
| POST | `/staff/{userId}/password-reset` | Şifre sıfırlama linki |
| POST | `/staff/{userId}/deactivate` | Sistemden çıkar (oturumlar düşer) |
| POST | `/staff/{userId}/reactivate` | Geri aç |
| PUT | `/staff/{userId}/modules` | Kişiye özel modül aç / kapat (yalnız muhasebe ve servis) |
| GET | `/staff/access-log` | Yetki değişiklik kaydı |

Hepsi `STAFF` izni ister.

### Yoklama

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/groups/{groupId}/attendance` | Sınıfın günlük yoklaması |
| PUT | `/groups/{groupId}/attendance` | Toplu yoklama kaydı |
| POST | `/participants/{participantId}/absence` | Veli: bugün gelmiyor |
| POST | `/sync/attendance` | Çevrimdışı yoklama kuyruğu (işlem başına sonuç: uygulandı, kısmen, tekrar, reddedildi) |

### Günlük rapor

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/groups/{groupId}/daily-reports` | Sınıfın raporları |
| PUT | `/groups/{groupId}/daily-reports` | Toplu giriş: varsayılan + istisnalar |
| GET | `/participants/{participantId}/daily-reports` | Çocuğun rapor geçmişi |

### İlaç

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/participants/{participantId}/medications` | İlaç talimatları |
| POST | `/participants/{participantId}/medications` | Veli talimat girer (sağlık rızası gerekir) |
| PUT | `/medications/{medicationId}` | Veli düzeltir / erken bitirir |
| POST | `/medications/{medicationId}/cancel` | Gerekçeyle iptal (silinmez; dozlarla birlikte geçmişte kalır) |
| GET | `/groups/{groupId}/medication-doses` | Sınıfın o günkü ilaçları |
| POST | `/medications/{medicationId}/doses` | "Verildi" işaretle; veliye bildirim |

### Aşı

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/participants/{participantId}/vaccinations` | Aşı kayıtları ve plan |
| POST | `/participants/{participantId}/vaccinations` | Aşı ekle (sağlık rızası gerekir) |
| PUT | `/vaccinations/{vaccinationId}` | Düzelt |
| DELETE | `/vaccinations/{vaccinationId}` | Sil |

### Medya

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| POST | `/media/uploads` | Yükleme için süreli link al |
| POST | `/media/{mediaId}/complete` | Yükleme bitti; velilere bildirim |
| DELETE | `/media/{mediaId}` | Fotoğraf / videoyu ve dosyayı sil |
| GET | `/media` | Medya akışı |
| POST | `/media/{mediaId}/thumbnail` | Video küçük resmi için yükleme linki |

### Görseller

Hepsi aynı akış: yükleme linki al → dosyayı linke yükle → `POST /uploads/{uploadId}/complete`. JPEG, PNG, WebP; en fazla 5 MB.
Görsel değişince eskisi depolamadan silinir.

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| POST / DELETE | `/me/photo` | Kendi profil fotoğrafı |
| POST / DELETE | `/participants/{participantId}/photo` | Çocuk fotoğrafı (veli kendi çocuğu; personel fotoğraf izniyle) |
| POST / PUT / DELETE | `/events/{eventId}/cover` | Kapak yükle / hazır setten seç / kaldır |
| POST | `/uploads/{uploadId}/complete` | Yüklemeyi tamamla; hedefe bağla |

### Duyuru, etkinlik, anket

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / POST | `/announcements` | Duyurular / duyuru yayınla |
| PUT / DELETE | `/announcements/{announcementId}` | Düzelt / sil |
| GET / POST | `/events` | Etkinlik takvimi / etkinlik oluştur |
| PUT / DELETE | `/events/{eventId}` | Düzelt / sil |
| GET | `/events/{eventId}/consents` | İzin formu durumu |
| POST | `/events/{eventId}/consents` | Veli izin verir / vermez |
| GET / POST | `/polls` | Anketler / anket oluştur (`kind`: SINGLE, MULTIPLE, TEXT; `allowComment`) |
| DELETE | `/polls/{pollId}` | Anketi sil |
| POST | `/polls/{pollId}/votes` | Veli yanıtlar: seçenekler ve / veya yorum (yazılı ankette yanıtın kendisi) |
| GET / POST | `/bulletins` | Bültenler (veliye yalnızca yayındakiler) / taslak |
| GET / PUT / DELETE | `/bulletins/{bulletinId}` | Bülten / düzelt / sil |
| POST | `/bulletins/{bulletinId}/publish` | Yayınla, velilere bildir |
| GET / POST | `/documents` | Belgeler / kayıt aç + süreli yükleme linki |
| POST | `/documents/{documentId}/complete` | Yükleme bitti: yayınla, bildir |
| GET | `/documents/{documentId}/download` | Süreli indirme linki |
| DELETE | `/documents/{documentId}` | Belgeyi ve dosyayı sil |
| GET / POST | `/approvals` | Onay formları / gönder |
| DELETE | `/approvals/{approvalId}` | Sil |
| GET / POST | `/approvals/{approvalId}/responses` | Çocuk başına durum (personel) / veli yanıtı |

### Yemek listesi

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/menus?month=YYYY-AA` | Aylık yemek listesi |
| PUT | `/menus` | Listeyi kaydet (`MENU`) |

### Teslim zinciri

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/groups/{groupId}/handovers` | Sınıfın teslim kayıtları |
| GET | `/participants/{participantId}/handovers` | Çocuğun teslim zinciri |
| POST | `/participants/{participantId}/handovers` | Okula ulaştı / veliye teslim |
| DELETE | `/handovers/{handoverId}` | Bugünkü yanlış kaydı geri al |

### Sağlık kartı, teslim alacak kişiler, uyku

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / PUT | `/participants/{participantId}/health-card` | Sağlık kartı (sağlık rızası gerekir) |
| GET / POST | `/participants/{participantId}/pickup-people` | Teslim alabilecek kişiler / yetkili kişi ekle |
| PUT / DELETE | `/pickup-people/{pickupPersonId}` | Yetkili kişiyi düzelt / listeden çıkar |
| GET | `/groups/{groupId}/sleep` | Sınıfın o günkü uyku kayıtları |
| POST | `/groups/{groupId}/sleep/start`, `/sleep/end` | Toplu uyudu / uyandı |
| PUT / DELETE | `/sleep/{sleepId}` | Uyku kaydını düzelt / sil |
| GET | `/participants/{participantId}/sleep` | Çocuğun uyku geçmişi |

### Ön kayıt

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/public/{slug}/pre-registration` | Başvuru formu bilgisi ve aydınlatma metni (oturumsuz) |
| POST | `/public/{slug}/pre-registration` | Başvuru (oturumsuz, hassas istek sınırı) |
| GET | `/pre-registrations` | Başvurular (kayıt bilgisi açık olanlar) |
| POST | `/pre-registrations/{id}/approve`, `/reject` | Onay (kayıt + davet) / ret (yalnızca müdür) |

### Servis rotaları

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/transport/routes` | Rotalar (servis yalnızca kendi rotalarını görür) |
| POST | `/transport/routes` | Rota oluştur: görevli ve duraklar (müdür) |
| PUT | `/transport/routes/{routeId}` | Rotayı yenile (müdür) |
| DELETE | `/transport/routes/{routeId}` | Rotayı sil (müdür) |
| GET | `/transport/routes/{routeId}/day` | Rotanın günü: duraklar, yoklama durumu, teslim zinciri |

### Mesajlaşma

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / POST | `/threads` | Konuşmalar / konuşma aç |
| GET | `/threads/{threadId}/messages` | Mesajlar (okundu işaretlenir) |
| POST | `/threads/{threadId}/messages` | Mesaj gönder |

### Aidat

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / POST | `/fees/periods` | Dönemler / tek seferlik dönem aç (ör. kayıt ücreti; bütün aktif çocuklara yazılır) |
| GET | `/fees/plans` | Aktif çocukların aylık planları |
| PUT / DELETE | `/participants/{participantId}/fee-plan` | Aylık tutar ve ödeme günü (1-28) / planı kaldır |
| GET | `/fees/months/{YYYY-AA}` | Ayın muhasebe özeti (beklenen, tahsil, kalan, yönteme göre tahsilat) |
| POST | `/fees/months/{YYYY-AA}/generate` | Ayı oluştur: planı süren çocuklara borç yaz (tekrar çağrılabilir) |
| GET | `/fees/charges` | Borçlar (ödemeleri, ödenen ve kalan tutarla) |
| POST | `/fees/charges/{chargeId}/payments` | Ödeme kaydet: tutar, tarih, yöntem, not (kısmi olur) |
| POST | `/fees/payments/{paymentId}/cancel` | Yanlış girilen ödemeyi gerekçeyle iptal et (silinmez) |
| POST | `/fees/charges/{chargeId}/payment` | *Eski:* ödendi / ödenmedi işareti (kalanı tek ödeme yazar) |
| GET | `/fees/templates` | Hatırlatma şablonları |
| POST | `/fees/reminders` | Toplu ya da kişiye özel hatırlatma |
| GET | `/participants/{participantId}/fees` | Veli: kendi çocuğunun aidatı |

Veli dışındakiler `FEES` izni ister. Durum ayrıca saklanmaz, ödemelerden hesaplanır: ödenen ≥ tutar → Ödendi,
değilse son ödeme günü geçtiyse Gecikti, geçmediyse Bekliyor.

### Gelişim ve raporlar

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / PUT | `/participants/{participantId}/development` | Değerlendirmeler / kaydet (aynı gün yeniden kaydedilirse yenilenir) |
| DELETE | `/development/{assessmentId}` | Değerlendirmeyi sil |
| GET | `/reports/attendance?from&to&groupId` | Devam raporu (`REPORTS`) |
| GET | `/reports/fees?from&to` | Aidat raporu, aylar `YYYY-AA` (`FEES`) |
| GET | `/reports/development?from&to&groupId` | Gelişim raporu (müdür, öğretmen) |

### Bildirim

Yalnızca veli: personel bu uçlarda 403 alır (kurum tarafının bildirim alanı yok).

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET | `/notifications?before&limit&category&unread` | Uygulama içi bildirimler (sayfalı) |
| GET | `/notifications/summary` | Okunmamış sayısı, kategorilere göre |
| POST | `/notifications/read` | Okundu işaretle |
| DELETE | `/notifications/{notificationId}` | Bildirimi sil |
| POST | `/notifications/clear` | Okunmuşları sil |
| GET / PUT | `/me/notification-preferences` | Kategori başına anlık bildirim tercihi |

### Mesaj oluşturucu

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| GET / POST | `/message-templates` | Şablonlar / ekle (`category`: GENERAL, FEE) |
| PUT / DELETE | `/message-templates/{templateId}` | Düzelt / sil |
| GET | `/compose/options` | Yer tutucular ve açık kanallar |
| POST | `/compose/preview` | Kişiye özel metinler, SMS sayısı, tanınmayan yer tutucular |
| POST | `/compose/send` | Gönder (toplu istek sınırı); her gönderim kayda geçer |

### Platform Yönetimi (`/api/platform/...`)

| Metot | Yol | Ne yapar |
| --- | --- | --- |
| POST | `/platform/auth/login`, `/platform/auth/logout` | Platform girişi / çıkışı |
| GET | `/platform/me` | Oturumdaki platform kullanıcısı |
| GET / POST | `/platform/organizations` | Kurumlar (durum, kullanım) / kurum aç |
| GET / PUT | `/platform/organizations/{organizationId}` | Ayrıntı / durum, paket, tarihler |
| POST | `/platform/organizations/{organizationId}/close` | Kapat (30 gün sonra silinir) |
| POST | `/platform/organizations/{organizationId}/reopen` | Bekleme süresinde geri aç |
| POST | `/platform/organizations/{organizationId}/delete` | Beklemeden kalıcı sil |
| GET | `/platform/deletions` | Silme kayıtları |
| PUT | `/platform/organizations/{organizationId}/features` | Kuruma özel modül |
| POST | `/platform/organizations/{organizationId}/notes` | İç not |
| GET / PUT | `/platform/organizations/{organizationId}/branding` | Marka |
| PUT | `/platform/organizations/{organizationId}/logo` | Logo |
| GET / POST | `/platform/languages` | Diller / dil ekle |
| PUT | `/platform/languages/{locale}` | Dili düzenle, aç / kapat |
| GET / PUT | `/platform/texts/{locale}` | Metinler / değiştir ve yayınla |
| POST | `/platform/organizations/{organizationId}/admins` | Kurum yöneticisi aç (şifre linki yalnızca onun e-postasına gider) |
| GET | `/platform/organizations/{organizationId}/staff` | Kurum personeli (çocuk verisi yok) |
| POST | `/platform/organizations/{organizationId}/staff/{userId}/deactivate` · `/reactivate` | Personeli çıkar / geri aç |
| PUT | `/platform/organizations/{organizationId}/staff/{userId}/access` | Rol ve izin değiştir |
| GET | `/platform/organizations/{organizationId}/staff-log` | Personel yetki kaydı |
| POST | `/platform/organizations/{organizationId}/password-resets` | Personelin şifre linkini kendi e-postasına gönder (veli hariç; link yanıtta dönmez) |
| GET / POST | `/platform/plans` | Paketler / paket oluştur |
| PUT | `/platform/plans/{planId}` | Paketi güncelle |
| GET | `/platform/organizations/{organizationId}/message-recipients` | Mesaj yazılabilecek kurum yöneticileri (ad, e-posta) |
| GET / POST | `/platform/threads` | Kurum yöneticileriyle konuşmalar / seçilen yöneticilere mesaj (her yöneticiye ayrı konuşma, anlık bildirim) |
| GET / POST | `/platform/threads/{threadId}/messages` | Konuşma geçmişi (okundu işaretler) / cevap yaz |
| GET | `/platform/payments` | Ödeme dönemleri (aylık kurumda her ay, yıllıkta her yıl; deneme bitince başlar) |
| POST | `/platform/payments/{paymentId}/status` | Ödendi / ödenmedi işaretle |
| GET | `/platform/audit` | Değişiklik kaydı |

Sunucuda ayrıca `GET /health` (veritabanına ulaşılamıyorsa `503`) ve `GET /openapi.json` vardır.

---

## 6. Yerelde kurulum ve çalıştırma

### Gerekenler

| Araç | Sürüm | Ne için |
| --- | --- | --- |
| JDK | 17 | Sunucu ve uygulama (Gradle wrapper depoda) |
| Node.js | 20.9+ | Web |
| Android SDK | | Android derlemesi (sunucu için gerekmez: `-Pkres.jvmOnly=true`) |
| Xcode (Mac) | | iOS |

Docker ya da kurulu PostgreSQL **gerekmez**.

### Sunucu

```powershell
.\gradlew.bat :server:run          # macOS/Linux: ./gradlew :server:run
```

İlk açılışta:

- Gömülü bir **PostgreSQL 16** `server/.data/postgres` altında başlar (port 54329).
- Flyway şemayı kurar.
- `SEED_DEMO_DATA` yerelde varsayılan olarak açıktır: boş veritabanına demo kreş yüklenir
  ("Papatya Çocuk Evi", 3 sınıf, son iki haftanın yoklaması, raporlar, fotoğraflar, aidatlar, mesajlar) ve denemedeki
  ikinci bir kurum ("Lale Anaokulu").

Sunucu `http://localhost:8080` adresinde açılır; `/health` ve `/openapi.json` ile kontrol et.
Sıfırdan başlamak için sunucuyu durdurup `server/.data` klasörünü sil.

### Demo hesapları

Hepsinin şifresi: `Kres2026!` (`server/.../seed/DemoData.kt`).

| E-posta | Rol | Ne görmek için |
| --- | --- | --- |
| `veli@papatya.test` | Veli | İki çocuklu veli: günlük akış, fotoğraflar, gecikmiş aidat |
| `veli2@papatya.test` | Veli | KVKK onayı bekleyen veli: onay ekranı |
| `elif@papatya.test` | Öğretmen | Papatyalar sınıfı: yoklama, toplu rapor, fotoğraf izni olmayan çocuk |
| `burak@papatya.test`, `zeynep@papatya.test` | Öğretmen | Gelincikler ve Laleler sınıfları |
| `mudur@papatya.test` | Yönetici | Her şey: modüller, KVKK metinleri, aidat, personel |
| `muhasebe@papatya.test` | Personel + `FEES` | Yalnızca aidat ekranları |
| `servis@papatya.test` | Servis | Teslim zinciri (sağlık, rapor, fotoğraf, veli telefonu görünmez) |
| `mudur@lale.test` | Yönetici, ikinci kurum | Denemedeki kurum |
| `platform@kres.test` | Platform yöneticisi | Kurumlar, paketler, ödemeler, değişiklik kaydı |
| `destek@kres.test` | Platform destek | Kurum açma, yönetici hesabı, şifre linki |
| `finans@kres.test` | Platform finans | Ödemeler, ücretlendirme dönemi, abonelik tarihleri |

> **Demo verisi yalnızca yereldir.** `server/.../seed/` altında durur, göç dosyalarında değildir. Canlıda
> (`APP_ENV=production`) `SEED_DEMO_DATA=true` ile sunucu açılmaz. Uygulamadaki sahte (fake) depolar yalnızca test
> kaynak kümesindedir; uygulama paketine girmez.

### Web

```powershell
cd web
npm install
npm run dev
```

`http://localhost:3000` adresinde açılır; Platform Yönetimi `http://localhost:3000/platform`. Geliştirmede ayar
gerekmez (Ktor adresi varsayılan `http://localhost:8080`); gerekirse `web/.env.example` → `.env.local`.

### Masaüstü, Android, iOS

```powershell
.\gradlew.bat :composeApp:run              # masaüstü
.\gradlew.bat :composeApp:installDebug     # Android; emülatörde: adb reverse tcp:8080 tcp:8080
```

iOS: `iosApp/iosApp.xcodeproj` dosyasını Xcode'da aç, simülatörde çalıştır. Sunucu adresi ve marka Gradle
özellikleriyle verilir (`-Pkres.apiBaseUrl=...`, `-Pkres.brandOrganizationId=...`); canlı paketler `https` olmayan adresle
derlenmez. Ayrıntı: [composeApp/README.md](composeApp/README.md).

### Testler

```powershell
.\gradlew.bat :server:test               # sunucu (gömülü PostgreSQL ile uçtan uca)
.\gradlew.bat :composeApp:desktopTest    # uygulama ortak testleri (masaüstü JVM)
cd web; npm test                         # web birim testleri (Vitest)
npm run typecheck                        # tsc --noEmit
npm run lint                             # ESLint
```

### Sık kullanılan komutlar

```powershell
.\gradlew.bat :server:exportOpenApi      # api/openapi.json dosyasını yeniden üret
cd web; npm run api:generate             # web tiplerini OpenAPI'den yeniden üret
.\gradlew.bat :server:buildFatJar        # canlı için tek jar
# Canlıda ilk platform hesabı (şifre ortam değişkeninden):
$env:PLATFORM_USER_PASSWORD='...'; .\gradlew.bat :server:createPlatformUser --args="ad@firma.com 'Ad Soyad' ADMIN"
```

### CI (`.github/workflows`)

PR'larda zorunlu kontroller `tests.yml` iş akışındadır: Kotlin (shared, Android dahil uygulama derlemesi, masaüstü testleri,
sunucu testleri) ve Web (tip, lint, Vitest); sunucu imajı da ilgili yollar değişince derlenir. Apple derlemesi PR'larda
**çalışmaz**: yalnızca main'e push'ta, her gece bir kez ve elle çalışır; main'de düşerse düzeltmesi önceliklidir.

| İş akışı | Ne zaman | Ne yapar |
| --- | --- | --- |
| `tests.yml` (Testler) | main'e açılan PR'larda | Kotlin: shared, uygulama (Android ve masaüstü), sunucu testleri; Web: tip, lint, Vitest |
| `apple.yml` (Apple, macOS) | main'e push'ta (`composeApp/`, `shared/`, `iosApp/`, `gradle/`, `*.gradle.kts` değişince), her gece 01:17 UTC, elle | Masaüstü testleri, macOS `.app`, iOS simülatör testleri ve derlemesi, demo sunucuyla ekran görüntüleri |
| `server-image.yml` (Sunucu imajı, Linux) | `server/`, `shared/`, `gradle/`, `*.gradle.kts`, `deploy/` değişince | Docker imajını Android SDK / Xcode olmadan derler; eksik canlı ayarla sunucunun açılmadığını denetler |


---

## 7. KVKK ve veri

Ayrıntılı belge: [docs/kvkk.md](docs/kvkk.md). Aydınlatma ve açık rıza metinleri ayrıca hazırlanıyor:
[docs/kvkk/metinler.md](docs/kvkk/metinler.md) (şimdilik yer tutucu).

### Hangi veri tutulur

| Kategori | Örnekler |
| --- | --- |
| Hesap | Ad, e-posta, rol, izinler, şifre özeti, oturumlar, cihaz bildirim token'ı |
| Veli iletişim | Ad, yakınlık, telefon |
| Çocuk kimlik | Ad, sınıf, doğum tarihi, fotoğraf |
| Sağlık (özel nitelikli) | İlaç talimatları ve verilen dozlar, aşılar, alerji, çocuk notu |
| Günlük bakım | Yoklama, günlük rapor, teslim zinciri |
| Medya | Fotoğraf ve videolar, çocuk etiketleri |
| İletişim | Mesajlar, duyurular, etkinlik izinleri, anket oyları, bildirimler |
| Mali | Aidat dönemleri, borçlar, ödeme durumu |
| KVKK kayıtları | Kim, hangi metin sürümüne, ne zaman onay / ret verdi (silinmez) |
| Denetim | Personel yetki kaydı, platform değişiklik kaydı, silme kayıtları (kişisel veri içermez) |

### Kim neyi görür

Kural tek yerdedir: `shared/.../model/AccessRules.kt`; asıl denetim sunucudadır, uygulama ve web yalnızca ekranları gizler.

| Veri | Veli (kendi çocuğu) | Öğretmen | Yönetici | Servis | Diğer personel | Platform |
| --- | --- | --- | --- | --- | --- | --- |
| Ad, fotoğraf, sınıf | ✓ | ✓ | ✓ | ✓ | ✓ (kayıt / aidat işi) | — |
| Sağlık (ilaç, aşı, alerji, not) | ✓ | ✓ | ✓ | — | — | — |
| Günlük rapor, çocuğun günü | ✓ | ✓ | ✓ | — | — | — |
| Fotoğraf / video | ✓ (etiketli) | ✓ | ✓ | — | — | — |
| Teslim zinciri | ✓ | ✓ | ✓ | ✓ | — | — |
| Velinin adı | ✓ | ✓ | ✓ | ✓ (teslim için) | ✓ (`ENROLLMENT`) | — |
| Velinin telefonu | — (başka velininki) | ✓ | ✓ | — | ✓ (`ENROLLMENT`) | — |
| Mesajlar | ✓ | ✓ | ✓ | — | — | — |
| Aidat | ✓ (kendi) | — | ✓ | — | ✓ (`FEES`) | — |
| Kurum kullanım sayıları | — | — | — | — | — | ✓ (yalnızca sayı) |

### Onay modeli

- **Aydınlatma metni** (`PRIVACY_NOTICE`): herkes; yalnızca "Okudum, anladım". Onaylanmadan uygulama açılmaz
  (oturum, bildirim ve KVKK dışındaki istekler `403 consent_required`).
- **Açık rıza** (`EXPLICIT_CONSENT`): veli verir ya da vermez; amaç sunucuda denetlenir:
  - `MEDIA`: çocuk fotoğraf / videoya etiketlenebilir mi? En az bir veli onaylamış, hiçbiri reddetmemiş olmalı.
  - `HEALTH`: ilaç ve aşı girilmeden önce denetlenir; yoksa `409 health_consent_missing`.
- Metinler sürümlüdür; yeni sürüm yayınlanınca herkesten yeniden karar istenir. Her karar ayrı satır olarak saklanır.

### Saklama, silme ve dışa aktarma

```
Deneme ──(süre biter)──▶ Pasif ◀──(elle)──▶ Aktif
   └──────(kapatma)──────────────────────────┴──▶ Kapatıldı ──(30 gün)──▶ kalıcı silme
```

- **Kapatma:** herkesin oturumu düşer; 30 gün boyunca yalnızca kurum yöneticisi girip **verileri ZIP olarak indirebilir**
  (`POST /api/organization/export`: kayıtlar JSON, medya dosya olarak; şifre özetleri, oturumlar, davet kodları hariç).
  Bu sürede kurum geri açılabilir.
- **Kalıcı silme:** 30 gün dolunca sistem kurumun bütün kayıtlarını ve depolamadaki dosyalarını siler (silmeden 3 gün
  önce uyarı). Platform yöneticisi beklemeden de silebilir (kurum adını yazarak onaylar). Platformun ödeme takibi
  kayıtları ve değişiklik kaydı kalır.
- **Yedekler** 14 gün tutulur (`deploy/backup.sh`); silinen veri en geç bu sürede yedeklerden de çıkar.
- Personel sistemden çıkarılınca hesap pasife alınır, kayıt silinmez.

---

## 8. Canlıya alma: yapılacaklar

Henüz canlıya çıkılmadı, ücretli hesap açılmadı. Adım adım rehber: [docs/canliya-gecis.md](docs/canliya-gecis.md).
Ortam değişkenleri: [`server/.env.example`](server/.env.example), [`web/.env.example`](web/.env.example).
`APP_ENV=production` iken eksik ya da güvensiz bir ayar varsa sunucu açılmaz ve eksiği listeler.

- [ ] **Alan adı**: web (ör. `ornek-kres.com.tr`) ve API (ör. `api.ornek-kres.com.tr`), DNS kayıtları
- [ ] **Sunucu / barındırma**: API için Docker çalıştıran bir sunucu (`deploy/docker-compose.yml` + Caddy ile HTTPS) ve Next.js web için barındırma
- [ ] **Yönetilen PostgreSQL** (14+): `DATABASE_MODE=external`, `DATABASE_URL`, kullanıcı, şifre
- [ ] **Nesne depolama**: Cloudflare R2 (ya da S3) kovası, kovaya özel API token'ı, kovada CORS kuralı: `STORAGE_DRIVER=s3`, `S3_*`
- [ ] **SMS** (isteğe bağlı): bir SMS sağlayıcısında hesap ve onaylı gönderici başlığı; `SmsSender` uygulaması ve `SMS_DRIVER` seçeneği eklenir
- [ ] **E-posta**: Resend hesabı, gönderen alan adının doğrulanması (SPF, DKIM): `MAIL_DRIVER=resend`, `MAIL_FROM`, `RESEND_API_KEY`
- [ ] **Anlık bildirim**: Firebase projesi (FCM) ve servis hesabı JSON'u (`PUSH_DRIVER=fcm`, `FCM_CREDENTIALS_FILE`); iOS'u doğrudan APNs'e göndermek için Apple Developer'da APNs anahtarı (`APNS_KEY_FILE`, `APNS_KEY_ID`, `APNS_TEAM_ID`, `APNS_TOPIC`); uygulamaya Firebase SDK'sının ve cihaz kaydının eklenmesi
- [ ] **Apple Developer** hesabı ve App Store kaydı
- [ ] **Google Play** geliştirici hesabı ve mağaza kaydı
- [ ] **Canlı ortam değişkenleri**: `APP_ENV=production`, `PUBLIC_BASE_URL`, `WEB_BASE_URL`, `CORS_ORIGINS`, güçlü `JWT_SECRET`, `SEED_DEMO_DATA=false`; web'de `API_BASE_URL`
- [ ] **`RATE_LIMIT_TRUSTED_PROXIES`**: istek sınırı geldiğinde web BFF'nin adresini güvenilir vekil olarak tanıt (yoksa bütün web kullanıcıları tek IP'den geliyor görünür)
- [ ] **İlk platform hesabı**: `:server:createPlatformUser` ile
- [ ] **Yedekler**: günlük `pg_dump` (14 gün) aynı diskte; başka bir yere kopyalama ve geri yükleme denemesi
- [ ] **İzleme**: `/health` için dışarıdan izleme, günlük toplama, hata uyarıları
- [ ] **KVKK metinleri**: hukuki onaylı aydınlatma ve açık rıza metinleri ([docs/kvkk/metinler.md](docs/kvkk/metinler.md))

---

## 9. Belgeler

- [API sözleşmesi ve istemci kuralları](api/README.md)
- [KVKK: aydınlatma, açık rıza, rol matrisi, silme](docs/kvkk.md)
- [KVKK metinleri (yer tutucu)](docs/kvkk/metinler.md)
- [Canlıya geçiş: PostgreSQL, Cloudflare R2, FCM, Resend](docs/canliya-gecis.md)
- [Metinler, diller ve marka](docs/metinler-ve-diller.md)
- [Arayüz tasarım dökümü](docs/tasarim-dokumu.md)
- [Web: açık konular](docs/web-acik-konular.md)
- [Ekran görüntüleri](docs/screenshots/README.md) · ["Kreş ekranları" artifact'i](https://claude.ai/artifact/C3xXmmbvG6BcpNjxJs27Rs)
- [Uygulama (composeApp)](composeApp/README.md) · [Web](web/README.md)
