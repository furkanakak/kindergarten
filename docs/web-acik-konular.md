# Web: açık konular

İlk sürümde sözleşmede görülen 11 eksiğin durumu ve kalan işler. Sunucu tarafı PR #1 (`feature/server-fixes`) ile geldi.

## Kapananlar (sözleşme v2)

- **Öğretmen ↔ veli mesajlaşma** (v1 planının 10. maddesi, ilk sürümde yanlışlıkla kapsam dışı sayılmıştı) → `/mesajlar`;
  personel çocuğun sayfasından veliye yazar, veli çocuğunu seçip öğretmenlere yazar. Açık konuşma 15 sn'de bir yenilenir.

1. **Aşı takibi** → `VACCINATION` modülü, aşı kaydı uçları. Web: veli için `/asilar`, öğretmen ve yönetici çocuk ayrıntısında görür.
2. **Muhasebe ve servis çocuk verisini okuyordu (KVKK)** → sunucuda rol kısıtı (`shared/.../AccessRules.kt`, testli).
   Web kuralları sözleşmeden ürettiği için ekranlar kendiliğinden gizlendi.
3. **Erişim kuralları serbest metindeydi** → `x-realm`, `x-kres-roles`, `x-kres-permission`, `x-kres-feature`, `x-kres-platform-roles`.
   Üretici artık açıklamayı ayrıştırmıyor.
4. **Enum başlıkları şemada yoktu** → `x-enum-labels`; `src/api/labels.generated.ts` üretiliyor, `labels.ts`'deki kopyalar kalktı.
5. **Çıkışta token iptal edilmiyordu** → `POST /api/auth/logout`; web çıkışta sunucu oturumunu kapatıyor.
6. **Personel ve izin yönetimi** → `/personel` (yalnızca yönetici): hesap aç, rol / izin / sınıf, hesabı kapat, şifre linki.
7. **Düzenleme ve silme** → sunucuda duyuru, etkinlik, anket, ilaç, aşı, medya, teslim ve çocuk kaydı için var.
   Web'de bu sürümde: aşı (düzelt / sil) ve ilaç talimatı (sil). Diğerleri aşağıda.
10. **Yükleme kuralları** → `GET /api/meta` (`upload`). Web dosya seçilirken tür ve boyutu denetler (`lib/media/upload-rules.ts`).
11. **Bildirim türleri** → `NotificationType` enum'u ve `meta.notificationTypes`. Web bildirime tıklayınca ilgili ekranı açar (`lib/notification-target.ts`).
- **Oturum düşünce doğru giriş:** Platform Yönetimi'nde geçersiz çerezle açılınca kurum girişine gönderip sonsuz yönlendirme
  döngüsüne giren hata düzeltildi; her alan kendi girişine gider (`lib/return-path.ts` → `loginPathFor`).
- **Yakında bitenler:** Kurumlar sayfası denemesi ya da ödenmiş dönemi 7 gün içinde biten kurumları gösterir
  (`features/platform/renewals.ts`). E-posta ile otomatik hatırlatma yok (e-posta altyapısı yok).
- **Canlı imaj:** `web/Dockerfile` (standalone çıktı); bkz. `web/README.md`.

## Kalanlar

- **Duyuru / etkinlik / anket / fotoğraf düzenleme-silme düğmeleri:** sunucu "yazan ya da yönetici" diye denetliyor, ama DTO'larda
  yazarın kimliği (`createdById`) yok; istemci düğmeyi kime göstereceğini bilemiyor. Sözleşmeye eklenince yapılmalı.
- **Yönetici KVKK metinlerinin tamamını ve karar raporunu göremiyor** (eski 8. madde): uç nokta gerekiyor.
- **Davet önizlemesi kurumu tanıtmıyor** (eski 9. madde): `InvitePreviewResponse` marka ve saat dilimi taşımıyor.
- **E-posta altyapısı yok:** şifre linkleri elle iletiliyor; veliler şifresini kendisi sıfırlayamıyor.
- **Platform Yönetimi ayrı alan adı:** şimdilik aynı web'de `/platform`; IP kısıtı ya da SSO istenirse ayrı dağıtım düşünülmeli.

## Bilerek yapılmayanlar

- **Online aidat tahsilatı:** Yalnızca elle "ödendi" işaretleme ve hatırlatma var.
- **Anket sonuçları:** `PollDto` oy sayılarını veliye de veriyor. Web, veli oy vermeden sonuçları göstermiyor; karar bekliyor.
- **Uçtan uca tarayıcı testleri:** Birim testleri var (`npm test`); Playwright senaryoları sonraki adım.
