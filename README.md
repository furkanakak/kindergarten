# Kreş uygulaması

Kreş ve anaokulları için veli, öğretmen ve yönetici uygulaması. Veli ve personel aynı uygulamayı kullanır;
kimin neyi göreceğini rol, izin ve kurumun açtığı modüller belirler.

| Klasör | İçerik | Durum |
| --- | --- | --- |
| `shared/` | Ortak modeller, API sözleşmesi (`Api.kt`), izin kuralları. Kotlin Multiplatform | ilk sürüm |
| `server/` | Ktor sunucusu: PostgreSQL + Flyway, S3 uyumlu medya, FCM bildirim, demo verisi | ilk sürüm |
| `api/` | Üretilmiş OpenAPI şeması (`openapi.json`) ve istemci kuralları | ilk sürüm |
| `composeApp/`, `iosApp/` | Compose Multiplatform uygulaması (Android, iOS, masaüstü). Bkz. [composeApp/README.md](composeApp/README.md) | ilk sürüm (iOS denenmedi) |
| `web/` | Next.js + TypeScript + Tailwind yönetim ve veli paneli | ayrı branch |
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
| `servis@papatya.test` | Servis | Teslim zinciri |

Demo verisi yalnızca yerelde yüklenir. Canlıda `SEED_DEMO_DATA` açılamaz (bkz. `docs/canliya-gecis.md`).

## Sık kullanılan komutlar

```powershell
.\gradlew.bat :server:run              # sunucuyu çalıştır
.\gradlew.bat :server:test             # testler
.\gradlew.bat :server:exportOpenApi    # api/openapi.json dosyasını yeniden üret
.\gradlew.bat :server:buildFatJar      # canlı için tek jar
.\gradlew.bat :composeApp:run          # masaüstü uygulaması
.\gradlew.bat :composeApp:desktopTest  # uygulama testleri
```

## Belgeler

- [API sözleşmesi ve istemci kuralları](api/README.md)
- [KVKK: aydınlatma ve açık rıza](docs/kvkk.md)
- [Canlıya geçiş: PostgreSQL, Cloudflare R2, FCM](docs/canliya-gecis.md)
- Sunucu ortam değişkenleri: [`server/.env.example`](server/.env.example)
