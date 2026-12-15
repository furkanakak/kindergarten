package app.kres.app.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Arama ekranı (ACTION_DIAL): numara yazılı açılır, kişi kendisi arar; CALL_PHONE izni gerekmez. */
@Composable
actual fun rememberPlatformPhoneDialer(): PhoneDialer {
    val context = LocalContext.current
    return remember(context) {
        PhoneDialer { number, onCopied ->
            val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                // Arama uygulaması olmayan cihaz (ör. tablet): numara panoya.
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("tel", number))
                onCopied()
            }
        }
    }
}
