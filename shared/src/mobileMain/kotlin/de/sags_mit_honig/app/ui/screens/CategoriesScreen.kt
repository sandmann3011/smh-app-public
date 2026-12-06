package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.Category
import de.sags_mit_honig.app.utils.CategoriesRepository
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var categories   by remember { mutableStateOf<List<Category>>(emptyList()) }
    var isLoading    by remember { mutableStateOf(true) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var showCreate   by remember { mutableStateOf(false) }
    var editTarget   by remember { mutableStateOf<Category?>(null) }
    var deleteTarget by remember { mutableStateOf<Category?>(null) }
    var actionBusy   by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            isLoading = true
            categories = CategoriesRepository.load()
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (showCreate) {
        CategoryFormDialog(
            title     = "Neue Kategorie",
            initial   = null,
            isBusy    = actionBusy,
            onDismiss = { showCreate = false },
            onSave    = { label, taxRate, _, _ ->
                scope.launch {
                    actionBusy = true
                    val newId = CategoriesRepository.create(label, taxRate)
                    actionBusy = false
                    if (newId > 0) { showCreate = false; reload() }
                    else errorMsg = "Kategorie konnte nicht angelegt werden"
                }
            },
        )
    }

    editTarget?.let { cat ->
        CategoryFormDialog(
            title     = "Kategorie bearbeiten",
            initial   = cat,
            isBusy    = actionBusy,
            onDismiss = { editTarget = null },
            onSave    = { label, taxRate, gross, klein ->
                scope.launch {
                    actionBusy = true
                    val ok = CategoriesRepository.update(cat.id, label, taxRate, gross, klein)
                    actionBusy = false
                    if (ok) { editTarget = null; reload() }
                    else errorMsg = "Aenderung fehlgeschlagen"
                }
            },
        )
    }

    deleteTarget?.let { cat ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Kategorie loeschen") },
            text  = { Text("\"${cat.label}\" wirklich loeschen?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        actionBusy = true
                        val ok = CategoriesRepository.delete(cat.id)
                        actionBusy = false
                        deleteTarget = null
                        if (ok) reload()
                        else errorMsg = "Loeschen fehlgeschlagen"
                    }
                }) { Text("Loeschen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Abbrechen") }
            },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Kategorien",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            if (!isLoading) {
                FloatingActionButton(onClick = { showCreate = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Neue Kategorie")
                }
            }
        },
    ) { padding ->
        Box(
            modifier         = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                categories.isEmpty() -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Icon(
                        Icons.Outlined.Category,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Noch keine Kategorien vorhanden.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { showCreate = true }) { Text("Kategorie anlegen") }
                }

                else -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            "${categories.size} Kategorie${if (categories.size != 1) "n" else ""}",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    items(categories, key = { it.id }) { cat ->
                        CategoryCard(
                            category = cat,
                            onEdit   = { editTarget = cat },
                            onDelete = { deleteTarget = cat },
                        )
                    }
                }
            }

            errorMsg?.let { msg ->
                Snackbar(
                    modifier      = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    dismissAction = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

@Composable
private fun CategoryCard(
    category: Category,
    onEdit:   () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier              = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Outlined.Category,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint     = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    category.label,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "MwSt. ${category.taxRate} %",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = "Bearbeiten",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Loeschen",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun CategoryFormDialog(
    title:    String,
    initial:  Category?,
    isBusy:   Boolean,
    onDismiss: () -> Unit,
    onSave:   (label: String, taxRate: Int, bezGross: String, bezKlein: String) -> Unit,
) {
    var label   by remember { mutableStateOf(initial?.label ?: "") }
    var bezGross by remember { mutableStateOf(initial?.bezGross ?: "") }
    var bezKlein by remember { mutableStateOf(initial?.bezKlein ?: "") }
    var taxStr  by remember { mutableStateOf(initial?.taxRate?.toString() ?: "0") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = label,
                    onValueChange = { label = it; errorMsg = null },
                    label         = { Text("Bezeichnung *") },
                    singleLine    = true,
                    enabled       = !isBusy,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = taxStr,
                    onValueChange = { taxStr = it.filter { c -> c.isDigit() }; errorMsg = null },
                    label         = { Text("Umsatzsteuersatz (%)") },
                    singleLine    = true,
                    enabled       = !isBusy,
                    modifier      = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText  = { Text("z.B. 7 fuer 7 % oder 19 fuer 19 %") },
                )
                // Bezeichnung der beiden Varianten im Shop (statt fest „500 g“ / „250 g“)
                if (initial != null) {
                    Text("Bezeichnung der Varianten im Shop", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = bezGross, onValueChange = { bezGross = it.take(30) },
                        label = { Text("Große Variante") }, singleLine = true, enabled = !isBusy,
                        placeholder = { Text(initial.standardGross.ifBlank { "Normal" }) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = bezKlein, onValueChange = { bezKlein = it.take(30) },
                        label = { Text("Kleine Variante") }, singleLine = true, enabled = !isBusy,
                        placeholder = { Text(initial.standardKlein.ifBlank { "Klein" }) },
                        supportingText = { Text("Leer lassen = Standard (grau angezeigt)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isBusy && label.isNotBlank(),
                onClick = {
                    val tax = taxStr.toIntOrNull() ?: 0
                    if (tax < 0 || tax > 100) {
                        errorMsg = "Steuersatz muss zwischen 0 und 100 liegen"
                        return@TextButton
                    }
                    onSave(label.trim(), tax, bezGross.trim(), bezKlein.trim())
                },
            ) {
                if (isBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isBusy) onDismiss() }) { Text("Abbrechen") }
        },
    )
}
