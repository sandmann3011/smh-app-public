package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Filter-Icon für die TopBar mit DropdownMenu über Status-Checkboxen.
 *
 * @param options   Liste von (statusValue, Anzeigetext)
 * @param selected  Aktuell sichtbare Stati
 * @param onToggle  Wird mit dem toggelten statusValue aufgerufen
 * @param tint      Icon-Farbe (Standard: onPrimary für TopBar)
 */
@Composable
fun OrderStatusFilterMenu(
    options: List<Pair<String, String>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    tint: Color = Color.Unspecified,
) {
    var expanded by remember { mutableStateOf(false) }
    val hiddenCount = options.count { it.first !in selected }

    Box {
        BadgedBox(
            badge = {
                if (hiddenCount > 0) Badge { Text("$hiddenCount") }
            },
        ) {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    imageVector        = Icons.Outlined.FilterList,
                    contentDescription = "Status-Filter",
                    tint               = tint,
                )
            }
        }

        DropdownMenu(
            expanded          = expanded,
            onDismissRequest  = { expanded = false },
        ) {
            Text(
                text     = "Status filtern",
                style    = MaterialTheme.typography.labelSmall,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            HorizontalDivider()
            options.forEach { (value, label) ->
                val checked = value in selected
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Checkbox(
                                checked         = checked,
                                onCheckedChange = null,
                                modifier        = androidx.compose.ui.Modifier.size(20.dp),
                            )
                            Text(label)
                        }
                    },
                    onClick = { onToggle(value) },
                )
            }
        }
    }
}
