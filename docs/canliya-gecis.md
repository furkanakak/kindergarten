# Canlıya geçiş

Uygulama yerelde ve canlıda **aynı kodla** çalışır. Aradaki tüm farklar ortam değişkenlerindedir
(`server/.env.example`). `APP_ENV=production` iken sunucu açılışta ayarları denetler: gömülü
veritabanı, yerel disk, demo verisi ya da zayıf `JWT_SECRET` ile canlıya çıkılamaz. Bir ayar
eksikse sunucu açılmaz ve neyin eksik olduğunu listeler.

## Yerel ile canlı arasındaki farklar

| Konu | Yerel (varsayılan) | Canlı | Değişken |
| --- | --- | --- | --- |
| Veritabanı | Gömülü PostgreSQL 16, veri `server/.data/postgres` | Yönetilen ya da kendi PostgreSQL'in | `DATABASE_MODE`, `DATABASE_URL` |
| Medya | Disk (`server/.data/storage`), imzalı süreli linkler | Cloudflare R2 (S3 uyumlu), süreli linkler | `STORAGE_DRIVER=s3`, `S3_*` |
| Anlık bildirim | Günlüğe yazılır; uygulama içi kutu çalışır | Firebase Cloud Messaging | `PUSH_DRIVER=fcm`, `FCM_CREDENTIALS_FILE` |
| E-posta | Günlüğe yazılır (yalnızca alan adı ve konu) | Resend (ücretsiz katman yeterli) | `MAIL_DRIVER=resend`, `MAIL_FROM`, `RESEND_API_KEY` |
| Demo verisi | Boş veritabanına bir kez yüklenir | Kapalı (açılamaz) | `SEED_DEMO_DATA` |
| Şema | Flyway, açılışta | Flyway, açılışta (aynı dosyalar) | — |
| İstek sınırı vekili | Boş (doğrudan bağlantı) | Web ara katmanının (Next.js) adresi zorunlu; önündeki katman gerçek istemci adresini `X-Forwarded-For`'a eklemeli. Boşsa bütün ziyaretçiler tek adres sayılır ve giriş ile iletişim formu sınırı herkesi birlikte kilitler | `RATE_LIMIT_TRUSTED_PROXIES` |

Demo verisi göç dosyalarında değil, `server/.../seed/` altındadır; canlı veritabanına hiçbir koşulda yazılmaz.

## Adımlar

