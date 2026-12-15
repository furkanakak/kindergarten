# API sözleşmesi

`openapi.json` sunucunun gerçek API'sini anlatır. Bu dosya **elle düzenlenmez**; `shared` modülündeki
`Api.kt` ve `PlatformApi.kt` (uç noktalar), `model/` altındaki dosyalar (modeller) ve `AccessRules.kt`
(rol kuralları) üzerinden üretilir:

```powershell
.\gradlew.bat :server:exportOpenApi
```

Sunucu çalışırken aynı şema `http://localhost:8080/openapi.json` adresinden de alınır.

## Kim nasıl kullanır

- **Compose Multiplatform uygulaması** şemayı kullanmaz. `:shared` modülüne doğrudan bağımlıdır ve
  aynı Kotlin modellerini ve `Api.*` uç nokta tanımlarını kullanır (yol, metot, istek ve yanıt tipi tek yerden gelir).
- **Web (Next.js)** tiplerini ve uç nokta erişim tablosunu bu dosyadan üretir: `web/` içinde `npm run api:generate` (bkz. [web/README.md](../web/README.md)).

## Üç yüz, iki oturum türü

| Yüz | Kim | Oturum | Uç noktalar |
| --- | --- | --- | --- |
| Veli Uygulaması (`parent`) | Veli | `POST /api/auth/login` | `/api/...` (rolü GUARDIAN) |
| Kurum Paneli (`institution`) | Yönetici, öğretmen, personel, servis | `POST /api/auth/login` | `/api/...` |
| Platform Yönetimi (`platform`) | Bizim ekip | `POST /api/platform/auth/login` | `/api/platform/...` |

Kurum oturumu platform uçlarında, platform oturumu kurum uçlarında `401` alır. Şemada her işlemin
`x-realm` alanı (`organization` / `platform`) vardır. Erişim kuralları makine okunur alanlardadır:
`x-kres-roles`, `x-kres-permission`, `x-kres-feature`, `x-kres-platform-roles` (alan yoksa kısıt yok).
Aynı bilgi insanlar için açıklamada da yazar; istemciler açıklamayı ayrıştırmamalıdır.

Rol kuralları (kim hangi veriyi görür) `shared/.../model/AccessRules.kt` dosyasında tek yerdedir. Özet: servis
görevlisi ve izinsiz personel çocuğun sağlık verisini (ilaç, aşı, alerji, not), günlük raporunu, fotoğraflarını ve
velinin telefonunu görmez; platform ekibi hiçbir çocuk verisini görmez.

## Kurallar (istemciler için)

- Kimlik doğrulama: `POST /api/auth/login` ya da `POST /api/auth/invites/redeem` (önce `GET /api/auth/invites/{code}` ile önizleme) bir `token` döner. Sonraki isteklere `Authorization: Bearer <token>` eklenir.
- Token sunucudaki bir oturuma bağlıdır. Çıkışta `POST /api/auth/logout` çağrılır; token o anda geçersiz olur.
  Şifre değişince, hesap kapatılınca ya da kurum askıya alınınca da oturumlar düşer: istemci `401` alınca giriş ekranına döner.
- Şifre belirleme / sıfırlama linki `.../sifre/{token}` biçimindedir: `GET /api/auth/password-tokens/{token}` kime ait olduğunu,
  `POST /api/auth/password-tokens/complete` yeni şifreyi kaydeder ve oturum açar. Linki kurum yöneticisi (personel için) ya da
  platform destek ekibi üretir; e-posta altyapısı yoktur, link elle iletilir.
- Sabitler sunucudan okunur, istemcide kopyalanmaz: `GET /api/meta` enum'ların Türkçe etiketlerini, yükleme kurallarını
  (izinli dosya türleri, en büyük boyut, açıklama uzunluğu), bildirim türlerini ve şifre uzunluğunu verir.
  Aynı etiketler şemada her enum'un `x-enum-labels` alanındadır.
- Bildirim `type` alanı `meta.notificationTypes` listesindeki değerlerden biridir; bilinmeyen tür genel bildirim olarak gösterilir.
- Açılışta `GET /api/me` çağrılır. Yanıttaki `user.role`, `user.permissions`, `enabledFeatures` ve `consentRequired`
  hangi ekranların gösterileceğini belirler. Gizlenen bir ekran yalnızca kolaylıktır; asıl yetki denetimi sunucudadır.
- `consentRequired: true` ise önce `GET /api/legal/documents` gösterilir, kararlar `POST /api/legal/decisions` ile gönderilir.
  Bu yapılmadan diğer uç noktalar `403 consent_required` döner.
- Hatalar her zaman `ErrorResponse` biçimindedir: `{ "code": "...", "message": "..." }`. `message` Türkçedir ve kullanıcıya gösterilebilir.
  Bilinen kodlar: `unauthorized`, `forbidden`, `not_found`, `bad_request`, `conflict`, `feature_disabled`,
  `consent_required`, `media_consent_missing`, `health_consent_missing`, `organization_suspended`, `upload_missing`,
  `invite_used`, `invite_expired`, `email_taken`, `poll_closed`, `token_used`, `token_expired`, `account_inactive`,
  `medication_has_doses`, `last_admin`, `self_demotion`, `plan_code_taken`, `invoice_number_taken`,
  `wrong_login_tab` (403: şifre doğru ama hesapta giriş sekmesine (`LoginRequest.audience`) uyan üyelik yok; mesaj
  doğru sekmeyi söyler), `past_day_locked` (409: yoklama, yemek, ilaç dozu ve teslim kayıtları yalnızca kendi gününde, kurumun saat diliminde
  gece yarısına kadar değişir), `future_day` (400: henüz gelmemiş gün için yoklama, yemek ya da doz).
- Para tutarları kuruş cinsinden tam sayıdır (`amountKurus`). Tarihler `YYYY-MM-DD`, anlar ISO-8601 UTC'dir.
- Medya yüklemesi üç adımlıdır: `POST /api/media/uploads` bir bilet döner → dosya `uploadUrl` adresine biletteki
  `method` ve `headers` ile doğrudan gönderilir → `POST /api/media/{id}/complete` çağrılır. Görsel linkleri süreli ve imzalıdır, saklanmaz.

## Değişiklik politikası

Sözleşme ilk sürümde kabul edildi. İkinci sürümde iki bilinçli kırıcı değişiklik yapıldı: (1) eski tokenlar oturum
kimliği taşımadığı için geçersizdir, herkes bir kez yeniden giriş yapar; (2) servis ve izinsiz personel KVKK gereği
fotoğraf, rapor, ilaç, aşı ve çocuğun günü uçlarından artık `403` alır. Bundan sonra **geriye uyumlu** değişir: yeni alanlar isteğe bağlı ya da varsayılan değerli eklenir,
alan silinmez ve adı değiştirilmez. Kırıcı bir değişiklik gerekirse önce bu dosyada duyurulur.
