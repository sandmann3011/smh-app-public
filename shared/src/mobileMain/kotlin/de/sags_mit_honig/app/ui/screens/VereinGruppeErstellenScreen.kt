package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.AdressbuchSearchList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

internal data class GruppenMitglied(val userId: Int, val name: String)

private fun gruppenCookies() = CookieManager.getInstance()
    .getCookie("https://www.sags-mit-honig.de") ?: ""

internal suspend fun loadVereinMitgliederFuerGruppe(): List<GruppenMitglied> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/mitglieder").openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("Cookie", gruppenCookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val arr = json.optJSONArray("members") ?: json.optJSONArray("mitglieder") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            GruppenMitglied(
                userId = o.optInt("userId", o.optInt("user_id")),
                name   = o.optString("name").trim(),
            )
        }.filter { it.userId > 0 && it.name.isNotBlank() }
    } catch (_: Exception) { emptyList() }
}

private suspend fun createCustomGroup(name: String, memberUserIds: List<Int>): Int? = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply {
            put("name", name)
            put("memberUserIds", JSONArray(memberUserIds))
        }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/chat/group/new").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", gruppenCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        if (json.optBoolean("success")) json.optInt("chatId").takeIf { it > 0 } else null
    } catch (_: Exception) { null }
}

@Composable
fun VereinGruppeErstellenScreen(
    onBack: () -> Unit,
    onGroupCreated: (chatId: Int, name: String) -> Unit,
) {
    val scope      = rememberCoroutineScope()
    var groupName  by remember { mutableStateOf("") }
    var mitglieder by remember { mutableStateOf<List<GruppenMitglied>>(emptyList()) }
    var selected   by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var loading    by remember { mutableStateOf(true) }
    var creating   by remember { mutableStateOf(false) }
    var error      by remember { mutableStateOf<String?>(null) }
    var tab        by remember { mutableStateOf(0) } // 0 = Verein, 1 = Adressbuch

    LaunchedEffect(Unit) {
        mitglieder = loadVereinMitgliederFuerGruppe()
        loading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Gruppe erstellen", canNavigateBack = true, onNavigateBack = onBack)
        },
        floatingActionButton = {
            val canCreate = groupName.isNotBlank() && selected.isNotEmpty() && !creating
            FloatingActionButton(
                onClick = {
                    if (canCreate) {
                        creating = true
                        scope.launch {
                            val chatId = createCustomGroup(groupName.trim(), selected.toList())
                            if (chatId != null) {
                                onGroupCreated(chatId, groupName.trim())
                            } else {
                                error = "Gruppe konnte nicht erstellt werden."
                                creating = false
                            }
                        }
                    }
                },
                containerColor = if (canCreate) MaterialTheme.colorScheme.primary
                                 else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                if (creating) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                else Icon(Icons.Default.Check, contentDescription = "Erstellen")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value         = groupName,
                onValueChange = { groupName = it },
                label         = { Text("Gruppenname") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text  = "${selected.size} Mitglied${if (selected.size != 1) "er" else ""} ausgewählt",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Verein") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Adressbuch") })
            }
            Spacer(Modifier.height(8.dp))
            if (tab == 0) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (mitglieder.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Keine Vereinsmitglieder gefunden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(mitglieder, key = { it.userId }) { m ->
                            val checked = m.userId in selected
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (checked) selected - m.userId else selected + m.userId
                                    },
                            ) {
                                Row(
                                    modifier              = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment     = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Checkbox(
                                        checked         = checked,
                                        onCheckedChange = {
                                            selected = if (it) selected + m.userId else selected - m.userId
                                        },
                                    )
                                    Text(
                                        text     = m.name,
                                        style    = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                        item { Spacer(Modifier.height(88.dp)) }
                    }
                }
            } else {
                AdressbuchSearchList(modifier = Modifier.fillMaxSize()) { eintrag ->
                    val checked = eintrag.userId in selected
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clickable { selected = if (checked) selected - eintrag.userId else selected + eintrag.userId },
                    ) {
                        Row(
                            modifier              = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(
                                checked         = checked,
                                onCheckedChange = { selected = if (it) selected + eintrag.userId else selected - eintrag.userId },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(eintrag.name, style = MaterialTheme.typography.bodyMedium)
                                if (eintrag.imkerverein.isNotBlank()) Text(
                                    eintrag.imkerverein, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    error?.let { msg ->
        AlertDialog(
            onDismissRequest  = { error = null },
            title             = { Text("Fehler") },
            text              = { Text(msg) },
            confirmButton     = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}
