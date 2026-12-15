package app.kres.server.notify

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Otomatik e-postaların metinleri. Kişisel veri (çocuk adı, sağlık bilgisi) içermez; yalnızca kurum adı,
 * tarih ve yapılacak iş yazar.
 */
object Emails {
    private val TZ = TimeZone.of("Europe/Istanbul")
    private fun day(date: LocalDate) = "${date.dayOfMonth.toString().padStart(2, '0')}.${date.monthNumber.toString().padStart(2, '0')}.${date.year}"
    private fun day(instant: Instant) = day(instant.toLocalDateTime(TZ).date)
    private const val SIGNATURE = "\n\n-- \nBu e-posta otomatik gönderildi."

    fun preRegistrationApproved(to: String, guardianName: String, orgName: String, inviteLink: String) = EmailMessage(
        to, "$orgName: ön kayıt başvurunuz onaylandı",
        "Merhaba $guardianName,\n\n$orgName ön kayıt başvurunuzu onayladı. Uygulamaya katılmak ve hesabınızı açmak için:" +
            "\n$inviteLink\n\nLink 14 gün geçerlidir." + SIGNATURE,
    )

    fun preRegistrationRejected(to: String, guardianName: String, orgName: String) = EmailMessage(
        to, "$orgName: ön kayıt başvurunuz hakkında",
        "Merhaba $guardianName,\n\n$orgName şu an başvurunuzu kabul edemiyor. Ayrıntı için kurumla iletişime geçebilirsiniz.\n\n" +
            "Başvuru bilgileriniz 180 gün sonra silinir." + SIGNATURE,
    )

    fun passwordLink(to: String, name: String, link: String, setup: Boolean) = EmailMessage(
        to,
        if (setup) "Şifrenizi belirleyin" else "Şifre sıfırlama",
        "Merhaba $name,\n\n" +
            (if (setup) "Hesabınız açıldı. Şifrenizi belirlemek için:" else "Şifrenizi sıfırlamak için:") +
            "\n$link\n\nBu linki siz istemediyseniz e-postayı yok sayabilirsiniz." + SIGNATURE,
    )

    /** Müdür personelin giriş e-postasını değiştirdi: yeni adrese onay, eski adrese bilgi. */
    fun loginEmailChanged(to: String, name: String, orgName: String, maskedNewEmail: String, toNewAddress: Boolean) = EmailMessage(
        to, "Giriş e-postanız değişti",
        "Merhaba $name,\n\n" +
            (if (toNewAddress) "$orgName yöneticisi hesabınızın giriş e-postasını bu adres yaptı. Bundan sonra bu adresle giriş yaparsınız; şifreniz değişmedi."
            else "$orgName yöneticisi hesabınızın giriş e-postasını $maskedNewEmail olarak değiştirdi. Bu adresle artık giriş yapılamaz.") +
            "\n\nBu değişikliği beklemiyorsanız kurumunuzla iletişime geçin." + SIGNATURE,
    )

    /** Kişinin kendi e-posta değişikliği: yeni adrese doğrulama kodu (uygulamada yazılır). */
    fun emailChangeCode(to: String, name: String, code: String) = EmailMessage(
        to, "E-posta doğrulama kodunuz",
        "Merhaba $name,\n\nGiriş e-postanızı bu adres yapmak için uygulamada şu kodu yazın: $code\n\n" +
            "Kod 30 dakika geçerlidir. Bu isteği siz yapmadıysanız e-postayı yok sayabilirsiniz; hesabınız değişmez." + SIGNATURE,
    )

    /** Kişinin kendi e-posta değişikliği onaylandı: eski adrese bilgi. */
    fun emailChangedNotice(to: String, name: String, maskedNewEmail: String) = EmailMessage(
        to, "E-postanız değişti",
        "Merhaba $name,\n\nHesabınızın giriş e-postası $maskedNewEmail olarak değiştirildi. Bu adresle artık giriş yapılamaz." +
            "\n\nBu değişikliği siz yapmadıysanız hemen kurumunuzla ya da destek ekibiyle iletişime geçin." + SIGNATURE,
    )

    fun trialEndingForOrganization(to: String, orgName: String, endsOn: LocalDate) = EmailMessage(
        to, "$orgName: deneme süreniz ${day(endsOn)} tarihinde bitiyor",
        "Merhaba,\n\n$orgName için deneme süresi ${day(endsOn)} tarihinde bitiyor. Bu tarihten sonra hesap pasife alınır: " +
            "verileriniz korunur ama giriş kapanır. Devam etmek için bizimle iletişime geçin." + SIGNATURE,
    )

    fun trialEndingForPlatform(to: String, orgName: String, endsOn: LocalDate) = EmailMessage(
        to, "Deneme bitiyor: $orgName (${day(endsOn)})",
        "$orgName kurumunun deneme süresi ${day(endsOn)} tarihinde bitiyor. Uzatmak ya da aktif yapmak için Platform Yönetimi'ni açın." + SIGNATURE,
    )

    fun trialExpired(to: String, orgName: String) = EmailMessage(
        to, "$orgName: deneme süresi bitti, hesap pasife alındı",
        "$orgName kurumunun deneme süresi bitti ve hesap pasife alındı. Veriler korunuyor; giriş kapalı." + SIGNATURE,
    )

    fun closedForOrganization(to: String, orgName: String, deletionDueAt: Instant) = EmailMessage(
        to, "$orgName hesabı kapatıldı",
        "Merhaba,\n\n$orgName hesabı kapatıldı. Verileriniz ${day(deletionDueAt)} tarihinde kalıcı olarak silinecek.\n\n" +
            "Bu tarihe kadar kurum yöneticisi hesabıyla giriş yapıp \"Verileri indir\" ile bütün kayıtlarınızı ve " +
            "fotoğraflarınızı indirebilirsiniz." + SIGNATURE,
    )

    fun deletionSoon(to: String, orgName: String, deletionDueAt: Instant) = EmailMessage(
        to, "Kalıcı silme yaklaşıyor: $orgName (${day(deletionDueAt)})",
        "$orgName kurumunun verileri ${day(deletionDueAt)} tarihinde kalıcı olarak silinecek (medya dahil). " +
            "Geri açmak gerekiyorsa bu tarihten önce Platform Yönetimi'nden \"Geri aç\" deyin." + SIGNATURE,
    )

    fun deleted(to: String, orgName: String, summary: String) = EmailMessage(
        to, "Kurum kalıcı silindi: $orgName",
        "$orgName kurumunun verileri kalıcı olarak silindi ($summary). Silme kaydı Platform Yönetimi'nde durur." + SIGNATURE,
    )
}
