# Web uygulaması (Next.js)

Veli ve kurum (yönetici, öğretmen, personel, servis) için tek web uygulaması. Kim neyi görür sorusunu
rol, izin ve kurumun açtığı modüller belirler; kurallar sunucu sözleşmesinden üretilir.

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
`npm run api:generate` iki dosya üretir; ikisi de elle düzenlenmez:

- `src/api/schema.ts`: istek/yanıt tipleri ve enum değerleri (`openapi-typescript`). API istemcisi
  (`openapi-fetch`) yolları, parametreleri ve gövdeleri bu tiplerden denetler.
- `src/api/access.generated.ts`: her uç noktanın rol / izin / modül kuralı. Ktor bunları uç nokta açıklamasına
  yazar ("Roller: ADMIN, TEACHER · Modül: ATTENDANCE"); üretici tanımadığı bir şey görürse hata verir.

Sözleşme değişince `npm run api:generate` çalıştır; enum'a yeni değer geldiyse `src/lib/labels.ts` derlenmez ve eksik görünür.

## Mimari

```
Tarayıcı ──► Next.js ──/bff/api/*──► Ktor API (API_BASE_URL)
                │ /session/login|redeem|logout
                └─ httpOnly oturum çerezi (token JavaScript'e hiç verilmez)
Tarayıcı ──PUT (süreli imzalı link)──► S3 / R2 / yerel depolama
```

- **Oturum (BFF):** Ktor'un verdiği JWT `kres_session` httpOnly çerezinde durur. `src/app/bff/[...path]` vekili
  çerezi `Authorization` başlığına çevirir. Değiştirici isteklerde kaynak (Origin) denetlenir. `src/proxy.ts`
  yalnızca yönlendirir (çerez yoksa giriş).
- **Erişim:** `src/lib/access.ts` → `can(viewer, "PUT /api/groups/{groupId}/attendance")`. Menü (`src/lib/navigation.ts`),
  düğmeler ve sayfalar hep bunu kullanır. Gizlemek kolaylıktır; yetkiyi sunucu denetler.
- **Veli ve personel aynı adreste:** `/aidat`, `/ilaclar`, `/galeri` veliye kendi çocuğunun ekranını, personele yönetim ekranını gösterir.
- **KVKK:** `GET /api/me` `consentRequired: true` derse çerçeve diğer ekranlar yerine onay ekranını açar
  (`src/features/legal`). Kullanıcı kararlarını `/kvkk` ekranından sonradan değiştirebilir. Yönetici yeni metin sürümünü
  "Kurum ayarları" ekranından yayınlar.
- **White label:** Tema tek değişkenle (`--brand`) çalışır ve kurumun `BrandingDto` rengi, adı ve logosuyla dolar.
  Kuruma özel derlemede `NEXT_PUBLIC_ORGANIZATION_ID` verilir; giriş ekranı da o kurumun markasıyla açılır.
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
| `src/app/(public)` | Giriş ve davetle hesap açma |
| `src/app/(app)` | Oturum açılmış ekranlar (ince sayfa dosyaları) |
| `src/app/bff`, `src/app/session`, `src/server` | Sunucu tarafı: vekil, oturum çerezi, ayarlar |
| `src/features/*` | Ekranlar, özellik başına bir klasör |
| `src/components` | Çerçeve, seçiciler, arayüz parçaları |
| `src/lib` | API istemcisi, erişim, biçimlendirme, etiketler, medya adaptörleri |

## Canlıya geçiş

- `API_BASE_URL` zorunludur (yoksa ilk istekte açık bir hata verir). Çerez canlıda `Secure` gönderilir; site HTTPS olmalı.
- Sunucuda `WEB_BASE_URL` (davet bağlantıları) ve `CORS_ORIGINS` (doğrudan yükleme) web adresini göstermeli.

## Açık konular

Sözleşmede eksik görülenler ve bu sürümde bilerek yapılmayanlar: [docs/web-acik-konular.md](../docs/web-acik-konular.md).
