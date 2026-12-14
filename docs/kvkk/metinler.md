# KVKK metinleri (yer tutucu)

> **Yer tutucu.** Bu klasördeki asıl metinler ayrıca hazırlanıyor ve henüz eklenmedi.

Buraya gelecek metinler:

- **Aydınlatma metni** (`PRIVACY_NOTICE`): veli ve personel için; "Okudum, anladım" ile onaylanır.
- **Açık rıza: fotoğraf ve video** (`EXPLICIT_CONSENT`, amaç `MEDIA`).
- **Açık rıza: sağlık verisi** (`EXPLICIT_CONSENT`, amaç `HEALTH`): ilaç, aşı, alerji.

Metinler hukuki danışman onayından geçmelidir. Uygulamada kurum yöneticisi bunları Kurum Paneli'nden yayınlar
(`POST /api/legal/documents`); her yayın yeni bir sürümdür ve herkesten yeniden karar istenir.

`server/.../seed/DemoData.kt` içindeki metinler yalnızca yerel demo için yazılmış şablonlardır; hukuki metin değildir.

İşleyiş, rol matrisi ve silme süreçleri için: [docs/kvkk.md](../kvkk.md).
