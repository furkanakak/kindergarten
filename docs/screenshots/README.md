# Ekran görüntüleri

Her rolün ana sekmeleri, iki boyutta:

- `iphone-390x844/`: iPhone mantıksal boyutu (390×844 nokta, 2x çözünürlük)
- `mac-1280x800/`: Mac penceresi (1280×800)

Roller: `veli`, `ogretmen` (Elif, kendi sınıfı), `yonetici`, `muhasebe` (personel + aidat izni), `servis`.
Servis ve muhasebe görüntülerinde fotoğraf, rapor ve sağlık bölümleri yoktur (KVKK; bkz. `docs/kvkk.md`).

**Bunlar gerçek iOS ya da macOS görüntüsü değildir.** Compose Desktop (Skia) ile, Windows'ta, aynı
ortak kodla çizilmiştir. Düzen, içerik ve renkler uygulamanınkiyle aynıdır, ancak yazı tipi (iOS'ta San Francisco),
durum çubuğu, çentik, güvenli alan boşlukları, kaydırma ve geri hareketi gerçek cihazda farklı görünür.
Gerçek iOS simülatörü görüntüsü GitHub Actions'taki **Apple** iş akışının `apple-ekran-goruntuleri` çıktısındadır.

Veriler yerel demo verisidir (`server/.../seed/DemoData.kt`); canlıya girmez.

Yeniden üretmek için yerel sunucu açıkken:

```powershell
.\gradlew.bat :composeApp:desktopTest --tests "*ScreenshotTour*" -Pkres.screenshots.dir=docs/screenshots
```
