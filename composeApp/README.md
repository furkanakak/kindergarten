# composeApp — Kreş uygulaması (Android, iOS, masaüstü)

Veli, öğretmen, yönetici, muhasebe ve servis personeli **aynı uygulamayı** kullanır. Kimin hangi ekranı
göreceğini sunucudan gelen rol, izin ve kurumun açtığı modüller belirler; uygulamada rol adına göre `if` yoktur.

## Çalıştırma

Önce sunucuyu başlat (kök dizinde): `.\gradlew.bat :server:run`. Uygulama varsayılan olarak `http://localhost:8080` adresine bağlanır.

### Masaüstü (Windows, macOS, Linux)

```powershell
.\gradlew.bat :composeApp:run
```

### Android

```powershell
.\gradlew.bat :composeApp:installDebug
```

Emülatörde `localhost` emülatörün kendisidir. Sunucuya ulaşmak ve sunucunun `localhost` ile imzaladığı
fotoğraf adreslerini açabilmek için portu yönlendir:

```powershell
adb reverse tcp:8080 tcp:8080
```

Yalnızca APK üretmek için: `.\gradlew.bat :composeApp:assembleDebug` (çıktı `composeApp/build/outputs/apk/debug/`).

### iOS (Mac gerekir)

`iosApp/iosApp.xcodeproj` dosyasını Xcode ile aç, `iosApp` hedefini bir simülatörde çalıştır. Xcode derleme
sırasında `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode` komutuyla Kotlin kodunu framework olarak
derler. Gerçek cihaz için `iosApp/Configuration/Config.xcconfig` içine `TEAM_ID` yaz.

> Bu proje Windows'ta hazırlandı; iOS kodu (`iosMain`) ve Xcode projesi henüz bir Mac'te derlenmedi.

### Testler

```powershell
.\gradlew.bat :composeApp:desktopTest
```

Testler `commonTest` altındadır ve masaüstü JVM'inde koşar. Sahte (fake) depolar yalnızca test kaynak
kümesindedir; uygulama paketine hiçbir zaman girmez.

## Derleme ayarları ve white label

Sunucu adresi ve marka kodda yazılı değildir; Gradle özellikleriyle verilir ve derleme sırasında
`BuildEnvironment.kt` olarak üretilir (`composeApp/build.gradle.kts › generateBuildEnvironment`).

| Özellik | Varsayılan | Anlamı |
| --- | --- | --- |
| `kres.apiBaseUrl` | `http://localhost:8080` | API sunucusu |
| `kres.brandOrganizationId` | boş | Doluysa giriş ekranı o kurumun adı ve rengiyle açılır (kuruma özel uygulama) |
| `kres.appName` | `Kreş` | Giriş ekranında ve pencere başlığında görünen ad |

```powershell
.\gradlew.bat :composeApp:assembleRelease -Pkres.apiBaseUrl=https://api.ornek.com
```

Canlı paketler (`*Release`, `packageDistribution*`, `packageMsi/Dmg/Deb`) `https` olmayan adresle
**derlenmez**; Android'de şifresiz HTTP yalnızca debug derlemede açıktır. Kuruma özel uygulama için ayrıca
Android `applicationId`, uygulama adı/ikonu ve iOS `Config.xcconfig` değiştirilir.

## Mimari (okuma sırası önerisi)

```
commonMain/kotlin/app/kres/app/
├── config/AppConfig.kt          Derleme anında gelen ayarlar
├── data/
│   ├── network/ApiClient.kt     shared/Api.kt sözleşmesini çağıran tek HTTP istemcisi (URL elle yazılmaz)
│   ├── storage/TokenStore.kt    Oturum anahtarı deposu arayüzü (platformlar ayrı uygular)
│   └── repository/              Ekranların kullandığı arayüzler + Remote* uygulamaları
├── session/
│   ├── SessionManager.kt        Açılış → giriş → KVKK onayı → ana ekran durum makinesi
│   └── Access.kt                "Bu kullanıcı bu ekranı görebilir mi?" — uç noktanın rol/izin/modül kuralından türetilir
├── AppContainer.kt              Elle bağımlılık enjeksiyonu: her şey burada bir kez kurulur
├── App.kt                       Kök composable: oturum durumuna göre giriş, onay ya da ana kabuk
└── ui/                          Ekranlar. Her ekran: Screen (çizim) + ViewModel (durum, StateFlow)
```

