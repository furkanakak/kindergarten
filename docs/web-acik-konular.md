# Web: açık konular

Web uygulamasını (`web/`) yazarken sözleşmede (`api/openapi.json`) görülen eksikler ve bu sürümde bilerek
yapılmayanlar. Backend değiştirilmedi; her madde bir karar ya da sunucu işi bekliyor.

## Sözleşmede eksik ya da sorunlu görülenler

1. **Aşı takibi yok.** v1 listesinde var; ama sözleşmede aşı için model, uç nokta ya da `Feature` değeri yok.
   Web'de bu ekran yapılamadı. Gereken: aşı kaydı (çocuk, aşı, doz, tarih, belge), yaklaşan aşı listesi, `VACCINATION` modülü.
2. **Muhasebe ve servis, çocukların sağlık verisini ve fotoğraflarını okuyabiliyor (KVKK).** Aşağıdaki uç noktalarda
   rol kısıtı yok; `STAFF` (muhasebe) ve `DRIVER` (servis) hesaplarıyla yerelde denendi, hepsi 200 döndü:
   `GET /api/media`, `GET /api/participants/{id}/medications`, `GET /api/participants/{id}/daily-reports`,
   `GET /api/participants/{id}` (veli telefonları), `GET /api/groups/{id}/participants` (alerjiler).
   Kök README "muhasebe: yalnızca aidat ekranları" diyor. Web, kuralları sözleşmeden ürettiği için bu ekranları
   muhasebeye de gösteriyor; istemcide ayrı bir kural uydurmadım. Öneri: bu uç noktalara rol kısıtı (`CLASSROOM`,
   gerekirse `CLASSROOM_AND_DRIVER`) ya da yeni bir izin.
3. **Erişim kuralları yalnızca serbest metinde.** Rol, izin ve modül OpenAPI'de yalnızca açıklamada
   ("Roller: ADMIN, TEACHER · Modül: ATTENDANCE"). Web bunu katı biçimde çözüyor (tanımadığı biçimde hata verir),
   ama makine okunur alanlar daha sağlam olur: ör. `x-kres-roles`, `x-kres-permission`, `x-kres-feature`.
4. **Enum başlıkları şemada yok.** `Feature`, `Permission`, `ConsentPurpose` başlıkları Kotlin'de var
   (`Platform.kt`), OpenAPI'de yok; web'de `src/lib/labels.ts` içinde kopyalandı. Öneri: `x-enum-descriptions`.
5. **Çıkışta token iptal edilmiyor.** Sunucuda çıkış uç noktası yok; web yalnızca çerezi siler, token süresi
   (30 gün) dolana kadar geçerli kalır. Öneri: `POST /api/auth/logout` ile iptal ya da kısa ömürlü token + yenileme.
6. **Personel ve izin yönetimi yok.** Personel davet etme, izin verme / geri alma, pasifleştirme uç noktası yok;
   bugün yalnızca demo verisiyle geliyor.
7. **Düzenleme ve silme yok.** Duyuru, etkinlik, anket, yemek günü, medya, ilaç talimatı, aidat dönemi ve çocuk
   bilgisi oluşturulabiliyor ama düzeltilemiyor ya da silinemiyor. Yanlışlıkla yüklenen bir fotoğrafın
   kaldırılamaması KVKK açısından da önemli (rıza geri alınınca ne olacağı da karar bekliyor).
8. **Yönetici KVKK metinlerinin tamamını göremiyor.** `GET /api/legal/documents` personele yalnızca aydınlatma
   metnini döndürüyor; yönetici yayın ekranında açık rıza metinlerinin güncel sürümünü göremiyor. Kimin hangi
   sürüme ne karar verdiğini gösteren bir rapor uç noktası da yok.
9. **Davet önizlemesi kurumu tanıtmıyor.** `InvitePreviewResponse` kurum kimliği, markası ve saat dilimi taşımıyor;
   davet ekranı ortak markayla açılıyor ve son geçerlilik tarihi tarayıcının saat diliminde gösteriliyor.
10. **Yükleme kuralları sözleşmede yazmıyor.** "En az bir çocuk etiketlenmeli" kuralını sunucunun hata
    mesajından öğrendim (web'de de uygulandı). İzin verilen içerik türleri ve en büyük dosya boyutu da sözleşmede yok.
11. **Bildirim türleri serbest metin.** `NotificationDto.type` ve `data` anahtarları tanımlı değil; bildirime
    tıklayınca ilgili ekrana gitmek için enum gerekli. Web Push yok (yalnızca mobil FCM cihaz kaydı var).

## Bilerek yapılmayanlar

- **Mesajlaşma:** Sözleşmede var (`MESSAGES`), v1 listesinde yok; web'de ekranı yapılmadı.
- **Online aidat tahsilatı:** Yalnızca elle "ödendi" işaretleme ve hatırlatma var.
- **Anket sonuçları:** `PollDto` oy sayılarını veliye de veriyor. Web, veli oy vermeden sonuçları göstermiyor;
  sonuçların veliye hiç gösterilip gösterilmeyeceği karar bekliyor.
- **Uçtan uca tarayıcı testleri:** Birim testleri var (`npm test`); Playwright senaryoları sonraki adım.
- **Plan belgesi:** Repoda yok; özellik listesi görev tanımındaki listeden alındı.
