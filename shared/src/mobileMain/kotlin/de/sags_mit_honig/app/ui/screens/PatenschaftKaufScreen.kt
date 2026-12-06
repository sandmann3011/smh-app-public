package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Hive
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar

@Composable
fun PatenschaftKaufScreen(
    onBack: () -> Unit,
    onKaufFuerMich: () -> Unit,
    onKaufAlsGeschenk: () -> Unit,
    onMietbienen: () -> Unit,
) {
    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Bienenpatenschaft",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier            = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text  = "Was möchtest du tun?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            KaufOption(
                icon    = Icons.Outlined.Hive,
                label   = "Kauf für mich",
                desc    = "Eine Bienenpatenschaft für dich selbst erwerben",
                onClick = onKaufFuerMich,
            )
            KaufOption(
                icon    = Icons.Outlined.CardGiftcard,
                label   = "Kauf als Geschenk",
                desc    = "Eine Bienenpatenschaft verschenken",
                onClick = onKaufAlsGeschenk,
            )
            KaufOption(
                icon    = Icons.Outlined.Business,
                label   = "Mietbienen für Firmen",
                desc    = "Informationen zu Firmenlösungen",
                onClick = onMietbienen,
            )
        }
    }
}

@Composable
private fun KaufOption(icon: ImageVector, label: String, desc: String, onClick: () -> Unit) {
    Card(
        onClick   = onClick,
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector        = icon,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary,
                modifier           = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(desc,  style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
