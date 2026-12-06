package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserRole

private data class VerbandInfo(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: @Composable () -> androidx.compose.ui.graphics.Color,
)

private fun infoForRole(role: UserRole): VerbandInfo = when (role) {
    UserRole.DIB -> VerbandInfo(
        title    = "Deutscher Imkerbund",
        subtitle = "Bundesweite Verbandsarbeit",
        icon     = Icons.Filled.AccountBalance,
        color    = { MaterialTheme.colorScheme.primary },
    )
    UserRole.LVB -> VerbandInfo(
        title    = "Landesverband",
        subtitle = "Landesweite Verbandsarbeit",
        icon     = Icons.Filled.LocationCity,
        color    = { MaterialTheme.colorScheme.secondary },
    )
    UserRole.BVB -> VerbandInfo(
        title    = "Bezirksverband",
        subtitle = "Bezirkliche Verbandsarbeit",
        icon     = Icons.Filled.Map,
        color    = { MaterialTheme.colorScheme.tertiary },
    )
    UserRole.KVB -> VerbandInfo(
        title    = "Kreisverband",
        subtitle = "Kreisweit Verbandsarbeit",
        icon     = Icons.Filled.Business,
        color    = { MaterialTheme.colorScheme.primary },
    )
    UserRole.OVB -> VerbandInfo(
        title    = "Ortsgruppe",
        subtitle = "Lokale Verbandsarbeit",
        icon     = Icons.Filled.Groups,
        color    = { MaterialTheme.colorScheme.secondary },
    )
    else -> VerbandInfo(
        title    = "Verband",
        subtitle = "",
        icon     = Icons.Filled.Group,
        color    = { MaterialTheme.colorScheme.primary },
    )
}

@Composable
fun VerbandScreen(role: UserRole, onLogout: () -> Unit) {
    if (role == UserRole.BVB) {
        BvbMenuScreen(onLogout = onLogout)
        return
    }

    val info = infoForRole(role)
    Scaffold(
        topBar = {
            SmhTopBar(title = info.title, canNavigateBack = false)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector      = info.icon,
                contentDescription = null,
                modifier         = Modifier.size(72.dp),
                tint             = info.color(),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text       = info.title,
                fontSize   = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign  = TextAlign.Center,
                color      = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text      = info.subtitle,
                fontSize  = 14.sp,
                textAlign = TextAlign.Center,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Text(
                    text      = "Dieser Bereich wird aktuell aufgebaut.\nDie Funktionen für die digitale Verbandsarbeit werden hier verfügbar sein.",
                    modifier  = Modifier.padding(16.dp),
                    fontSize  = 13.sp,
                    textAlign = TextAlign.Center,
                    color     = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BvbMenuScreen(onLogout: () -> Unit) {
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }

    activeItem?.let { item ->
        when (item.url) {
            "native://bvb/chat" -> {
                BvbNachrichtenScreen(onBack = { activeItem = null })
                return
            }
            "native://bvb/veranstaltungen" -> {
                BvbVeranstaltungenScreen(onBack = { activeItem = null })
                return
            }
            "native://bvb/landesverband" -> {
                LandesverbandNativeScreen(onBack = { activeItem = null })
                return
            }
        }
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Bezirksverband", canNavigateBack = false) },
    ) { padding ->
        MenuList(
            items       = NavTabs.bvb,
            onItemClick = { activeItem = it },
            modifier    = Modifier.padding(padding),
        )
    }
}
