# KVKK: aydınlatma metni ve açık rıza

Uygulama iki tür metin gösterir ve kullanıcının kararını kaydeder:

| Tür | Kime | Kullanıcı ne yapabilir | Sonuç |
| --- | --- | --- | --- |
| Aydınlatma metni (`PRIVACY_NOTICE`) | Herkes (veli ve personel) | Yalnızca "Okudum, anladım" | Onaylanmadan uygulama açılmaz |
| Açık rıza (`EXPLICIT_CONSENT`) | Veliler | Onaylar ya da reddeder | Reddederse o amaçla işlem yapılmaz |

Açık rızanın amacı (`purpose`) sunucuda denetlenir:

- `MEDIA`: Çocuğun fotoğraf ve videoya etiketlenmesi. Çocuğun en az bir velisi onaylamış ve hiçbir velisi
  reddetmemiş olmalı. Aksi hâlde öğretmen o çocuğu etiketleyemez; uygulama çocuğun yanında "fotoğraf izni yok" gösterir.
- `HEALTH`: İlaç ve alerji bilgisi. Şimdilik yalnızca kaydedilir; ilk pilotta engelleme kuralı eklenmedi (açık karar).

## Nasıl çalışır

- Metinler sürümlüdür. Metin değişince yöneticinin yeni sürüm yayınlaması gerekir. Yeni sürüm yayınlanınca herkesten yeniden karar istenir.
- Her karar ayrı bir satır olarak saklanır ve silinmez: kim, hangi sürüme, ne zaman, onay mı ret mi, hangi cihazdan. İspat yükü kurumdadır.
- Zorunlu bir karar eksikse sunucu yalnızca oturum, bildirim ve KVKK uç noktalarına izin verir. Diğer tüm istekler `403 consent_required` döner. Uygulama bu durumda önce onay ekranını açar.
- Kod yerleri: `server/.../core/Policy.kt` (kurallar), `server/.../features/SettingsFeature.kt` (uç noktalar),
  `shared/.../model/Platform.kt` (modeller).

## Kim hangi veriyi görür

Kural tek yerdedir: `shared/.../model/AccessRules.kt`. Testleri: `server/src/test/.../KvkkAccessTest.kt` ve `PlatformTest.kt`.

| Veri | Veli (kendi çocuğu) | Öğretmen (kendi sınıfı) | Yönetici | Servis | Diğer personel | Platform ekibi |
| --- | --- | --- | --- | --- | --- | --- |
| Ad, fotoğraf, sınıf | ✓ | ✓ | ✓ | ✓ (atandığı sınıflar) | ✓ (kayıt/aidat işi için) | — |
| Alerji, çocuk notu | ✓ | ✓ | ✓ | — | — | — |
| İlaç, aşı | ✓ | ✓ | ✓ | — | — | — |
| Günlük rapor, çocuğun günü | ✓ | ✓ | ✓ | — | — | — |
| Fotoğraf / video galerisi | ✓ (etiketli olduğu) | ✓ | ✓ | — | — | — |
| Velinin adı | ✓ | ✓ | ✓ | ✓ (teslim için) | ✓ (kayıt izniyle) | — |
| Velinin telefonu | — (başka velininki) | ✓ | ✓ | — | ✓ (kayıt izniyle) | — |
| Mesajlar | ✓ | ✓ | ✓ | — | — | — |
| Kurum kullanım sayıları | — | — | — | — | — | ✓ (yalnızca sayı) |

- Sağlık verisi (ilaç, aşı) **girilmeden önce** velinin güncel sağlık açık rızası denetlenir; yoksa `409 health_consent_missing`.
- Platform ekibi ayrı bir oturumla girer; kurum uç noktaları bu oturumu tanımaz. Destek ekibi veli hesaplarının şifresini sıfırlayamaz.

## Kurum yaşam döngüsü ve verinin silinmesi

```
Deneme ──(süre biter)──▶ Pasif ◀──(elle)──▶ Aktif
   │                                          │
   └──────────(kurum ayrılır / kapatılır)─────┴──▶ Kapatıldı ──(30 gün)──▶ kalıcı silme
                                                     │
                                                     └──(geri aç)──▶ Aktif
```

- **Deneme:** bitişe 3 gün kala kurum yöneticilerine ve platform yöneticilerine e-posta gider (bir kez). Süre dolunca
  kurum kendiliğinden **Pasif** olur: veriler korunur, kimse giremez. Platform yöneticisi bitiş tarihini uzatıp kurumu
  yeniden açabilir.
- **Kapatma:** platform yöneticisi nedenini yazarak kapatır. Herkesin oturumu kapanır; 30 gün boyunca yalnızca kurum
  yöneticisi girip **Verileri indir** ile her şeyi tek ZIP olarak alabilir (kayıtlar JSON, fotoğraf ve videolar
  dosya olarak; şifre özetleri, oturumlar ve davet kodları hariç). Bu sürede kurum geri açılabilir.
- **Kalıcı silme:** süre dolunca sistem siler; silmeye 3 gün kala platform yöneticilerine e-posta gider. Platform
  yöneticisi beklemeden de silebilir; geri alınamadığı için kurumun adını aynen yazması istenir. Silinen: kurumun
  veritabanındaki bütün kayıtları ve depolamadaki bütün dosyaları (`org/<kurum>/`). Kalan: platformun ödeme
  takibi kayıtları (kurum adıyla, kurum bağı olmadan; kişi verisi içermez) ve değişiklik kaydı.
- **Belge:** her silme Platform Yönetimi → *Silme kayıtları*'nda durur: kurum adı, kapatma tarihi ve nedeni, silme
  zamanı, kimin kararı (ya da "Sistem"), zamanlı mı hemen mi ve silinen kayıt/dosya sayıları. Kişisel veri içermez.
  Kapatma, geri açma, deneme bitişi ve silme ayrıca değişiklik kaydına (kim, ne, ne zaman) düşer.
- **Yedekler:** veritabanı yedekleri 14 gün tutulur (`deploy/backup.sh`); silinen kurumun verisi en geç bu sürenin
  sonunda yedeklerden de çıkar. Aydınlatma metninde bu süre belirtilmelidir.

## Canlıya çıkmadan önce

`server/.../seed/DemoData.kt` içindeki metinler yalnızca **şablondur**. Hukuki metin değildir.
Her kurum, kendi avukatı ya da KVKK danışmanının onayladığı metinleri yayınlamalıdır. Bu metinler şunları içermelidir:

- veri sorumlusunun unvanı ve adresi,
- verilerin hangi ülkede barındırıldığı (yurt dışı aktarım; bkz. plan belgesindeki "sunucunun yeri" kararı),
- saklama süreleri,
- başvuru yolu.
