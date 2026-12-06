package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserSessionState

@Composable
fun StartTabNativeScreen(onBack: () -> Unit, userRole: UserRole) {
    val context = LocalContext.current
    val prefs   = remember {
        sharedPreferences(STARTTAB_PREFS_NAME)
    }

    // Exakt dieselbe Logik wie die untere Navigationsleiste (MainScreen.tabsForRole),
    // damit hier garantiert nur Tabs zur Auswahl stehen, für die der User auch berechtigt ist.
    val tabs = remember(userRole) {
        tabsForRole(
            role              = userRole,
            hasVereinsZugang  = UserSessionState.hasVereinsZugang,
            isVereinsMitglied = UserSessionState.isVereinsMitglied,
            hasDealerAccess   = UserSessionState.hasDealerAccess,
        )
    }
    val defaultKey = tabs.first().key // immer "shop"
    var selectedKey by remember {
        mutableStateOf(prefs.getString(STARTTAB_PREFS_KEY, null)?.takeIf { saved -> tabs.any { it.key == saved } } ?: defaultKey)
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Start-Tab", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Wähle, mit welchem Bereich die App beim Start geöffnet werden soll.",
                style    = MaterialTheme.typography.bodyMedium,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            tabs.forEach { tab ->
                val isSelected = tab.key == selectedKey
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = isSelected,
                            onClick  = {
                                selectedKey = tab.key
                                prefs.edit().putString(STARTTAB_PREFS_KEY, tab.key).apply()
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = isSelected, onClick = null)
                    Spacer(Modifier.width(16.dp))
                    Icon(tab.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                    Text(tab.label, style = MaterialTheme.typography.bodyLarge)
                    if (tab.key == defaultKey) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            "Standard",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
