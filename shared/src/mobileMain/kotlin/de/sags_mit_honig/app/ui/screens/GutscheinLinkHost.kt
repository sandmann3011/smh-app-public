package de.sags_mit_honig.app.ui.screens

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.app.utils.CartRepository
import de.sags_mit_honig.app.utils.CartResult
import de.sags_mit_honig.app.utils.ShopFilterState
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Ablauf und Ergebnis der Einlösung liegen hier statt im Composable: Der Hauptbildschirm wird
 * nach dem App-Start teils neu aufgebaut, das würde eine laufende Einlösung abbrechen.
 */
private object GutscheinLinkState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var laeuft by mutableStateOf(false)
    var meldung by mutableStateOf<String?>(null)
    var zeigeWarenkorb by mutableStateOf(false)
    var anmeldeHinweis by mutableStateOf(false)

    fun einloesen(code: String) {
        if (laeuft) return
        laeuft = true
        UserSessionState.pendingGutscheinCode = null
        scope.launch {
            try {
                when (val r = CartRepository.load(false, ShopFilterState.locationFilter)) {
                    is CartResult.Failure -> meldung = "Der Warenkorb konnte nicht geladen werden (${r.reason})."
                    is CartResult.Success -> if (r.data.items.isEmpty()) {
                        meldung = "Der Warenkorb ist noch leer."
                    } else {
                        val ergebnis = CartRepository.applyVoucher(code)
                        if (ergebnis.ok) zeigeWarenkorb = true
                        else meldung = ergebnis.error ?: "Der Gutschein konnte nicht eingelöst werden."
                    }
                }
            } finally {
                laeuft = false
            }
        }
    }
}

/**
 * Löst einen Gutschein aus dem QR-Code der Geschenkkarte ein (Link /gutschein/einloesen/{code},
 * gemerkt in [UserSessionState.pendingGutscheinCode]). Gemeinsam für Android (MainScreen) und iOS (SmhApp).
 *
 * - Nicht angemeldet: Hinweis; der Code bleibt gemerkt und wird nach dem Anmelden eingelöst.
 * - Warenkorb leer: nur die Meldung „Der Warenkorb ist noch leer.“
 * - Sonst: im eigenen Warenkorb anrechnen und den Warenkorb öffnen (bei Fehler die Meldung des Servers).
 */
@Composable
fun GutscheinLinkHost(angemeldet: Boolean) {
    val code = UserSessionState.pendingGutscheinCode
    val s = GutscheinLinkState

    LaunchedEffect(code, angemeldet) {
        if (code == null) return@LaunchedEffect
        if (!angemeldet) { s.anmeldeHinweis = true; return@LaunchedEffect }
        s.anmeldeHinweis = false
        s.einloesen(code)
    }

    if (angemeldet && s.zeigeWarenkorb) CartScreen(onBack = { s.zeigeWarenkorb = false })

    if (!angemeldet && s.anmeldeHinweis && code != null) {
        AlertDialog(
            onDismissRequest = { s.anmeldeHinweis = false },
            title = { Text("Gutschein einlösen") },
            text = { Text("Bitte melde dich an. Danach wird der Gutschein $code in deinem Warenkorb angerechnet.") },
            confirmButton = { TextButton(onClick = { s.anmeldeHinweis = false }) { Text("OK") } },
            dismissButton = {
                TextButton(onClick = { s.anmeldeHinweis = false; UserSessionState.pendingGutscheinCode = null }) { Text("Verwerfen") }
            },
        )
    }

    if (angemeldet) s.meldung?.let { text ->
        AlertDialog(
            onDismissRequest = { s.meldung = null },
            title = { Text("Gutschein") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { s.meldung = null }) { Text("OK") } },
        )
    }
}
