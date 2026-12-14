package app.kres.app.data.storage

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Oturum anahtarını iOS Keychain'de saklar. Kayıt yalnızca bu cihazda geçerlidir
 * (AfterFirstUnlockThisDeviceOnly): yedekten başka bir cihaza taşınmaz.
 *
 * Keychain bir C API'sidir; sorgular CoreFoundation sözlüğü olarak kurulur. Kotlin'den köprülenen
 * (CFBridgingRetain) her değer iş bitince CFRelease ile bırakılır.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainTokenStore(
    private val service: String = "app.kres.session",
    private val account: String = "token",
) : TokenStore {

    override fun read(): String? = withBaseQuery(
        kSecReturnData to kCFBooleanTrue,
        kSecMatchLimit to kSecMatchLimitOne,
    ) { query ->
        memScoped {
            val result = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) return@memScoped null
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
            NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
        }
    }

    override fun write(token: String?) {
        withBaseQuery { SecItemDelete(it) }
        if (token == null) return

        @Suppress("CAST_NEVER_SUCCEEDS") // Kotlin String, Objective-C tarafında NSString'dir
        val data = (token as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val bridgedData = CFBridgingRetain(data)
        try {
            withBaseQuery(
                kSecValueData to bridgedData,
                kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            ) { SecItemAdd(it, null) }
        } finally {
            CFRelease(bridgedData)
        }
    }

    /** Hizmet + hesap adıyla temel sorguyu kurar, [extra] alanları ekler, [block] bitince belleği bırakır. */
    private fun <T> withBaseQuery(vararg extra: Pair<CFStringRef?, CFTypeRef?>, block: (CFMutableDictionaryRef?) -> T): T {
        val bridgedService = CFBridgingRetain(service)
        val bridgedAccount = CFBridgingRetain(account)
        val entries = listOf<Pair<CFStringRef?, CFTypeRef?>>(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to bridgedService,
            kSecAttrAccount to bridgedAccount,
        ) + extra
        val query = CFDictionaryCreateMutable(null, entries.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        entries.forEach { (key, value) -> CFDictionaryAddValue(query, key, value) }
        try {
            return block(query)
        } finally {
            CFRelease(query)
            CFRelease(bridgedService)
            CFRelease(bridgedAccount)
        }
    }
}
