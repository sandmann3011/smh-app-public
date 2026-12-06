package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.MenuItem

private sealed interface MenuSlot {
    data class Single(val item: MenuItem) : MenuSlot
    data class Group(val name: String, val items: List<MenuItem>) : MenuSlot
}

/**
 * Einträge ohne Gruppe einzeln, Einträge mit Gruppe gesammelt an der Stelle des ersten Vorkommens.
 * Gleichnamige Gruppen werden zusammengefasst, auch wenn sie nicht direkt hintereinander stehen –
 * sonst entstünden doppelte Listenschlüssel ("group-…"), und die LazyColumn stürzt ab.
 */
private fun buildSlots(items: List<MenuItem>): List<MenuSlot> {
    val reihenfolge = mutableListOf<Any>()                 // MenuItem oder Gruppenname
    val gruppen = linkedMapOf<String, MutableList<MenuItem>>()
    for (item in items) {
        val g = item.group
        if (g == null) reihenfolge.add(item)
        else {
            if (g !in gruppen) { gruppen[g] = mutableListOf(); reihenfolge.add(g) }
            gruppen.getValue(g).add(item)
        }
    }
    return reihenfolge.map { if (it is MenuItem) MenuSlot.Single(it) else MenuSlot.Group(it as String, gruppen.getValue(it)) }
}

@Composable
fun MenuList(
    items: List<MenuItem>,
    onItemClick: (MenuItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val slots = remember(items) { buildSlots(items) }

    LazyColumn(
        modifier            = modifier.fillMaxSize(),
        contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        slots.forEach { slot ->
            when (slot) {
                is MenuSlot.Single -> item(key = slot.item.url) {
                    MenuItemCard(item = slot.item, onClick = { onItemClick(slot.item) })
                }
                is MenuSlot.Group -> item(key = "group-${slot.name}") {
                    GroupSection(
                        title           = slot.name,
                        items           = slot.items,
                        onItemClick     = onItemClick,
                        defaultExpanded = slot.name == "Kommunikation im Verein",
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupSection(
    title: String,
    items: List<MenuItem>,
    onItemClick: (MenuItem) -> Unit,
    defaultExpanded: Boolean = false,
) {
    var expanded by remember { mutableStateOf(defaultExpanded) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Row(
                modifier          = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text     = title,
                    style    = MaterialTheme.typography.titleMedium,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp
                                  else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (expanded) "Zuklappen" else "Aufklappen",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (expanded) {
            items.forEach { item ->
                MenuItemCard(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

@Composable
private fun MenuItemCard(
    item: MenuItem,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier            = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment   = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text  = item.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (item.badge > 0) {
                        Badge { Text(if (item.badge > 99) "99+" else item.badge.toString()) }
                    }
                }
                if (item.description.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text  = item.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            }
            item.status?.let {
                Spacer(Modifier.width(8.dp))
                Text(
                    text  = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.statusErledigt) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector        = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
