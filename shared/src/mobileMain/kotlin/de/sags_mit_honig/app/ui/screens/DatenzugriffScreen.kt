package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

private data class DataCategory(
    val key: String,
    val label: String,
    val description: String,
    val group: String,
)

private val dataCategories = listOf(
    DataCategory("voelker_anzahl",       "Völkerzahlen",              "Anzahl Ihrer Bienenvölker je Stand und Saison",                  "Betriebsdaten"),
    DataCategory("staende",              "Bienenstände",              "Anzahl und Standorte Ihrer Bienenstände (ohne GPS-Koordinaten)", "Betriebsdaten"),
    DataCategory("staende_gps",          "Standort-Koordinaten",      "Genaue GPS-Position Ihrer Bienenstände",                        "Betriebsdaten"),
    DataCategory("betriebsgroesse",      "Betriebsgröße",             "Gesamtanzahl Ihrer Völker als Betriebskenngröße",               "Betriebsdaten"),
    DataCategory("rassen",               "Rassenverteilung",          "Welche Bienenrassen (Carnica, Buckfast, …) Sie halten",         "Betriebsdaten"),
    DataCategory("ernte_kg",             "Erntemenge (kg)",           "Erntegewicht je Ernte und Volk",                               "Ernte & Qualität"),
    DataCategory("ernte_wassergehalt",   "Wassergehalt",              "Wassergehalt-Messwerte je Ernte und Volk",                     "Ernte & Qualität"),
    DataCategory("trachten",             "Trachten & Honigsorten",    "Blüten-, Wald- oder Trachthonig-Anteile",                      "Ernte & Qualität"),
    DataCategory("varroa_mittel",        "Behandlungsmittel",         "Eingesetzte Varroabehandlungsmittel und Methoden",             "Tiergesundheit"),
    DataCategory("varroa_haeufigkeit",   "Behandlungshäufigkeit",     "Anzahl Behandlungen je Saison und Volk",                      "Tiergesundheit"),
    DataCategory("winterverluste",       "Winterverluste",            "Anzahl Völker, die die Überwinterung nicht überlebt haben",   "Tiergesundheit"),
    DataCategory("krankheiten",          "Krankheitsmeldungen",       "Gemeldete Krankheitsereignisse (anonymisiert)",               "Tiergesundheit"),
    DataCategory("schwaerme",            "Schwarmgeschehen",          "Anzahl Schwärme je Saison und Stand",                         "Betriebsgeschehen"),
    DataCategory("wanderimkerei",        "Wanderimkerei",             "Standwechsel und besuchte Trachten",                          "Betriebsgeschehen"),
    DataCategory("nachwuchs",            "Nachzucht & Zucht",         "Aufgezogene Königinnen und Ableger",                          "Betriebsgeschehen"),
)

private const val PREFS_NAME = "datenzugriff"

private fun loadPrefs(context: Context): Map<String, Boolean> {
    val prefs = sharedPreferences(PREFS_NAME)
    return dataCategories.associate { it.key to prefs.getBoolean(it.key, false) }
}

private fun saveToggle(context: Context, key: String, value: Boolean) {
    sharedPreferences(PREFS_NAME)
        .edit().putBoolean(key, value).apply()
}

private suspend fun syncToServer(key: String, value: Boolean) = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: return@withContext
        val body = """{"perms":{"$key":$value}}"""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/lvb/datenzugriff")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 8000; readTimeout = 8000
            setRequestProperty("Cookie", cookies)
            setRequestProperty("Content-Type", "application/json")
            outputStream.write(body.toByteArray())
        }
        conn.responseCode
        conn.disconnect()
    } catch (_: Exception) {}
}

private suspend fun loadFromServer(): Map<String, Boolean> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: return@withContext emptyMap()
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/lvb/datenzugriff")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 8000; readTimeout = 8000
            setRequestProperty("Cookie", cookies)
        }
        val raw = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val json = JSONObject(raw)
        val perms = json.optJSONObject("perms") ?: return@withContext emptyMap()
        val result = mutableMapOf<String, Boolean>()
        perms.keys().forEach { key -> result[key] = perms.optBoolean(key, false) }
        result
    } catch (_: Exception) { emptyMap() }
}

@Composable
fun DatenzugriffScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    var toggles by remember { mutableStateOf(loadPrefs(context)) }

    LaunchedEffect(Unit) {
        val serverPerms = loadFromServer()
        if (serverPerms.isNotEmpty()) {
            val merged = toggles.toMutableMap()
            serverPerms.forEach { (k, v) ->
                merged[k] = v
                saveToggle(context, k, v)
            }
            toggles = merged
        }
    }

    val groups = dataCategories.groupBy { it.group }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Datenzugriff", canNavigateBack = true, onNavigateBack = onBack)
        },
    ) { padding ->
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text       = "Datenfreigabe für Imkerverbände",
                            style      = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text  = "Hier legen Sie fest, welche Ihrer Daten dem zuständigen Landesverband für Auswertungen zur Verfügung gestellt werden dürfen. Alle Freigaben sind freiwillig, jederzeit widerrufbar und werden ausschließlich aggregiert und anonymisiert ausgewertet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            groups.forEach { (groupName, items) ->
                item(key = "header-$groupName") {
                    Text(
                        text     = groupName,
                        style    = MaterialTheme.typography.labelLarge,
                        color    = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                    HorizontalDivider(Modifier.padding(bottom = 8.dp))
                }
                items(items, key = { it.key }) { cat ->
                    val checked = toggles[cat.key] ?: false
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        colors   = CardDefaults.cardColors(
                            containerColor = if (checked)
                                MaterialTheme.colorScheme.secondaryContainer
                            else
                                MaterialTheme.colorScheme.surface,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    ) {
                        Row(
                            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text       = cat.label,
                                    style      = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color      = if (checked)
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    else
                                        MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text  = cat.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (checked)
                                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Switch(
                                    checked         = checked,
                                    onCheckedChange = { v ->
                                        toggles = toggles + (cat.key to v)
                                        saveToggle(context, cat.key, v)
                                        scope.launch { syncToServer(cat.key, v) }
                                    },
                                )
                                Text(
                                    text     = if (checked) "Freigegeben" else "Gesperrt",
                                    fontSize = 9.sp,
                                    color    = if (checked)
                                        MaterialTheme.colorScheme.secondary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    text     = "Ihre Einstellungen werden lokal gespeichert und mit dem Verbandsserver synchronisiert.",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 32.dp),
                )
            }
        }
    }
}
