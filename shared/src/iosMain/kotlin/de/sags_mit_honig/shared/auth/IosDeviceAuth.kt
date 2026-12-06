@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.auth

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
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
import platform.Foundation.create
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeOpticID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy
import kotlin.coroutines.resume

/**
 * iOS: Zugangsdaten im Schlüsselbund (nur dieses Gerät, nur entsperrt lesbar),
 * Entsperren per Face ID / Touch ID mit Gerätecode als Ersatz.
 */
class IosDeviceAuth : DeviceAuth {

    override fun savedCredentials(): Credentials? {
        val email    = Keychain.get(ACCOUNT_EMAIL) ?: return null
        val password = Keychain.get(ACCOUNT_PASSWORD) ?: return null
        return Credentials(email, password)
    }

    override fun saveCredentials(credentials: Credentials) {
        Keychain.set(ACCOUNT_EMAIL, credentials.email)
        Keychain.set(ACCOUNT_PASSWORD, credentials.password)
    }

    override fun clearCredentials() {
        Keychain.delete(ACCOUNT_EMAIL)
        Keychain.delete(ACCOUNT_PASSWORD)
    }

    override val biometryName: String?
        get() {
            val context = LAContext()
            if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)) return null
            return when (context.biometryType) {
                LABiometryTypeFaceID  -> "Face ID"
                LABiometryTypeTouchID -> "Touch ID"
                LABiometryTypeOpticID -> "Optic ID"
                else                  -> null
            }
        }

    override val canAuthenticate: Boolean
        get() = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)

    override suspend fun authenticate(reason: String): Boolean =
        suspendCancellableCoroutine { cont ->
            LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { success, _ ->
                if (cont.isActive) cont.resume(success)
            }
        }

    private companion object {
        const val ACCOUNT_EMAIL    = "email"
        const val ACCOUNT_PASSWORD = "password"
    }
}

/** Minimaler Zugriff auf generische Passwort-Einträge im Schlüsselbund. */
internal object Keychain {
    private const val SERVICE = "de.sags-mit-honig.app.login"

    fun set(account: String, value: String): Boolean {
        delete(account)
        val status = withQuery(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to SERVICE,
            kSecAttrAccount to account,
            kSecValueData to value.toNSData(),
            kSecAttrAccessible to kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
        ) { SecItemAdd(it, null) }
        return status == errSecSuccess
    }

    fun get(account: String): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withQuery(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to SERVICE,
            kSecAttrAccount to account,
            kSecReturnData to kCFBooleanTrue,
            kSecMatchLimit to kSecMatchLimitOne,
        ) { SecItemCopyMatching(it, result.ptr) }
        if (status != errSecSuccess) return null
        (CFBridgingRelease(result.value) as? NSData)?.toKotlinString()
    }

    fun delete(account: String) {
        withQuery(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to SERVICE,
            kSecAttrAccount to account,
        ) { SecItemDelete(it) }
    }

    /**
     * Baut ein CFDictionary aus den Einträgen. Kotlin-Strings und NSData werden
     * gebridged; CF-Konstanten (CPointer) direkt übernommen. Alles wird danach
     * wieder freigegeben.
     */
    private inline fun <T> withQuery(vararg entries: Pair<CFStringRef?, Any?>, block: (CFDictionaryRef?) -> T): T {
        val retained = mutableListOf<CFTypeRef?>()
        val dict = CFDictionaryCreateMutable(
            null, entries.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
        )
        for ((key, value) in entries) {
            @Suppress("UNCHECKED_CAST")
            val cfValue: CFTypeRef? = when (value) {
                is String, is NSData -> CFBridgingRetain(value).also { retained += it }
                else                 -> value as CFTypeRef?
            }
            CFDictionaryAddValue(dict, key, cfValue)
        }
        try {
            return block(dict)
        } finally {
            retained.forEach { CFRelease(it) }
            CFRelease(dict)
        }
    }

    private fun String.toNSData(): NSData {
        val bytes = encodeToByteArray()
        return bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.convert()) }
    }

    private fun NSData.toKotlinString(): String {
        val size = length.toInt()
        if (size == 0) return ""
        val bytes = ByteArray(size)
        bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
        return bytes.decodeToString()
    }
}
