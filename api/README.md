# API sözleşmesi

`openapi.json` sunucunun gerçek API'sini anlatır. Bu dosya **elle düzenlenmez**; `shared` modülündeki
`Api.kt` (uç noktalar) ve `Models.kt` / `Platform.kt` (modeller) dosyalarından üretilir:

```powershell
.\gradlew.bat :server:exportOpenApi
```

Sunucu çalışırken aynı şema `http://localhost:8080/openapi.json` adresinden de alınır.

## Kim nasıl kullanır

- **Compose Multiplatform uygulaması** şemayı kullanmaz. `:shared` modülüne doğrudan bağımlıdır ve
  aynı Kotlin modellerini ve `Api.*` uç nokta tanımlarını kullanır (yol, metot, istek ve yanıt tipi tek yerden gelir).
- **Web (Next.js)** tiplerini ve uç nokta erişim tablosunu bu dosyadan üretir: `web/` içinde `npm run api:generate` (bkz. [web/README.md](../web/README.md)).

## Kurallar (istemciler için)

- Kimlik doğrulama: `POST /api/auth/login` ya da `POST /api/auth/invites/redeem` (önce `GET /api/auth/invites/{code}` ile önizleme) bir `token` döner. Sonraki isteklere `Authorization: Bearer <token>` eklenir.
- Açılışta `GET /api/me` çağrılır. Yanıttaki `user.role`, `user.permissions`, `enabledFeatures` ve `consentRequired`
  hangi ekranların gösterileceğini belirler. Gizlenen bir ekran yalnızca kolaylıktır; asıl yetki denetimi sunucudadır.
- `consentRequired: true` ise önce `GET /api/legal/documents` gösterilir, kararlar `POST /api/legal/decisions` ile gönderilir.
  Bu yapılmadan diğer uç noktalar `403 consent_required` döner.
- Hatalar her zaman `ErrorResponse` biçimindedir: `{ "code": "...", "message": "..." }`. `message` Türkçedir ve kullanıcıya gösterilebilir.
  Bilinen kodlar: `unauthorized`, `forbidden`, `not_found`, `bad_request`, `conflict`, `feature_disabled`,
  `consent_required`, `media_consent_missing`, `upload_missing`, `invite_used`, `invite_expired`, `email_taken`, `poll_closed`.
- Para tutarları kuruş cinsinden tam sayıdır (`amountKurus`). Tarihler `YYYY-MM-DD`, anlar ISO-8601 UTC'dir.
- Medya yüklemesi üç adımlıdır: `POST /api/media/uploads` bir bilet döner → dosya `uploadUrl` adresine biletteki
  `method` ve `headers` ile doğrudan gönderilir → `POST /api/media/{id}/complete` çağrılır. Görsel linkleri süreli ve imzalıdır, saklanmaz.

## Değişiklik politikası

Sözleşme ilk sürümde kabul edildi. Bundan sonra **geriye uyumlu** değişir: yeni alanlar isteğe bağlı ya da varsayılan değerli eklenir,
alan silinmez ve adı değiştirilmez. Kırıcı bir değişiklik gerekirse önce bu dosyada duyurulur.
