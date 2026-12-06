package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Daten-Kategorien ────────────────────────────────────────────────────────

private data class DatenCategory(
    val key: String,
    val label: String,
    val description: String,
    val group: String,
)

private val datenCategories = listOf(
    DatenCategory("preise_honig",     "Honigverkaufspreise",        "Meine Verkaufspreise für Honigprodukte (für regionalen Preisvergleich). Bei aktivierter Option kannst Du im Businessmenü selbst auch den Preisvergleich mit anderen Imkern in deiner Region einsehen.",        "Markt & Preise"),
    DatenCategory("preise_produkte",  "Sonstige Produktpreise",     "Verkaufspreise weiterer Produkte wie Wachs, Kerzen, Propolis",                   "Markt & Preise"),
    DatenCategory("ernte_mengen",     "Erntemengen (kg)",           "Erntemengen in kg je Volk und Saison (für regionale Erntestatistiken)",          "Ernte & Qualität"),
    DatenCategory("ernte_wassergehalt","Wassergehalte",             "Wassergehalt-Messwerte je Ernte (für Qualitätsstatistiken)",                     "Ernte & Qualität"),
    DatenCategory("ernte_trachten",   "Honigsorten & Trachten",     "Blüten-, Wald- oder Trachthonig-Anteile (für Trachtstatistiken)",               "Ernte & Qualität"),
    DatenCategory("varroa",           "Varroabehandlungen",         "Eingesetzte Mittel und Häufigkeit der Varroabehandlungen",                       "Tiergesundheit"),
    DatenCategory("voelkerverluste",  "Völkerverluste",             "Winterverluste und sonstige Völkerverluste (für Verluststatistiken)",             "Tiergesundheit"),
    DatenCategory("krankheiten",      "Krankheitsereignisse",       "Gemeldete Krankheitsereignisse – vollständig anonymisiert",                      "Tiergesundheit"),
    DatenCategory("voelkerzahlen",    "Völkerzahlen",               "Anzahl meiner Bienenvölker je Stand und Saison",                                 "Betriebsdaten"),
    DatenCategory("standorte",        "Bienenstände (Anzahl)",      "Anzahl meiner Bienenstände – ohne GPS-Koordinaten oder Ortsangaben",             "Betriebsdaten"),
    DatenCategory("schwarmgeschehen", "Schwarmgeschehen",           "Schwarmhäufigkeit je Saison (für regionale Schwarmstatistiken)",                  "Betriebsdaten"),
    DatenCategory("rassenverteilung", "Bienenrassen",               "Gehaltene Bienenrassen (Carnica, Buckfast, …) für Rassenstatistiken",            "Betriebsdaten"),
)

private val landesverbaende = listOf(
    "Imkerverband Brandenburg e.V.",
    "Imkerverband Hessen e.V.",
    "Imkerverband Mecklenburg-Vorpommern e.V.",
    "Imkerverband Niedersachsen-Bremen e.V.",
    "Imkerverband Rheinland-Pfalz e.V.",
    "Imkerverband Sachsen-Anhalt e.V.",
    "Imkerverband Schleswig-Holstein e.V.",
    "Imkerverband Thüringen e.V.",
    "Landesverband Badischer Imker e.V.",
    "Landesverband Bayerischer Imker e.V.",
    "Landesverband Berlin der Imker e.V.",
    "Landesverband Bremer Imker e.V.",
    "Landesverband der Imker Hansestadt Hamburg e.V.",
    "Landesverband der Imker Nordbaden e.V.",
    "Landesverband Rheinischer Imker e.V.",
    "Landesverband Saarländischer Imker e.V.",
    "Landesverband Sächsischer Imker e.V.",
    "Landesverband Westfälischer und Lippischer Imker e.V.",
    "Landesverband Württembergischer Imker e.V.",
)

private const val PREFS_DATENNUTZUNG   = "datennutzung"
private const val KEY_LV_MITGLIED      = "lv_mitglied"
private const val KEY_LV_NAME          = "lv_name"
private const val KEY_KONTAKTFREIGABE  = "kontaktfreigabe"

// Alle einfachen (booleschen) Freigabe-Schalter dieses Screens - die anonymen
// Statistik-Kategorien plus die Kontaktfreigabe (kein Statistik-Opt-in, daher nicht
// Teil von datenCategories und nicht von "Alle Zustimmungen erteilen" betroffen).
private val alleToggleKeys = datenCategories.map { it.key } + KEY_KONTAKTFREIGABE

private fun loadDatennutzungPrefs(context: Context): Map<String, Boolean> {
    val prefs = sharedPreferences(PREFS_DATENNUTZUNG)
    return alleToggleKeys.associate { it to prefs.getBoolean(it, false) }
}

