package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class LogFileEntry(
    val name: String,
    val dateLabel: String,
    val size: Long,
)

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024     -> "%.1f KB".format(bytes / 1_024.0)
    else               -> "$bytes B"
}

private suspend fun fetchLogFiles(): Pair<List<LogFileEntry>?, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/logfiles")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode
        val body = if (code == 200) conn.inputStream.bufferedReader().readText()
                   else conn.errorStream?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(body)
        if (!json.optBoolean("success")) return@withContext Pair(null, json.optString("error", "Fehler"))
        val arr = json.getJSONArray("files")
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LogFileEntry(
                name      = o.optString("name"),
                dateLabel = o.optString("dateLabel"),
                size      = o.optLong("size"),
            )
        }
        Pair(list, null)
    } catch (e: Exception) {
        Pair(null, "Verbindungsfehler: ${e.message}")
    }
}

private suspend fun fetchLogContent(name: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val encoded = URLEncoder.encode(name, "UTF-8")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/logfile/detail?name=$encoded")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            connectTimeout = 15_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode
        val body = if (code == 200) conn.inputStream.bufferedReader().readText()
                   else conn.errorStream?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(body)
        if (!json.optBoolean("success")) return@withContext Pair(null, json.optString("error", "Fehler"))
        Pair(json.optString("content"), null)
    } catch (e: Exception) {
        Pair(null, "Verbindungsfehler: ${e.message}")
    }
}

@Composable
fun LogfilesNativeScreen(onBack: () -> Unit) {
    var files      by remember { mutableStateOf<List<LogFileEntry>?>(null) }
    var isLoading  by remember { mutableStateOf(true) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }
    var openFile   by remember { mutableStateOf<LogFileEntry?>(null) }
    val scope      = rememberCoroutineScope()

    fun loadList() {
        scope.launch {
            isLoading = true; errorMsg = null
            val (result, err) = fetchLogFiles()
            files = result; errorMsg = err; isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadList() }

    // Detail-Ansicht
    openFile?.let { entry ->
        LogfileDetailScreen(
            entry   = entry,
            onBack  = { openFile = null },
        )
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Logfiles",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    IconButton(onClick = { loadList() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Aktualisieren")
                    }
                },
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                errorMsg != null -> Text(
                    text     = errorMsg!!,
                    color    = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
                files.isNullOrEmpty() -> Text(
                    text     = "Keine Logfiles gefunden",
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    contentPadding      = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(files!!, key = { it.name }) { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { openFile = entry },
                        ) {
                            Row(
                                modifier            = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment   = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text       = entry.name,
                                        fontWeight = FontWeight.Medium,
                                        style      = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text  = entry.dateLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text  = formatSize(entry.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogfileDetailScreen(entry: LogFileEntry, onBack: () -> Unit) {
    var content      by remember { mutableStateOf<String?>(null) }
    var isLoading    by remember { mutableStateOf(true) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var showSearch   by remember { mutableStateOf(false) }
    var searchQuery  by remember { mutableStateOf("") }
    val scope        = rememberCoroutineScope()

    LaunchedEffect(entry.name) {
        isLoading = true; errorMsg = null
        val (text, err) = fetchLogContent(entry.name)
        content = text; errorMsg = err; isLoading = false
    }

    val allLines = remember(content) { content?.split("\n") ?: emptyList() }
    val displayedLines = remember(allLines, searchQuery) {
        if (searchQuery.isBlank()) allLines
        else allLines.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (showSearch) {
                        OutlinedTextField(
                            value         = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder   = { Text("Klartextsuche…") },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(entry.name, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (showSearch) { showSearch = false; searchQuery = "" } else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    if (showSearch) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Suche leeren")
                            }
                        }
                    } else {
                        IconButton(onClick = { showSearch = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Suchen")
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (showSearch && searchQuery.isNotBlank() && !isLoading && errorMsg == null) {
                Text(
                    text     = "${displayedLines.size} von ${allLines.size} Zeilen",
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    errorMsg != null -> Text(
                        text     = errorMsg!!,
                        color    = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                    displayedLines.isEmpty() && searchQuery.isNotBlank() -> Text(
                        text     = "Keine Treffer für \"$searchQuery\"",
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                    else -> {
                        val scrollState = rememberScrollState()
                        Text(
                            text       = displayedLines.joinToString("\n"),
                            fontFamily = FontFamily.Monospace,
                            fontSize   = 11.sp,
                            lineHeight = 16.sp,
                            modifier   = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}
