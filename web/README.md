# Web uygulaması (Next.js)

Üç yüzün web'i:

- **Veli Uygulaması** ve **Kurum Paneli** (yönetici, öğretmen, personel, servis): aynı uygulama, `/` altında. Kim neyi görür
  sorusunu rol, izin ve kurumun açtığı modüller belirler; kurallar sunucu sözleşmesinden üretilir.
- **Platform Yönetimi** (bizim ekip): `/platform` altında, ayrı giriş (`/platform/giris`) ve ayrı oturum çerezi. Kurumlar,
  paketler, kullanım, destek, duyurular, ödeme takibi, değişiklik kaydı. Çocuk ve veli verisi görünmez.

## Çalıştırma

Gerekenler: Node.js 20.9+ ve çalışan sunucu (`.\gradlew.bat :server:run`, kök README'ye bak).

```powershell
cd web
npm install
npm run dev
```

Uygulama `http://localhost:3000` adresinde açılır. Demo hesapları kök README'de (şifre `Kres2026!`).
Sunucu yereldeyken CORS için `http://localhost:3000` adresine zaten izin verir (fotoğraf yükleme doğrudan depolamaya gider).

Ayarlar için `.env.example` dosyasını `.env.local` olarak kopyala. Geliştirmede ayar gerekmez.

| Komut | Ne yapar |
| --- | --- |
| `npm run dev` | Geliştirme sunucusu |
| `npm run build` / `npm start` | Canlı derleme ve çalıştırma |
| `npm run api:generate` | Sözleşmeden tipleri ve erişim tablosunu yeniden üretir |
| `npm test` | Birim testleri (Vitest) |
| `npm run lint` / `npm run typecheck` | ESLint / TypeScript |

## Sözleşme ve üretilen kod

Sunucunun sözleşmesi `../api/openapi.json` dosyasıdır (Ktor `:server:exportOpenApi` ile üretir).
`npm run api:generate` üç dosya üretir; hiçbiri elle düzenlenmez:

- `src/api/schema.ts`: istek/yanıt tipleri ve enum değerleri (`openapi-typescript`). API istemcisi
  (`openapi-fetch`) yolları, parametreleri ve gövdeleri bu tiplerden denetler.
- `src/api/access.generated.ts`: her uç noktanın alanı (kurum / platform) ve rol / izin / modül / platform rolü kuralı.
  Ktor bunları makine okunur alanlara yazar (`x-realm`, `x-kres-roles`, `x-kres-permission`, `x-kres-feature`,
  `x-kres-platform-roles`); üretici bilinmeyen bir değer görürse hata verir.
- `src/api/labels.generated.ts`: enum'ların Türkçe etiketleri (`x-enum-labels`, kaynağı Kotlin enum'larının `title` alanı).
  `src/lib/labels.ts` yalnızca bunlara kısa ad verir; istemcide kopya metin yoktur.

Sözleşme değişince `npm run api:generate` çalıştır.

## Mimari

```
Tarayıcı ──► Next.js ──/bff/api/*──► Ktor API (API_BASE_URL)
                │ /session/login|redeem|password|logout, /session/platform/login|logout
                └─ httpOnly oturum çerezleri: kres_session (kurum), kres_platform_session (platform)
Tarayıcı ──PUT (süreli imzalı link)──► S3 / R2 / yerel depolama
```

- **Oturum (BFF):** Ktor'un verdiği JWT httpOnly çerezde durur. `src/app/bff/[...path]` vekili çerezi `Authorization`
  başlığına çevirir: `/api/platform/...` için platform çerezini, geri kalan için kurum çerezini (biri diğerine hiç gönderilmez).
  Değiştirici isteklerde kaynak (Origin) denetlenir. Çıkışta oturum Ktor'da da kapatılır; Ktor 401 ya da
  `organization_suspended` dönerse çerez silinir. `src/proxy.ts` yalnızca yönlendirir (çerez yoksa ilgili giriş).
- **Şifre linkleri:** `/sifre/{token}` yeni personel hesabının ilk şifresi ve şifre sıfırlama içindir. Linki kurum yöneticisi
  (`/personel`) ya da platform destek ekibi üretir; e-posta altyapısı olmadığı için elle iletilir.
- **Erişim:** `src/lib/access.ts` → `can(viewer, "PUT /api/groups/{groupId}/attendance")`. Menü (`src/lib/navigation.ts`),
  düğmeler ve sayfalar hep bunu kullanır. Gizlemek kolaylıktır; yetkiyi sunucu denetler.
