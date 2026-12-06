package de.sags_mit_honig.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

@JsFun("(t) => { if (window.smhZeigeFehler) window.smhZeigeFehler(t); }")
private external fun zeigeFehler(text: String)

/** Einstieg des Web-Moduls (www.sags-mit-honig.de/web). Kopfzeile der Hauptseite: SeitenKopf.kt. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    fun start() {
        try {
            // Ganze Seite (wie vorher) – Safari zeichnete das Portal in einem Unterbereich nicht
            ComposeViewport(document.body!!) {
                // Erstes Bild gezeichnet → Ladehinweis entfernen
                androidx.compose.runtime.LaunchedEffect(Unit) { document.getElementById("smh-hinweis")?.remove() }
                WebApp()
            }
        } catch (e: Throwable) {
            zeigeFehler("Start fehlgeschlagen: " + (e.message ?: e.toString()))
            throw e
        }
    }
    if (document.readyState.toString() == "loading") document.addEventListener("DOMContentLoaded", { start() }) else start()
}