Platforma özel kod yalnızca üç yerde: HTTP motoru, güvenli anahtar deposu ve video oynatıcı / medya seçici.

| | Android | Masaüstü | iOS |
| --- | --- | --- | --- |
| HTTP | OkHttp | Java HttpClient | Darwin |
| Oturum anahtarı | Android Keystore ile şifreli | `java.util.prefs` (şifresiz) | Keychain |
| Video | Media3 ExoPlayer | JavaFX MediaPlayer | AVPlayerViewController |
| Medya seçici | Photo Picker | Dosya penceresi | PHPicker |

Depolama, ağ ve veri katmanı arayüz arkasındadır: başka bir sunucu, önbellek ya da yerel veritabanı eklemek
için ilgili `*Repository` arayüzünün yeni bir uygulamasını yazıp `AppContainer` içinde değiştirmek yeterlidir.

## v1 ekranları

| Özellik | Kim görür | Nerede |
| --- | --- | --- |
| Yoklama, yemek/uyku raporu, ilaç verme, servis/teslim | Öğretmen, yönetici, servis (izne göre) | Sınıf sekmesi |
| Çocuğun günü (yoklama, yemek, teslim, menü, son fotoğraflar) | Veli | Bugün sekmesi |
| Duyurular, etkinlik fotoğraf ve videoları (uygulama içi oynatıcı) | Herkes; paylaşma izne bağlı | Akış |
| Etkinlik takvimi + veli izni, aylık yemek listesi | Herkes; düzenleme izne bağlı | Takvim |
| Anketler, bildirimler, ilaç talimatları | Rolüne göre | Daha |
| Aidat (veli: kendi borcu; personel: `FEES` izniyle dönem/tahsilat yönetimi) | Veli, `FEES` izni olan personel | Daha / Aidat sekmesi |
| KVKK aydınlatma ve açık rıza (girişte zorunlu, sonra ayarlardan değiştirilebilir) | Herkes | Açılışta, Daha › KVKK |

Kurumun kapattığı modül, sunucunun `enabledFeatures` listesinde olmadığı için menüde hiç görünmez.

## Açık konular

- **Aşı takibi yok:** API sözleşmesinde aşı için uç nokta ya da model bulunmuyor. Uygulamada ilaç talimatları
  ve ilaç verme kaydı var; aşı ekranı sözleşmeye eklendiğinde yapılmalı. Sunucu değiştirilmedi.
- **Çıkış sunucuya bildirilmiyor:** sözleşmede oturum kapatma / token iptal uç noktası yok; çıkışta anahtar
  yalnızca cihazdan silinir.
- **Video önizleme görseli yok:** sunucu videolar için küçük resim üretmiyor; ızgarada video simgesi gösteriliyor.
- **Yükleme belleğe alınıyor:** dosya tek parça gönderiliyor (sunucu sınırı 200 MB); parçalı/devam ettirilebilir
  yükleme sözleşmede yok.
- **Medya adresleri `PUBLIC_BASE_URL` ile imzalanıyor:** yerelde `localhost` olduğu için Android emülatörde
  `adb reverse` gerekir; gerçek cihazda sunucunun ağdaki adresi `PUBLIC_BASE_URL` olarak verilmelidir.
- **Biçim desteği:** sunucu HEIC, MOV ve WebM kabul ediyor; masaüstündeki JavaFX bunları oynatamaz/gösteremez,
  bazı Android cihazlarda da HEIC/WebM desteği yoktur. Sunucuda dönüştürme ya da istemcide yükleme öncesi
  dönüştürme gerekir.
- **Masaüstü oturum anahtarı şifresiz** (`java.util.prefs`). İşletim sistemi anahtar zinciri (Windows Credential
  Manager, macOS Keychain) için ek kütüphane gerekiyor.
- **Anlık bildirim (FCM) kurulmadı:** `registerDevice` uç noktası hazır; `google-services.json` ve APNs anahtarı
  gerektiği için istemci tarafı eklenmedi. Bildirimler şimdilik uygulama içi listeden okunuyor.
- **Davet bağlantıları:** davet kodu giriş ekranından elle giriliyor; derin bağlantı (deep link) eklenmedi.
- **Mesajlaşma** sözleşmede var ama v1 kapsamında değildi; yapılmadı.
- **iOS** kodu ve Xcode projesi bir Mac'te derlenip denenmedi.