- **Veli ve personel aynı adreste:** `/aidat`, `/ilaclar`, `/galeri` veliye kendi çocuğunun ekranını, personele yönetim ekranını gösterir.
- **KVKK:** `GET /api/me` `consentRequired: true` derse çerçeve diğer ekranlar yerine onay ekranını açar
  (`src/features/legal`). Kullanıcı kararlarını `/kvkk` ekranından sonradan değiştirebilir. Yönetici yeni metin sürümünü
  "Kurum ayarları" ekranından yayınlar.
- **White label:** Kurumun `BrandingDto` adı ve logosu gösterilir. Renk kuruma göre değişmez: tema her kurumda aynı
  sabit Şeker Bulut paletidir (`--brand`, globals.css). Kuruma özel derlemede `NEXT_PUBLIC_ORGANIZATION_ID` verilir; giriş ekranı da o kurumun markasıyla açılır.
- **Dış servisler adaptör arkasında:**
  - `src/lib/media/upload.ts`: `UploadTransport` (bugün: bilet adresine doğrudan PUT, ilerleme bilgisiyle).
  - `src/lib/media/video-player.tsx`: `VideoPlayer` (bugün: tarayıcının oynatıcısı; HLS ya da başka oynatıcıya geçişte yalnızca bu dosya değişir).
  - Depolama ve bildirim sağlayıcısı sunucudadır; web onları bilmez.
- **Sahte veri yok:** Web'de mock ya da örnek veri bulunmaz; demo verisi yalnızca yerel sunucudan gelir ve canlıda sunucu onu açmaz.
- **Oturum alanı tarayıcıda çizilir:** `(app)` düzeni `use(browser())` ile yalnızca tarayıcıda çizilir (oturum httpOnly çerezde,
  kullanıcı bilgisi BFF'den gelir). Bu yüzden bu sayfalar `instant = false` ile Next.js'in anında gezinme doğrulaması dışındadır.

### Klasörler

| Yol | İçerik |
| --- | --- |
| `src/app/(public)` | Giriş, davetle hesap açma, şifre linki |
| `src/app/(app)` | Veli Uygulaması ve Kurum Paneli ekranları (ince sayfa dosyaları) |
| `src/app/platform` | Platform Yönetimi: `(public)/giris` ve `(panel)` ekranları |
| `src/app/bff`, `src/app/session`, `src/server` | Sunucu tarafı: vekil, oturum çerezi, ayarlar |
| `src/features/*` | Ekranlar, özellik başına bir klasör (`features/platform`: Platform Yönetimi) |
| `src/components` | Çerçeve, seçiciler, arayüz parçaları |
| `src/lib` | API istemcisi, erişim, biçimlendirme, etiketler, medya adaptörleri |

## Canlıya geçiş

- `API_BASE_URL` zorunludur (yoksa ilk istekte açık bir hata verir). Çerez canlıda `Secure` gönderilir; site HTTPS olmalı.
- Sunucuda `WEB_BASE_URL` (davet ve şifre linkleri) ve `CORS_ORIGINS` (doğrudan yükleme) web adresini göstermeli.
- Platform Yönetimi aynı web'de `/platform` altındadır. İstenirse ayrı bir alan adına alınabilir (ör. yalnızca şirket ağından
  erişilen bir adres); kuruma özel (white label) derlemede `/platform` yolu ters vekilde kapatılmalıdır.

## Açık konular

Sözleşmede eksik görülenler ve bu sürümde bilerek yapılmayanlar: [docs/web-acik-konular.md](../docs/web-acik-konular.md).

## Canlıda çalıştırma

`output: "standalone"` açık; `Dockerfile` küçük bir Node imajı üretir (root olmayan kullanıcı, imajda sır yok):

```bash
docker build -t kres-web --build-arg NEXT_PUBLIC_APP_NAME=Kreş .
docker run -p 3000:3000 -e API_BASE_URL=https://api.ornek-kres.com.tr kres-web
```

- `API_BASE_URL` çalışırken verilir; canlıda eksikse ilk istekte açık hata verir. Tarayıcı API'ye doğrudan gitmez (BFF).
- `NEXT_PUBLIC_*` değerleri derlemede gömülür; kuruma özel derlemede `--build-arg NEXT_PUBLIC_ORGANIZATION_ID=...`.
- Oturum çerezleri canlıda `Secure`; site HTTPS arkasında olmalı (sunucu reposundaki `deploy/Caddyfile`'a web alan adı eklenebilir).
- Sunucuda `WEB_BASE_URL` ve `CORS_ORIGINS` bu sitenin adresi olmalı.
