package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class FileTransferEntry(
    val id: Int,
    val userId: Int,
    val type: String,        // "UPLOAD" | "DOWNLOAD" | "DELETE"
    val filename: String,
    val route: String,
    val ipAddress: String,
    val createdAt: String,
    val userName: String,
    val email: String,
)

private suspend fun fetchFileTransferLog(offset: Int = 0): Pair<List<FileTransferEntry>?, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/file-transfer-log?limit=200&offset=$offset")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            val body = (if (code < 400) conn.inputStream else conn.errorStream ?: conn.inputStream)
                .bufferedReader().readText()
            conn.disconnect()
            if (body.isBlank()) return@withContext Pair(null, "Leere Antwort (HTTP $code)")
            val json = JSONObject(body)
            if (!json.optBoolean("success")) return@withContext Pair(null, json.optString("error", "Fehler"))
            val arr = json.getJSONArray("entries")
            val list = (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i)
                FileTransferEntry(
                    id        = e.optInt("id"),
                    userId    = e.optInt("userId"),
                    type      = e.optString("type"),
                    filename  = e.optString("filename"),
                    route     = e.optString("route"),
                    ipAddress = e.optString("ipAddress"),
                    createdAt = e.optString("createdAt"),
                    userName  = e.optString("userName").trim(),
                    email     = e.optString("email"),
                )
            }
            Pair(list, null)
        } catch (e: Exception) { Pair(null, e.message) }
    }

@Composable
fun FileTransferLogScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<FileTransferEntry>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error   by remember { mutableStateOf<String?>(null) }
    val snack   = remember { SnackbarHostState() }

    fun load() {
        scope.launch {
            loading = true; error = null
            val (data, err) = fetchFileTransferLog()
            entries = data
            error   = err
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    Scaffold(
        topBar = {
            SmhTopBar(
                title             = "Dateiübertragungen",
                canNavigateBack   = true,
                onNavigateBack    = onBack,
                actions = {
                    IconButton(onClick = { load() }) {
                        Icon(Icons.Default.Refresh, "Aktualisieren",
                            tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                    Text("Tabelle noch nicht angelegt? Bitte erst DB-Setup-Button (↑) tippen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { load() }) { Text("Erneut versuchen") }
                }
            }
            entries.isNullOrEmpty() -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Noch keine Einträge vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    Text("${entries!!.size} Einträge (neueste zuerst)",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(entries!!, key = { it.id }) { entry ->
                    FileTransferEntryCard(entry)
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun FileTransferEntryCard(entry: FileTransferEntry) {
    val typeColor = when (entry.type) { "UPLOAD" -> Color(0xFF1565C0); "DELETE" -> Color(0xFFC62828); else -> Color(0xFF2E7D32) }
    val typeIcon  = when (entry.type) { "UPLOAD" -> Icons.Default.CloudUpload; "DELETE" -> Icons.Default.Delete; else -> Icons.Default.CloudDownload }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(typeIcon, null, Modifier.size(22.dp).padding(top = 2.dp), tint = typeColor)

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically,
                modifier              = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    color = typeColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        entry.type,
                        Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        fontSize    = 10.sp,
                        fontWeight  = FontWeight.Bold,
                        color       = typeColor,
                    )
                }
                Text(deDate(entry.createdAt), fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(entry.filename,
                style      = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color      = MaterialTheme.colorScheme.onSurface,
                maxLines   = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val name = entry.userName.ifBlank { "User ${entry.userId}" }
                Text(name, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary)
                Text("·", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(entry.ipAddress, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (entry.route.isNotBlank()) {
                Text(entry.route, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
        }
    }
}
