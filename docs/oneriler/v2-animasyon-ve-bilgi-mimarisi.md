# Öneriler (onay bekliyor, kod yazılmadı)

Bu iki öneri v2 hata düzeltmelerinden ayrıdır; v2 bunları beklemez. Furkan onaylarsa ayrı bir iş olarak yapılır.

---

## (a) Animasyon nereye yakışır

Furkan'ın sevdiği örnek: "Bugün okulda" yolu (Bulut yolu). Adımlar sırayla dolar, şu anki adım hafifçe nabız atar.
Ortak ilke: **animasyon bir şeyin olduğunu anlatmalı** (ilerleme, tamamlanma, yeni gelen). Süsleme için hareket yok.
Süre 300–600 ms, prototipteki yaylı eğri (`--ease`). Sistemde "hareketi azalt" açıksa hepsi kapanır.

| Yer | Ne olur | Neden |
|---|---|---|
| **Yoklama** (öğretmen) | "Geldi"ye basınca satırda küçük tik patlaması; üstteki "12/13 geldi" sayacı sayarak artar; tümü geldiğinde sayaç kartında bir kez konfeti/bulut sekmesi | Tamamlanma hissi; 13 kez dokunulan bir işi tatlı yapar |
| **İlaç verildi** | Düğme tike dönüşür, satır yeşil şeritle kapanıp listede aşağı kayar | Verilmeyen ilaç gözden kaçmasın: kalanlar üstte kalır |
| **Teslim (çıkış)** | Çocuk kartı "evde" durumuna geçerken küçük ev ikonu belirir; veli tarafında Bulut yolunun son adımı dolar | Bulut yolunun doğal devamı |
| **Günlük rapor** (veli) | Uyku/yemek/ruh hâli satırları sırayla (50 ms arayla) belirir; yemek "hepsini yedi" ise tabak dolu çizilir | Raporu okumayı akış hâline getirir |
| **Aidat ödendi** | Rozet "Bekliyor"dan "Ödendi"ye çevrilirken tik yaylanır; ilerleme çubuğu dolar (bileşen zaten var) | Durum değişimini görünür kılar |
| **Anket** | Oy verince seçenek çubukları yüzdelerine doğru uzar | Sonuç anlık anlaşılır |
| **Yeni duyuru/fotoğraf** | Akışa yeni öğe üstten yaylanarak girer; okunmamış nokta bir kez nabız atar | "Yeni" bilgisini sessizce verir |
| **Boş durumlar** | Bulut illüstrasyonu yavaşça süzülür (zaten başlıkta var, boş listelere de) | Boş ekran ölü görünmesin |
| **Çekip yenile** | Yukarı çekince küçük bulut iner, yağmur damlası gibi döner | Marka hissi |

Kapsam dışı (önermiyorum): ekran geçişlerinde ek efekt, kartların sürekli hareketi, ses.

---

## (b) Bilgi mimarisi: her içeriğin tek bir yeri

### Bugünkü sorunlar
- **Akış**: "Duyurular" ile "Fotoğraf ve video" aynı ekranda sekme. Biri resmî bilgi (okundu takibi, izin formu
  olabilir), diğeri anı/galeri. Farklı işler, farklı sıklıklar.