### 1. Veritabanı
1. PostgreSQL 14 ya da üstü bir veritabanı aç (ör. Neon, Supabase Postgres, Hetzner'de kendi sunucun).
2. `DATABASE_URL=jdbc:postgresql://<sunucu>:5432/<veritabanı>`, kullanıcı ve şifreyi ver.
3. Sunucu ilk açılışta tabloları kendisi kurar (Flyway).
4. Günlük otomatik yedeği ilk günden aç (yönetilen veritabanında sağlayıcının yedeği; kendi sunucunda `deploy/` içindeki `backup` servisi).

### 2. Cloudflare R2
1. Cloudflare panelinde **R2 → Create bucket**: ad ör. `kres-medya`. Herkese açık erişimi **açma**.
2. **R2 → Manage R2 API Tokens → Create API token**: izin *Object Read & Write*, yalnızca bu kova.
   Çıkan *Access Key ID* ve *Secret Access Key* değerlerini `S3_ACCESS_KEY_ID` ve `S3_SECRET_ACCESS_KEY` olarak ver.
3. `S3_ENDPOINT=https://<hesap-id>.r2.cloudflarestorage.com`, `S3_REGION=auto`, `S3_BUCKET=kres-medya`.
4. Kovanın **CORS** ayarına web sitesinin adresini ekle (web paneli tarayıcıdan doğrudan yükler):
   ```json
   [{ "AllowedOrigins": ["https://ornek-kres.com.tr"], "AllowedMethods": ["GET", "PUT"], "AllowedHeaders": ["Content-Type"], "MaxAgeSeconds": 3600 }]
   ```
5. Yereldeki demo görsellerini taşımana gerek yok: canlıda demo verisi yoktur.

### 3. Firebase Cloud Messaging
1. Firebase'de proje aç, Android ve iOS uygulamalarını ekle.
2. **Project settings → Service accounts → Generate new private key** ile JSON indir.
   Dosyayı sunucuda gizli bir yere koy ve yolunu `FCM_CREDENTIALS_FILE` ile ver. Dosyayı repoya koyma.
3. iOS için Apple Developer hesabında APNs anahtarı oluşturup Firebase'e yükle.
4. **Uygulama tarafı:** sunucu ve `POST /api/me/devices` hazır; uygulama token'ı `PlatformDependencies.pushTokens`
   (`composeApp/.../data/push/PushRegistration.kt`) üzerinden alır ve her girişte kaydeder. Bugün bu parça boş, yani
   uygulama bildirimsiz çalışır. Firebase projesi açılınca:
   - Android: `google-services.json` dosyasını `composeApp/` altına koy, Gradle'a `com.google.gms.google-services`
     eklentisini ve `firebase-messaging` bağımlılığını ekle, `MainActivity` içinde
     `pushTokens = PushTokenSource { PushToken(FirebaseMessaging.getInstance().token.await(), "android") }` ver,
     Android 13+ için bildirim iznini iste.
   - iOS: Xcode'da Push Notifications yeteneğini aç, Firebase iOS SDK'sını ekle, `MainViewController` içinde
     `Messaging.messaging().token` değerini aynı şekilde ver.

### 3a. E-posta (Resend)
Şifre linkleri, deneme bitiş uyarıları, kurum kapanış ve silme bildirimleri e-postayla gider. Gönderim
`server/.../notify/Mail.kt` içindeki `Mailer` arayüzünün arkasındadır; başka bir servise geçmek için yeni bir
sınıf yazıp `createServices` içinde seçmek yeter.
1. resend.com'da hesap aç (ücretsiz katman: ayda 3.000, günde 100 e-posta).
2. **Domains → Add domain** ile gönderen alan adını ekle, verdiği DNS kayıtlarını (SPF, DKIM) alan adına gir.
3. **API Keys → Create API key** (izin: *Sending access*). Değeri `RESEND_API_KEY` olarak ver.
4. `MAIL_DRIVER=resend`, `MAIL_FROM="Kreş <bildirim@alan-adın>"`. Ayar eksikse sunucu açılmaz.
5. E-posta gönderilemezse işlem durmaz; hata günlüğe yazılır. Şifre linki her durumda onu üreten kişiye de döner.

### 4. Sunucuyu çalıştır
Önerilen yol tek sunucuda Docker (`deploy/`): API, PostgreSQL, HTTPS (Caddy) ve günlük yedek birlikte gelir.
```bash
cd deploy
cp ../server/.env.example .env         # doldur (DATABASE_USER, DATABASE_PASSWORD, JWT_SECRET, S3_*, adresler)
mkdir -p secrets && cp <indirilen-firebase.json> secrets/firebase-service-account.json
# Caddyfile'daki alan adını değiştir, DNS'te bu sunucuyu göster
docker compose up -d --build
curl https://api.<alan-adın>/health    # {"status":"ok"}; veritabanına ulaşılamıyorsa 503
```
- İmaj (`server/Dockerfile`) Android SDK ve Xcode olmadan derlenir (`-Pkres.jvmOnly=true`), root olmayan kullanıcıyla
  çalışır ve içinde hiçbir sır yoktur. `Sunucu imajı` iş akışı her PR'da imajı Linux'ta derleyip doğrular.
- Docker kullanılmayacaksa: `./gradlew -Pkres.jvmOnly=true :server:buildFatJar` → `java -jar server/build/libs/kres-server.jar`,
  önüne HTTPS sağlayan bir ters vekil. `PUBLIC_BASE_URL` o adres olmalı.
- **Yedek:** `backup` servisi günde bir `pg_dump` alır, 14 günü tutar (`deploy/backup.sh`). Yedekler aynı diskte durur;
  `deploy/backups` klasörünü başka bir yere (ör. ayrı bir R2 kovası) kopyalayan bir iş ekle ve geri yüklemeyi dene.
- **Günlük:** Şifre linki token'ı ve davet kodu adreste taşındığı için günlüğe `***` olarak yazılır.

### 5. İstemciler
- **Web:** Next.js sunucusunda `API_BASE_URL` sunucu adresi olur (tarayıcı API'ye doğrudan değil, web'in BFF'si üzerinden gider;
  bkz. `web/README.md`). Sunucuda `WEB_BASE_URL` ve `CORS_ORIGINS` web adresini göstermeli.
- **Mobil ve masaüstü:** API adresi derlemede `-Pkres.apiBaseUrl=https://...` ile verilir; yerel adresle canlı paket
  üretilemez (bkz. `composeApp/README.md`).

### 6. Platform Yönetimi ve kurum açılışı
Canlıda demo kurum ve demo platform hesabı yoktur.

1. İlk platform yöneticisi sunucunun veritabanı ayarlarıyla komut satırından açılır (uygulamadan açılamaz):
   `PLATFORM_USER_PASSWORD='...' ./gradlew :server:createPlatformUser --args="ad@firma.com 'Ad Soyad' ADMIN"`
2. Platform Yönetimi'nde (web, `/platform`) önce paketler, sonra kurum açılır. Kurum açılınca kurum yöneticisi için
   tek kullanımlık şifre linki yalnızca yöneticinin e-postasına gider; platform ekibi linki görmez (KVKK: platform
   kurum yöneticisinin hesabını devralamaz). Bu yüzden canlıda e-posta servisi (MAIL_DRIVER=resend) ayarlı olmalı;
   e-posta ulaşmazsa destek ekibi Kurum detayından yeniden gönderir.
3. Kurum yöneticisi şifresini belirler, Kurum Paneli'nden sınıfları, personeli ve KVKK metinlerini ekler.
   KVKK metinleri yayınlanmadan veliler fotoğraf ve sağlık rızası veremez; fotoğraf etiketlenemez, ilaç ve aşı girilemez
   (bkz. `docs/kvkk.md`).

### 7. Birden çok sunucu
Giriş deneme sınırı (hesap başına 15 dakikada 10 hatalı deneme) sayaçlarını sunucunun belleğinde tutar. Tek sunucuda
yeterlidir; yatay ölçeklemede `AttemptStore` paylaşımlı bir depoyla (Redis ya da Postgres) değiştirilmelidir,
yoksa sınır sunucu sayısıyla çarpılır.