private fun saveDatennutzungToggle(context: Context, key: String, value: Boolean) {
    sharedPreferences(PREFS_DATENNUTZUNG)
        .edit().putBoolean(key, value).apply()
}

private fun saveDatennutzungString(context: Context, key: String, value: String) {
    sharedPreferences(PREFS_DATENNUTZUNG)
        .edit().putString(key, value).apply()
}

private fun loadDatennutzungString(context: Context, key: String): String =
    sharedPreferences(PREFS_DATENNUTZUNG)
        .getString(key, "") ?: ""

// ─── LVB-Verknüpfung ─────────────────────────────────────────────────────────

private suspend fun loadLvbOptionsForDatennutzung(): Pair<Int, List<Pair<Int, String>>> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/user/landesverband")
            .openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val currentId = json.optInt("landesverband_id", 0)
        val arr = json.optJSONArray("lvbs")
        val list = if (arr != null) (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i); Pair(o.getInt("id"), o.getString("name"))
        } else emptyList()
        Pair(currentId, list)
    } catch (_: Exception) { Pair(0, emptyList()) }
}

private suspend fun saveLvbIdToServer(lvbId: Int) = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/user/landesverband")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 8_000; readTimeout = 8_000
            setRequestProperty("Cookie", cookies); setRequestProperty("Content-Type", "application/json")
            outputStream.write(JSONObject().put("landesverband_id", lvbId).toString().toByteArray())
        }
        conn.responseCode; conn.disconnect()
    } catch (_: Exception) {}
}

// ─── Server-Sync ─────────────────────────────────────────────────────────────

private suspend fun syncDatennutzungToServer(
    perms: Map<String, Boolean>,
    values: Map<String, String>,
) = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: return@withContext
        val permsJson  = de.sags_mit_honig.shared.json.JSONObject(perms.mapValues { if (it.value) 1 else 0 })
        val valuesJson = de.sags_mit_honig.shared.json.JSONObject(values)
        val body = """{"perms":$permsJson,"values":$valuesJson}"""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/user/datennutzung")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 8000; readTimeout = 8000
            setRequestProperty("Cookie", cookies)
            setRequestProperty("Content-Type", "application/json")
            outputStream.write(body.toByteArray())
        }
        conn.responseCode; conn.disconnect()
    } catch (_: Exception) {}
}

private suspend fun loadDatennutzungFromServer(): Pair<Map<String, Boolean>, Map<String, String>> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: return@withContext Pair(emptyMap(), emptyMap())
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/user/datennutzung")
                .openConnection() as HttpURLConnection
            conn.apply { requestMethod = "GET"; connectTimeout = 8000; readTimeout = 8000; setRequestProperty("Cookie", cookies) }
            val raw = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val json   = JSONObject(raw)
            val permsJ = json.optJSONObject("perms")  ?: return@withContext Pair(emptyMap(), emptyMap())
            val valsJ  = json.optJSONObject("values") ?: JSONObject()
            val perms  = mutableMapOf<String, Boolean>()
            val vals   = mutableMapOf<String, String>()
            permsJ.keys().forEach { k -> perms[k] = permsJ.optBoolean(k, false) }
            valsJ.keys().forEach  { k -> vals[k]  = valsJ.optString(k, "") }
            Pair(perms, vals)
        } catch (_: Exception) { Pair(emptyMap(), emptyMap()) }
    }

