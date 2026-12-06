package de.sags_mit_honig.shared.e2e

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

// PBKDF2 über CommonCrypto; AES-GCM gibt es dort nicht öffentlich, daher über CryptoKit (Swift, IosAesGcm).
@OptIn(ExperimentalForeignApi::class)
internal actual object BackupCrypto {
    actual fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, keyBytes: Int): ByteArray {
        val pw  = password.encodeToByteArray()
        val out = ByteArray(keyBytes)
        val status = pw.usePinned { p ->
            salt.usePinned { s ->
                out.usePinned { o ->
                    CCKeyDerivationPBKDF(
                        kCCPBKDF2, p.addressOf(0).reinterpret(), pw.size.convert(),
                        s.addressOf(0).reinterpret(), salt.size.convert(),
                        kCCPRFHmacAlgSHA256, iterations.convert(),
                        o.addressOf(0).reinterpret(), keyBytes.convert(),
                    )
                }
            }
        }
        check(status == kCCSuccess) { "PBKDF2 fehlgeschlagen ($status)" }
        return out
    }

    private fun gcm() = iosAesGcm ?: error("AES-GCM nicht eingerichtet")

    actual fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray =
        (gcm().seal(key.toNSData(), iv.toNSData(), plaintext.toNSData()) ?: error("AES-GCM-Verschlüsselung fehlgeschlagen"))
            .toByteArray()

    actual fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray =
        (gcm().open(key.toNSData(), iv.toNSData(), ciphertext.toNSData()) ?: error("AES-GCM-Entschlüsselung fehlgeschlagen"))
            .toByteArray()

    actual fun randomBytes(count: Int): ByteArray {
        val out = ByteArray(count)
        val status = out.usePinned { SecRandomCopyBytes(kSecRandomDefault, count.convert(), it.addressOf(0)) }
        check(status == 0) { "Zufallszahlen nicht verfügbar" }
        return out
    }
}
