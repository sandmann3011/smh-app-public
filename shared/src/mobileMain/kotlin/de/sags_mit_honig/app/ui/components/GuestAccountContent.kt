package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Konto-Tab für Gäste (nicht eingeloggt) – gemeinsam für Android und iOS
// ---------------------------------------------------------------------------
@Composable
fun GuestAccountContent(
    onLoginRequested: () -> Unit,
    onRegisterRequested: () -> Unit,
    modifier: Modifier = Modifier,
    /** Optional (iOS): z. B. "Mit Face ID anmelden", wenn Zugangsdaten gespeichert sind. */
    quickLoginLabel: String? = null,
    onQuickLogin: () -> Unit = {},
) {
    Column(
        modifier            = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text  = "Noch kein Konto?",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text  = "Melde dich an oder registriere dich, um Bestellungen, Gutscheine und mehr zu nutzen.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        )
        Spacer(modifier = Modifier.height(32.dp))
        if (quickLoginLabel != null) {
            Button(
                onClick  = onQuickLogin,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(quickLoginLabel) }
            Spacer(modifier = Modifier.height(12.dp))
        }
        Button(
            onClick  = onLoginRequested,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (quickLoginLabel != null) "Mit anderem Konto anmelden" else "Anmelden") }
        // Registrieren ist auf der Anmeldeseite verlinkt („Noch kein Konto?“)
    }
}
