package de.sags_mit_honig.app.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.auth.NativeAnmeldung
import de.sags_mit_honig.shared.auth.SocialAnbieter
import de.sags_mit_honig.shared.auth.SocialPlattform

/** Android: Google nativ über den Credential Manager, Apple über den Browser. */
class AndroidSocialPlattform(private val activity: Context) : SocialPlattform {
    override val googleNativ = true

    override suspend fun google(webClientId: String, nonce: String): NativeAnmeldung = try {
        val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(nonce).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            NativeAnmeldung(idToken = google.idToken, vorname = google.givenName.orEmpty(), nachname = google.familyName.orEmpty())
        } else NativeAnmeldung(fehler = "Google hat keine Anmeldedaten geliefert.")
    } catch (e: GetCredentialCancellationException) {
        NativeAnmeldung(abgebrochen = true)
    } catch (e: NoCredentialException) {
        NativeAnmeldung(fehler = "Auf diesem Gerät ist kein Google-Konto verfügbar.")
    } catch (e: Exception) {
        NativeAnmeldung(fehler = "Die Google-Anmeldung ist fehlgeschlagen.")
    }

    override fun browserAnmeldung(anbieter: SocialAnbieter) {
        val url = "${SmhConfig.BASE_URL}/auth/${anbieter.key}/start?target=app"
        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
