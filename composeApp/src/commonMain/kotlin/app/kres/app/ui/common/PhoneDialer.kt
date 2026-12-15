package app.kres.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/*
 * Telefonla arama: cihazın arama ekranını numara yazılı olarak açar; aramayı kişi kendisi başlatır (izin gerekmez).
 * Her platform kendi `actual` uygulamasını verir:
 *
 *   androidMain/.../PhoneDialer.android.kt   → Intent.ACTION_DIAL (tel:), CALL değil
 *   iosMain/.../PhoneDialer.ios.kt           → UIApplication.openURL(tel:)
 *   desktopMain/.../PhoneDialer.desktop.kt   → Desktop.browse(tel:) (sistemdeki arama uygulaması)
 *
 * Arama açılamazsa (tablet, arama uygulaması olmayan bilgisayar) numara panoya kopyalanır ve [PhoneDialer.dial]
 * `onCopied` ile haber verir; ekran "numara kopyalandı" der.
 */
fun interface PhoneDialer {
    fun dial(number: String, onCopied: () -> Unit)
}

/** Platformun arama açıcısı. */
@Composable
expect fun rememberPlatformPhoneDialer(): PhoneDialer

/** Testler sahte arama açıcı verir (null: platformunki). */
val LocalPhoneDialer = staticCompositionLocalOf<PhoneDialer?> { null }

@Composable
fun rememberPhoneDialer(): PhoneDialer {
    val platform = rememberPlatformPhoneDialer()
    return LocalPhoneDialer.current ?: platform
}

/** Aranacak numara: rakamlar ve baştaki "+" ("0532 111 22 33" → "05321112233"); aranamazsa boş. */
fun dialableNumber(phone: String?): String {
    val trimmed = phone?.trim().orEmpty()
    val digits = trimmed.filter { it.isDigit() }
    if (digits.length < 3) return ""
    return (if (trimmed.startsWith("+")) "+" else "") + digits
}
