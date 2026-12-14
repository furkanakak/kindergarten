# Kreş uygulaması

Kreş ve anaokulları için üç yüzlü ürün:

- **Veli Uygulaması** (parent): velinin çocuğunun gününü, fotoğraflarını, aşı ve ilaçlarını, aidatını gördüğü uygulama.
- **Kurum Paneli** (institution): yönetici, öğretmen, personel ve servisin kullandığı panel. Veliyle aynı uygulamadır;
  kimin neyi göreceğini rol, izin ve kurumun açtığı modüller belirler.
- **Platform Yönetimi** (platform): bizim ekibin kurumları, paketleri, kullanımı, destek işlerini ve faturaları yönettiği panel.
  Çocuk verisine erişemez.

| Klasör | İçerik | Durum |
| --- | --- | --- |
| `shared/` | Ortak modeller, API sözleşmesi (`Api.kt`), izin kuralları. Kotlin Multiplatform | ilk sürüm |
| `server/` | Ktor sunucusu: PostgreSQL + Flyway, S3 uyumlu medya, FCM bildirim, demo verisi | ilk sürüm |
| `api/` | Üretilmiş OpenAPI şeması (`openapi.json`) ve istemci kuralları | ilk sürüm |
| `composeApp/`, `iosApp/` | Compose Multiplatform uygulaması (Android, iOS, masaüstü). Bkz. [composeApp/README.md](composeApp/README.md) | ilk sürüm (iOS ve macOS yalnızca CI'da denendi) |
| `web/` | Next.js + TypeScript + Tailwind veli ve kurum paneli (bkz. [web/README.md](web/README.md)) | ilk sürüm |
| `docs/` | KVKK, canlıya geçiş | |

## Yerelde çalıştırma

Gerekenler: JDK 17. Docker ya da kurulu PostgreSQL **gerekmez**.

```powershell
.\gradlew.bat :server:run
```

İlk açılışta:

- Gömülü bir PostgreSQL 16 `server/.data/postgres` altında başlar.
- Flyway şemayı kurar.
- Boş veritabanına demo kreş yüklenir: "Papatya Çocuk Evi", 3 sınıf, yaklaşık 42 çocuk, son iki haftanın yoklaması,
  raporlar ve fotoğraflar, aidatlar, mesajlar.

Sunucu `http://localhost:8080` adresinde açılır. Kontrol için `/health` ve `/openapi.json` adreslerini kullanabilirsin.
Sıfırdan başlamak için sunucuyu durdurup `server/.data` klasörünü sil.

### Demo hesapları (şifre: `Kres2026!`)

| E-posta | Rol | Ne görmek için |
| --- | --- | --- |
| `veli@papatya.test` | Veli | İki çocuklu veli: günlük akış, fotoğraflar, gecikmiş aidat |
| `veli2@papatya.test` | Veli | KVKK onayı bekleyen veli: onay ekranı |
| `elif@papatya.test` | Öğretmen | Papatyalar sınıfı: yoklama, toplu rapor, fotoğraf izni olmayan çocuk |
| `mudur@papatya.test` | Yönetici | Her şey: modüller, KVKK metinleri, aidat |
| `muhasebe@papatya.test` | Personel + aidat izni | Yalnızca aidat ekranları |
| `servis@papatya.test` | Servis | Teslim zinciri (sağlık, rapor, fotoğraf ve veli telefonu görünmez) |
| `mudur@lale.test` | Yönetici, ikinci kurum | Denemedeki kurum (Başlangıç paketi) |
| `platform@kres.test` | Platform yöneticisi | Platform Yönetimi: kurumlar, paketler, faturalar, değişiklik kaydı |
| `destek@kres.test` | Platform destek | Kurum açma, yönetici hesabı, şifre sıfırlama linki |
| `finans@kres.test` | Platform finans | Faturalar, abonelik tarihleri |

Demo verisi yalnızca yerelde yüklenir. Canlıda `SEED_DEMO_DATA` açılamaz (bkz. `docs/canliya-gecis.md`).

## Sık kullanılan komutlar

```powershell
.\gradlew.bat :server:run              # sunucuyu çalıştır
.\gradlew.bat :server:test             # testler
.\gradlew.bat :server:exportOpenApi    # api/openapi.json dosyasını yeniden üret
.\gradlew.bat :server:buildFatJar      # canlı için tek jar
.\gradlew.bat :server:createPlatformUser --args="ad@firma.com 'Ad Soyad' ADMIN"  # canlıda ilk platform hesabı (şifre: PLATFORM_USER_PASSWORD)
.\gradlew.bat :composeApp:run          # masaüstü uygulaması
.\gradlew.bat :composeApp:desktopTest  # uygulama testleri
```

## Belgeler

- [API sözleşmesi ve istemci kuralları](api/README.md)
- [KVKK: aydınlatma ve açık rıza](docs/kvkk.md)
- [Canlıya geçiş: PostgreSQL, Cloudflare R2, FCM](docs/canliya-gecis.md)
- Sunucu ortam değişkenleri: [`server/.env.example`](server/.env.example)
- [Metinler, diller ve marka (sunucudan yönetim)](docs/metinler-ve-diller.md)
- [Web: açık konular](docs/web-acik-konular.md)
- [Arayüz tasarım dökümü](docs/tasarim-dokumu.md)
