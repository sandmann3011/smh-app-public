package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class PriceComparisonData(
    val own250: Int?,
    val own500: Int?,
    val region250: Int?,
    val region500: Int?,
    val own250count: Int,
    val own500count: Int,
    val dealerCount: Int,
    val radius: Int?,
    val canInspect: Boolean,
)

private sealed interface PriceCompResult {
    object NoFreigabe : PriceCompResult
    data class Success(val data: PriceComparisonData) : PriceCompResult
}

private suspend fun loadPriceComparison(): PriceCompResult =
    withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/preisvergleich")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 12000
        conn.readTimeout    = 12000
        conn.setRequestProperty("Cookie", cookies)
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val jsonStart = raw.indexOf("{")
        val json = JSONObject(if (jsonStart >= 0) raw.substring(jsonStart) else raw)
        if (json.optString("error") == "freigabe_fehlt") return@withContext PriceCompResult.NoFreigabe
        if (json.has("error")) throw Exception(json.getString("error"))
        PriceCompResult.Success(PriceComparisonData(
            own250      = if (json.isNull("own250"))    null else json.getInt("own250"),
            own500      = if (json.isNull("own500"))    null else json.getInt("own500"),
            region250   = if (json.isNull("region250")) null else json.getInt("region250"),
            region500   = if (json.isNull("region500")) null else json.getInt("region500"),
            own250count = json.optInt("own250count"),
            own500count = json.optInt("own500count"),
            dealerCount = json.optInt("dealerCount"),
            radius      = if (json.isNull("radius")) null else json.getInt("radius"),
            canInspect  = json.optBoolean("canInspect"),
        ))
    }

@Composable
fun PriceComparisonScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var loading  by remember { mutableStateOf(true) }
    var freigabe by remember { mutableStateOf(true) }
    var data     by remember { mutableStateOf<PriceComparisonData?>(null) }
    var error    by remember { mutableStateOf<String?>(null) }
    var showDetails by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true; error = null
            try {
                when (val result = loadPriceComparison()) {
                    is PriceCompResult.NoFreigabe -> { freigabe = false; data = null }
                    is PriceCompResult.Success    -> { freigabe = true;  data = result.data }
                }
            } catch (e: Exception) { error = e.message }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (showDetails) {
        PreisvergleichDetailScreen(onBack = { showDetails = false })
        return
    }

    Scaffold(topBar = {
        SmhTopBar(title = "Preisvergleich", canNavigateBack = true, onNavigateBack = onBack, actions = {
            // Nur Admins: Rechenweg nachvollziehen, andere Regionen prüfen
            if (data?.canInspect == true) IconButton(onClick = { showDetails = true }) {
                Icon(Icons.Default.Analytics, contentDescription = "Berechnung nachvollziehen", tint = MaterialTheme.colorScheme.onPrimary)
            }
        })
    }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(top = 64.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            if (!freigabe) {
                FreigabeHinweis()
                return@Column
            }

            error?.let {
                Text("Fehler: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
                TextButton(onClick = { reload() }) { Text("Erneut versuchen") }
                return@Column
            }

            data?.let { d ->
                val regionLabel = if (d.radius != null) "Ø Umkreis ${d.radius} km (${d.dealerCount} Händler)" else "Ø alle Händler (${d.dealerCount})"

                Text("Eigene Preise im Vergleich", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(regionLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 16.dp))

                PriceCompRow(
                    label    = "500 g Glas",
                    ownPrice = d.own500,
                    regPrice = d.region500,
                    ownCount = d.own500count,
                )
                Spacer(Modifier.height(12.dp))
                PriceCompRow(
                    label    = "250 g Glas",
                    ownPrice = d.own250,
                    regPrice = d.region250,
                    ownCount = d.own250count,
                )

                Spacer(Modifier.height(24.dp))
                Text(
                    "Preise in Cent. Nur Händler mit erteilter Preisfreigabe in der Datennutzung werden im Vergleich berücksichtigt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FreigabeHinweis() {
    val hinweis: String = "Um den Preisvergleich zu nutzen, aktiviere unter Konto > Datenschutz > Datennutzung " +
        "die Freigabe fuer Honigverkaufspreise. Nur dann wird dieser Vergleich berechnet " +
        "und deine Preise fliessen anonym in den Regionalschnitt ein."
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Freigabe erforderlich", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Text(text = hinweis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PriceCompRow(label: String, ownPrice: Int?, regPrice: Int?, ownCount: Int) {
    val diff = if (ownPrice != null && regPrice != null) ownPrice - regPrice else null
    val diffColor = when {
        diff == null     -> Color.Unspecified
        diff > 0         -> MaterialTheme.colorScheme.error
        diff < 0         -> Color(0xFF2E7D32)
        else             -> MaterialTheme.colorScheme.onSurface
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PriceCell(
                    title = "Dein Preis",
                    value = ownPrice?.let { "${it} ct" } ?: "–",
                    sub   = if (ownCount > 1) "$ownCount Produkte" else null,
                )
                PriceCell(
                    title = "Region Ø",
                    value = regPrice?.let { "${it} ct" } ?: "–",
                )
                if (diff != null) {
                    PriceCell(
                        title     = "Differenz",
                        value     = "${if (diff > 0) "+" else ""}${diff} ct",
                        valueColor = diffColor,
                        sub       = when {
                            diff > 0 -> "teurer"
                            diff < 0 -> "günstiger"
                            else     -> "gleich"
                        },
                    )
                }
            }

            if (ownPrice != null && regPrice != null) {
                Spacer(Modifier.height(10.dp))
                PriceBar(ownPrice = ownPrice, regPrice = regPrice)
            }
        }
    }
}

@Composable
private fun PriceCell(title: String, value: String, sub: String? = null, valueColor: Color = Color.Unspecified) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(100.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = valueColor, textAlign = TextAlign.Center)
        sub?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun PriceBar(ownPrice: Int, regPrice: Int) {
    val max = maxOf(ownPrice, regPrice).toFloat()
    val ownFrac = ownPrice / max
    val regFrac = regPrice / max
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Du", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
            Box(modifier = Modifier.height(16.dp).fillMaxWidth(ownFrac)) {
                Surface(color = primary, modifier = Modifier.fillMaxSize(), shape = MaterialTheme.shapes.small) {}
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Region", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
            Box(modifier = Modifier.height(16.dp).fillMaxWidth(regFrac)) {
                Surface(color = secondary, modifier = Modifier.fillMaxSize(), shape = MaterialTheme.shapes.small) {}
            }
        }
    }
}
