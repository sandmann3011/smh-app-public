package de.sags_mit_honig.shared.auth

import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.e2e.ChatBackup
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// iOS: Apple nativ, Google über ASWebAuthenticationSession – beides in SocialBridge.swift.

/** Ergebnis der Apple-Anmeldung aus Swift. */
class IosAppleErgebnis(
    val idToken: String?,
    val authCode: String?,
    val vorname: String,
    val nachname: String,
    val abgebrochen: Boolean,
)

interface IosSocialBridge {
    fun signInWithApple(nonce: String, done: (IosAppleErgebnis) -> Unit)
    fun openAuthSession(url: String)
}

/** Aus Swift beim App-Start aufgerufen. */
fun installSocialBridge(bridge: IosSocialBridge) {
    SocialAuth.plattform = object : SocialPlattform {
        override val appleNativ = true

        override suspend fun apple(nonce: String): NativeAnmeldung = suspendCancellableCoroutine { cont ->
            bridge.signInWithApple(nonce) { e ->
                cont.resume(
                    NativeAnmeldung(
                        idToken = e.idToken, authCode = e.authCode, vorname = e.vorname, nachname = e.nachname,
                        abgebrochen = e.abgebrochen, fehler = if (e.idToken == null) "Die Apple-Anmeldung ist fehlgeschlagen." else null,
                    )
                )
            }
        }

        override fun browserAnmeldung(anbieter: SocialAnbieter) {
            bridge.openAuthSession("${SmhConfig.BASE_URL}/auth/${anbieter.key}/start?target=app")
        }
    }
    // Sicherungs-Kennwort liegt wie die Zugangsdaten im Schlüsselbund
    ChatBackup.kennwortSpeicher = object : ChatBackup.KennwortSpeicher {
        override fun lesen(userId: Int) = Keychain.get("backup_secret_$userId")
        override fun schreiben(userId: Int, kennwort: String) { Keychain.set("backup_secret_$userId", kennwort) }
    }
}
