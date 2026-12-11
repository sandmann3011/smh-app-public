package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.platformName
import de.sags_mit_honig.shared.review.rememberAppReviewLauncher
import kotlinx.coroutines.launch

// „App bewerten“ (Kontomenü → Einstellungen): öffnet die Bewertungsseite im Play Store bzw. App Store,
// dort vergibt der Nutzer Sterne und schreibt einen Kommentar. Sichtbar nur, wenn der Portal-Parameter
// APPBEWERTUNG auf „ja“ steht; APPSTOREID enthält die Apple-ID der App.

internal data class AppBewertungInfo(val verfuegbar: Boolean, val appStoreId: String, val playPaket: String)

internal suspend fun ladeAppBewertung(): AppBewertungInfo? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/appbewertung", timeoutMs = 10_000).body)
    AppBewertungInfo(j.optBoolean("verfuegbar"), j.optString("appStoreId"), j.optString("playPaket").ifBlank { "de.sags_mit_honig.app" })
} catch (_: Throwable) { null }

private val istIos get() = !platformName.startsWith("Android")

@Composable
fun AppBewertenScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val dialog     = rememberAppReviewLauncher()
    val scope      = rememberCoroutineScope()
    var info by remember { mutableStateOf<AppBewertungInfo?>(null) }
    LaunchedEffect(Unit) { info = ladeAppBewertung() }
    val store = if (istIos) "App Store" else "Play Store"

    AccountFormScreen("App bewerten", onBack, false, false, null) {
        Text(
            "Gefällt dir „Sags mit Honig“? Mit einer Bewertung im $store hilfst du anderen Imkern und " +
                "Honigfreunden, die App zu finden. Du vergibst dort 1 bis 5 Sterne und kannst einen Kommentar " +
                "schreiben – Lob, Kritik oder Wünsche.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Die Bewertung wird öffentlich im $store unter deinem Store-Konto angezeigt, nicht in der App.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val i = info
                when {
                    !istIos -> uriHandler.openUri("https://play.google.com/store/apps/details?id=${i?.playPaket ?: "de.sags_mit_honig.app"}")
                    !i?.appStoreId.isNullOrBlank() -> uriHandler.openUri("https://apps.apple.com/app/id${i!!.appStoreId}?action=write-review")
                    else -> scope.launch { dialog() }   // ohne Apple-ID: Bewertungsdialog von iOS
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Im $store bewerten") }
    }
}