- **Takvim**: "Etkinlikler" ile "Yemek listesi" yan yana sekme. Yemek listesi günlük rutin, etkinlik planlama.
  (v2'de yemek listesi kendi ekranına taşındı; bu, aşağıdaki yapının ilk adımı.)
- **Ana sayfa ile Menü** aynı modüllere ikişer kez giriş veriyor (hızlı işlemler + menü kutuları), Menü'de bazı
  modüller iki grupta birden geçiyor (ör. personelde Mesajlar/Anketler/Bildirimler hem "Oluştur"da hem "Günlük"te).

### İlke
1. **Alt menü = her gün bakılan yerler** (en çok 4 + FAB).
2. **Ana sayfa = bugün** (bugüne ait özet kartlar; her kart kendi ekranına açılır, içeriği kopyalamaz).
3. **Menü = her şeyin tam listesi**, her modül **tek bir** grupta, ana sayfadaki kartlarla çakışmaz (ana sayfa
   "bugün"ü gösterir, menü modülün kendisini açar).
4. **Tür başına tek yer**: duyuru, galeri, etkinlik, yemek, mesaj ayrı ekranlar; sekmeler yalnızca **aynı türün
   filtreleri** için kullanılır (ör. Duyurular: "Tümü / Okunmamış / İzin bekleyen").

### Veli
| Alt menü | İçerik |
|---|---|
| **Bugün** | Çocuk kartı + Bulut yolu, bugünkü yoklama durumu, bugünün menüsü (kart → Yemek listesi), son fotoğraflar (kart → Galeri), bekleyen işler (izin formu, ödeme, ilaç onayı) |
| **Duyurular** | Yalnızca duyurular; filtre: Tümü / Okunmamış / İzin bekleyen |
| **Galeri** | Fotoğraf ve video; filtre: Tümü / Fotoğraf / Video, çocuğun etiketli olduğu |
| **Mesajlar** | Öğretmenle yazışmalar |
| FAB | Hızlı işlemler: devamsızlık bildir, ilaç talimatı ekle, teslim alacak kişi bildir |

**Menü (veli)**: Takvim (etkinlikler), Yemek listesi, Günlük raporlar, İlaç talimatları, Aşı kartı, Aidat, Anketler,
Bildirimler · Hesap: Profil ve fotoğraf, Telefon, Dil, KVKK ve gizlilik, Çıkış.

### Öğretmen / müdür
| Alt menü | İçerik |
|---|---|
| **Bugün** (pano) | Sınıf seçici; **ayrı kartlar**: Yoklama (12/13 → Yoklama ekranı), Yemek (bugün kim ne yedi → Yemek kaydı), İlaçlar (verilecek 1 → İlaç ekranı), Teslim (kaç çocuk gitti → Teslim ekranı), Yapılacaklar. Kartlar özet gösterir, işlem kendi ekranında yapılır |
| **Sınıf** | Çocuklar listesi → çocuk detayı (veliler, sağlık, rapor geçmişi) |
| **Duyurular** | Yalnızca duyurular + "Yeni duyuru" (sayfanın kendi ekle düğmesi; FAB gizli) |
| **Mesajlar** | Velilerle yazışmalar |
| FAB | Hızlı işlemler: fotoğraf paylaş, günlük kayıt, etkinlik ekle, duyuru |

**Menü (personel)**: Sınıf işleri: Yoklama, Yemek kaydı, İlaçlar, Teslim, Günlük rapor · İletişim: Galeri, Takvim,
Anketler, Bildirimler · Yönetim (müdür): Veliler, Personel, Aidat yönetimi, Yemek listesi düzenleme, Kurum ayarları,
KVKK · Hesap: Profil ve fotoğraf, Dil, Çıkış.

Bugün "Sınıf" sekmesindeki Yoklama/Yemek/İlaç/Teslim alt sekmeleri ayrı ekranlara ayrılır; pano kartları ve menü
aynı ekranlara gider, içerik iki yerde tekrarlanmaz.

### Web
Aynı yapı: sol kenar çubuğu = alt menü + Menü grupları; gruplar aynı adlarla.

### Geçiş
1. (v2'de yapıldı) Yemek listesi Takvim'den ayrıldı.
2. Akış → Duyurular ve Galeri ayrılır; alt menüde Akış yerine ikisinden biri (veli: Duyurular, galeri Bugün kartından).
3. Pano kartları ayrı ekranlara bağlanır, Sınıf ekranındaki sekmeler kalkar.
4. Menü grupları yeniden düzenlenir, çift kayıtlar silinir.

Onay için sorular: Veli alt menüsünde 4. sekme "Mesajlar" mı "Galeri" mi olsun? Müdür için "Kurum ayarları" bu işe
dahil mi?
