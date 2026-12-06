package de.sags_mit_honig.shared.e2e

/**
 * Kryptografie der Chat-Sicherung: Schlüssel per PBKDF2-HMAC-SHA256 aus dem Konto-Passwort,
 * Verschlüsselung mit AES-256-GCM (Chiffretext mit angehängtem 16-Byte-Tag, wie javax.crypto).
 */
internal expect object BackupCrypto {
    fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, keyBytes: Int): ByteArray
    fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray
    fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray
    fun randomBytes(count: Int): ByteArray
}