// ─── Screen ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatennutzungScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var toggles      by remember { mutableStateOf(loadDatennutzungPrefs(context)) }
    var lvMitglied   by remember { mutableStateOf(loadDatennutzungString(context, KEY_LV_MITGLIED) == "1") }
    var lvName       by remember { mutableStateOf(loadDatennutzungString(context, KEY_LV_NAME)) }
    var lvExpanded   by remember { mutableStateOf(false) }
    var lvError      by remember { mutableStateOf(false) }
    var lvbOptions   by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var selectedLvbId by remember { mutableStateOf(0) }
    var lvbLoaded    by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (serverPerms, serverVals) = loadDatennutzungFromServer()
        if (serverPerms.isNotEmpty()) {
            val merged = toggles.toMutableMap()
            serverPerms.forEach { (k, v) ->
                if (k == KEY_LV_MITGLIED || k == KEY_LV_NAME) return@forEach
                merged[k] = v; saveDatennutzungToggle(context, k, v)
            }
            toggles = merged
        }
        serverVals[KEY_LV_MITGLIED]?.let { v ->
            lvMitglied = v == "1"; saveDatennutzungString(context, KEY_LV_MITGLIED, v)
        }
        serverVals[KEY_LV_NAME]?.let { v ->
            if (v.isNotBlank()) { lvName = v; saveDatennutzungString(context, KEY_LV_NAME, v) }
        }
        val (lvbId, opts) = loadLvbOptionsForDatennutzung()
        lvbOptions = opts
        selectedLvbId = lvbId
        lvbLoaded = true
        if (lvbId > 0) {
            lvMitglied = true
            opts.firstOrNull { it.first == lvbId }?.second?.let { name ->
                lvName = name; saveDatennutzungString(context, KEY_LV_NAME, name)
                saveDatennutzungString(context, KEY_LV_MITGLIED, "1")
            }
        }
    }

    fun syncAll() {
        val values = mapOf(KEY_LV_MITGLIED to if (lvMitglied) "1" else "0", KEY_LV_NAME to lvName)
        scope.launch { syncDatennutzungToServer(toggles, values) }
    }

    val groups = datenCategories.groupBy { it.group }

    Scaffold(topBar = { SmhTopBar(title = "Datennutzung", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        LazyColumn(
            modifier       = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Info-Karte
            item {
                Card(
                    colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Anonyme Datennutzung für Statistiken",
                            style      = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Hier legen Sie fest, ob sags-mit-honig.de ausgewählte Daten aus Ihrem Imkereibetrieb in vollständig anonymisierter und aggregierter Form für Preisvergleiche und Verbandsstatistiken nutzen darf. Es werden keinerlei personenbezogene Daten weitergegeben. Alle Freigaben sind freiwillig und jederzeit widerrufbar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            // Verbandsmitgliedschaft
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Verbandsmitgliedschaft",
                            style      = MaterialTheme.typography.titleSmall,
                            color      = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))

                        if (!lvbLoaded) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        } else if (lvbOptions.isEmpty()) {
                            Text(
                                "Noch kein Landesverband in der Plattform registriert. Sobald dein Landesverband einen Vereinszugang beantragt hat, kannst du dich hier zuordnen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                modifier          = Modifier.fillMaxWidth().clickable {
                                    val newVal = !lvMitglied
                                    lvMitglied = newVal
                                    if (!newVal) {
                                        selectedLvbId = 0; lvName = ""; lvError = false
                                        saveDatennutzungString(context, KEY_LV_MITGLIED, "0")
                                        saveDatennutzungString(context, KEY_LV_NAME, "")
                                        scope.launch { saveLvbIdToServer(0); syncAll() }
                                    } else {
                                        saveDatennutzungString(context, KEY_LV_MITGLIED, "1"); syncAll()
                                    }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Mitglied in einem Landesverband", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("Mitgliedschaft in einem DIB-Mitgliedsverband", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked         = lvMitglied,
                                    onCheckedChange = { v ->
                                        lvMitglied = v
                                        if (!v) {
                                            selectedLvbId = 0; lvName = ""; lvError = false
                                            saveDatennutzungString(context, KEY_LV_MITGLIED, "0")
                                            saveDatennutzungString(context, KEY_LV_NAME, "")
                                            scope.launch { saveLvbIdToServer(0); syncAll() }
                                        } else {
                                            saveDatennutzungString(context, KEY_LV_MITGLIED, "1"); syncAll()
                                        }
                                    },
                                )
                            }

                            if (lvMitglied) {
                                Spacer(Modifier.height(12.dp))
                                ExposedDropdownMenuBox(
                                    expanded        = lvExpanded,
                                    onExpandedChange = { lvExpanded = it },
                                ) {
                                    OutlinedTextField(
                                        value         = lvName.ifBlank { "" },
                                        onValueChange = {},
                                        readOnly      = true,
                                        label         = { Text("Mein Landesverband") },
                                        placeholder   = { Text("Bitte auswählen") },
                                        trailingIcon  = {
                                            Icon(if (lvExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                                        },
                                        isError   = lvError && lvName.isBlank(),
                                        modifier  = Modifier.menuAnchor().fillMaxWidth(),
                                        singleLine = true,
                                    )
                                    ExposedDropdownMenu(
                                        expanded        = lvExpanded,
                                        onDismissRequest = { lvExpanded = false },
                                    ) {
                                        lvbOptions.forEach { (id, name) ->
                                            DropdownMenuItem(
                                                text    = { Text(name, style = MaterialTheme.typography.bodySmall) },
                                                onClick = {
                                                    selectedLvbId = id; lvName = name
                                                    lvExpanded = false; lvError = false
                                                    saveDatennutzungString(context, KEY_LV_NAME, name)
                                                    saveDatennutzungString(context, KEY_LV_MITGLIED, "1")
                                                    scope.launch { saveLvbIdToServer(id); syncAll() }
                                                },
                                            )
                                        }
                                    }
                                }
                                if (lvError && lvName.isBlank()) {
                                    Text("Bitte wähle deinen Landesverband aus.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Kontaktfreigabe - eigenständige Zustimmung (keine anonyme Statistik, sondern
            // Sichtbarkeit mit Klarnamen), daher direkt nach der Verbandsmitgliedschaft und
            // außerhalb von datenCategories / "Alle Zustimmungen erteilen".
            item {
                val kontaktfreigabe = toggles[KEY_KONTAKTFREIGABE] ?: false
                Card(
                    modifier  = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    colors    = CardDefaults.cardColors(
                        containerColor = if (kontaktfreigabe) MaterialTheme.colorScheme.secondaryContainer
                                         else                  MaterialTheme.colorScheme.surface,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Row(
                        modifier          = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Kontaktfreigabe",
                                style      = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color      = if (kontaktfreigabe) MaterialTheme.colorScheme.onSecondaryContainer
                                             else                  MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Mein Vorname und Name sowie mein Imkerverein werden im Adressbuch für alle Appnutzer mit Vereinsfunktion sichtbar. Dadurch kann ich auch vereinsübergreifend ausgewählt und angeschrieben werden.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (kontaktfreigabe) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                                        else                  MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Switch(
                                checked         = kontaktfreigabe,
                                onCheckedChange = { v ->
                                    toggles = toggles + (KEY_KONTAKTFREIGABE to v)
                                    saveDatennutzungToggle(context, KEY_KONTAKTFREIGABE, v)
                                    syncAll()
                                },
                            )
                            Text(
                                if (kontaktfreigabe) "Freigegeben" else "Gesperrt",
                                fontSize = 9.sp,
                                color    = if (kontaktfreigabe) MaterialTheme.colorScheme.secondary
                                           else                 MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Alle Zustimmungen auf einmal erteilen (nur einschalten, kein Bulk-Widerruf)
            item {
                val alleFreigegeben = datenCategories.all { toggles[it.key] == true }
                Card(
                    modifier  = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Row(
                        modifier              = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Alle Zustimmungen erteilen",
                                style      = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "Aktiviert alle Datenfreigaben unten auf einmal. Einzelne Freigaben können weiterhin separat widerrufen werden.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked         = alleFreigegeben,
                            onCheckedChange = { v ->
                                // Bewusst nur in diese Richtung: damit lässt sich alles auf einmal
                                // freigeben, aber nicht alles auf einmal wieder sperren.
                                if (!v) return@Switch
                                if (lvMitglied && lvName.isBlank()) { lvError = true; return@Switch }
                                val updated = toggles.toMutableMap()
                                datenCategories.forEach { cat ->
                                    updated[cat.key] = true
                                    saveDatennutzungToggle(context, cat.key, true)
                                }
                                toggles = updated
                                syncAll()
                            },
                        )
                    }
                }
            }

            // Daten-Freigaben gruppiert
            groups.forEach { (groupName, items) ->
                item(key = "header-$groupName") {
                    Text(
                        groupName,
                        style    = MaterialTheme.typography.labelLarge,
                        color    = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                    HorizontalDivider(Modifier.padding(bottom = 8.dp))
                }
                items(items, key = { it.key }) { cat ->
                    val checked = toggles[cat.key] ?: false
                    Card(
                        modifier  = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors    = CardDefaults.cardColors(
                            containerColor = if (checked) MaterialTheme.colorScheme.secondaryContainer
                                             else         MaterialTheme.colorScheme.surface,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    ) {
                        Row(
                            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    cat.label,
                                    style      = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color      = if (checked) MaterialTheme.colorScheme.onSecondaryContainer
                                                 else         MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    cat.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (checked) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                                            else         MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Switch(
                                    checked         = checked,
                                    onCheckedChange = { v ->
                                        // Validierung: LV-Pflicht wenn Mitglied aber kein Verband gewählt
                                        if (v && lvMitglied && lvName.isBlank()) { lvError = true; return@Switch }
                                        toggles = toggles + (cat.key to v)
                                        saveDatennutzungToggle(context, cat.key, v)
                                        syncAll()
                                    },
                                )
                                Text(
                                    if (checked) "Freigegeben" else "Gesperrt",
                                    fontSize = 9.sp,
                                    color    = if (checked) MaterialTheme.colorScheme.secondary
                                               else         MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Alle Daten werden ausschließlich aggregiert und anonymisiert ausgewertet. Eine Identifizierung einzelner Betriebe ist nicht möglich.",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 32.dp),
                )
            }
        }
    }
}
