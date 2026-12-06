package de.sags_mit_honig.shared.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar

/** Platzhalter für Bereiche, die auf dieser Plattform noch nicht umgesetzt sind. */
@Composable
fun ComingSoonScreen(title: String, onBack: () -> Unit) {
    Scaffold(topBar = { SmhTopBar(title = title, canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        ComingSoonContent(title, Modifier.padding(padding))
    }
}

@Composable
fun ComingSoonContent(title: String, modifier: Modifier = Modifier) {
    Column(
        modifier            = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            text      = "Dieser Bereich wird gerade für iOS umgesetzt.",
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        )
    }
}
