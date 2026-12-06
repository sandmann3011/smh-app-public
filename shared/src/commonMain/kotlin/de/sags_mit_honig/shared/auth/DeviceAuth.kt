package de.sags_mit_honig.shared.auth

/** Gespeicherte Zugangsdaten für die automatische Anmeldung. */
data class Credentials(val email: String, val password: String)

/**
 * Geräteseitige Anmeldung: sicherer Speicher für Zugangsdaten und
 * Entsperren per Biometrie/Gerätecode. Die iOS-App übergibt ihre
 * Umsetzung (Schlüsselbund + Face ID) an SmhApp; Android nutzt weiterhin
 * SessionManager + BiometricHelper.
 */
interface DeviceAuth {
    fun savedCredentials(): Credentials?
    fun saveCredentials(credentials: Credentials)
    fun clearCredentials()

    /** "Face ID", "Touch ID" … oder null, wenn keine Biometrie eingerichtet ist. */
    val biometryName: String?

    /** true, wenn sich das Gerät per Biometrie oder Gerätecode entsperren lässt. */
    val canAuthenticate: Boolean

    /** Fragt Face ID / Touch ID (ersatzweise den Gerätecode) ab. */
    suspend fun authenticate(reason: String): Boolean
}

/** Für Vorschau/Tests: speichert nichts, verlangt keine Entsperrung. */
object NoDeviceAuth : DeviceAuth {
    override fun savedCredentials(): Credentials? = null
    override fun saveCredentials(credentials: Credentials) {}
    override fun clearCredentials() {}
    override val biometryName: String? = null
    override val canAuthenticate: Boolean = false
    override suspend fun authenticate(reason: String): Boolean = true
}
