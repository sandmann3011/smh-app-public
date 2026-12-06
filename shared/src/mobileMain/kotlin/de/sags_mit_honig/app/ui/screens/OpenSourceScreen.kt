package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Öffentlicher Quellcode der App (AGPL-3.0, wegen libsignal). */
const val SOURCE_CODE_URL = "https://github.com/sandmann3011/smh-app-public"

private val LIBRARIES = listOf(
    "libsignal (Signal Messenger)" to "AGPL-3.0",
    "Kotlin, Compose Multiplatform, Ktor, kotlinx (JetBrains)" to "Apache-2.0",
    "AndroidX, Jetpack Compose (Google)" to "Apache-2.0",
    "Firebase Cloud Messaging, Google Play Services (Google)" to "Google-Nutzungsbedingungen",
    "AndroidSVG (Caverock)" to "Apache-2.0",
)

/** „Quellcode & Lizenzen“: Hinweis auf die AGPL, Link zum Quellcode, verwendete Bibliotheken. */
@Composable
fun OpenSourceScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AccountFormScreen("Quellcode & Lizenzen", onBack, false, false, null) {
        Text(
            "Die App „Sags mit Honig“ ist freie Software. Du kannst sie unter den Bedingungen der " +
                "GNU Affero General Public License, Version 3 (AGPL-3.0), weitergeben und verändern. " +
                "Sie wird ohne jede Gewährleistung bereitgestellt.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text("Copyright © 2026 Alexander Seeger", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { uriHandler.openUri(SOURCE_CODE_URL) }, modifier = Modifier.fillMaxWidth()) {
            Text("Quellcode ansehen")
        }
        OutlinedButton(onClick = { uriHandler.openUri("https://www.gnu.org/licenses/agpl-3.0.html") },
            modifier = Modifier.fillMaxWidth()) {
            Text("Lizenztext (AGPL-3.0)")
        }
        Spacer(Modifier.height(20.dp))
        Text("Verwendete Bibliotheken", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        LIBRARIES.forEach { (name, license) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("Datenquellen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Postleitzahl-Koordinaten (Preisvergleich, Umkreissuche): Daten von GeoNames (www.geonames.org), " +
                "lizenziert unter CC BY 4.0. Für die Entfernungsberechnung auf Postleitzahl und Koordinaten gekürzt.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { uriHandler.openUri("https://creativecommons.org/licenses/by/4.0/deed.de") },
            modifier = Modifier.fillMaxWidth()) {
            Text("Lizenztext (CC BY 4.0)")
        }
    }
}
