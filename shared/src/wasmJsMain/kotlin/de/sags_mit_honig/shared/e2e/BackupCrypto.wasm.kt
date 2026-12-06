package de.sags_mit_honig.shared.e2e

import kotlin.io.encoding.Base64

// Browser: WebCrypto arbeitet nur asynchron, daher über die Rust-Engine (synchron, gleiches Format).
internal actual object BackupCrypto {
    actual fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, keyBytes: Int): ByteArray =
        Base64.decode(guarded { jsPbkdf2(password, Base64.encode(salt), iterations, keyBytes) })

    actual fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray =
        Base64.decode(guarded { jsAesGcmEncrypt(Base64.encode(key), Base64.encode(iv), Base64.encode(plaintext)) })

    actual fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray =
        Base64.decode(guarded { jsAesGcmDecrypt(Base64.encode(key), Base64.encode(iv), Base64.encode(ciphertext)) })

    actual fun randomBytes(count: Int): ByteArray = Base64.decode(guarded { jsRandomBytes(count) })
}
