package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.web.PlatformPdfScreen
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class EmailArchivFolder(
    val name: String,
    val dateLabel: String,
    val count: Int,
)

private data class EmailArchivFile(
    val name: String,
    val dateLabel: String,
    val size: Long,
)

private fun formatArchivSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024     -> "%.1f KB".format(bytes / 1_024.0)
    else               -> "$bytes B"
}

private suspend fun fetchEmailArchivFolders(): Pair<List<EmailArchivFolder>?, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/emailarchiv")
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
        val arr = json.getJSONArray("folders")
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            EmailArchivFolder(
                name      = o.optString("name"),
                dateLabel = o.optString("dateLabel"),
                count     = o.optInt("count"),
            )
        }
        Pair(list, null)
    } catch (e: Exception) {
        Pair(null, "Verbindungsfehler: ${e.message}")
    }
}

private suspend fun fetchEmailArchivFiles(date: String): Pair<List<EmailArchivFile>?, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val encoded = URLEncoder.encode(date, "UTF-8")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/emailarchiv/detail?date=$encoded")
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
            EmailArchivFile(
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

@Composable
fun EmailArchivNativeScreen(onBack: () -> Unit) {
    var folders   by remember { mutableStateOf<List<EmailArchivFolder>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var openFolder by remember { mutableStateOf<EmailArchivFolder?>(null) }
    val scope     = rememberCoroutineScope()

    fun loadList() {
        scope.launch {
            isLoading = true; errorMsg = null
            val (result, err) = fetchEmailArchivFolders()
            folders = result; errorMsg = err; isLoading = false
        }
    }

    LaunchedEffect(Unit) { loadList() }

    openFolder?.let { folder ->
        EmailArchivFilesScreen(
            folder = folder,
            onBack = { openFolder = null },
        )
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "E-Mail-Archiv",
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
                folders.isNullOrEmpty() -> Text(
                    text     = "Kein E-Mail-Archiv vorhanden",
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    contentPadding      = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(folders!!, key = { it.name }) { folder ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { openFolder = folder },
                        ) {
                            Row(
                                modifier              = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment     = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text       = folder.dateLabel,
                                    fontWeight = FontWeight.Medium,
                                    style      = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text  = "${folder.count} E-Mail${if (folder.count == 1) "" else "s"}",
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

@Composable
private fun EmailArchivFilesScreen(folder: EmailArchivFolder, onBack: () -> Unit) {
    var files     by remember { mutableStateOf<List<EmailArchivFile>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var openFile  by remember { mutableStateOf<EmailArchivFile?>(null) }
    val scope     = rememberCoroutineScope()

    LaunchedEffect(folder.name) {
        isLoading = true; errorMsg = null
        val (result, err) = fetchEmailArchivFiles(folder.name)
        files = result; errorMsg = err; isLoading = false
    }

    openFile?.let { file ->
        val url = "https://www.sags-mit-honig.de/index.php/smh-app/emailarchiv/pdf" +
            "?date=${URLEncoder.encode(folder.name, "UTF-8")}&name=${URLEncoder.encode(file.name, "UTF-8")}"
        PlatformPdfScreen(title = file.name, url = url, onBack = { openFile = null })
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = folder.dateLabel, canNavigateBack = true, onNavigateBack = onBack) }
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
                    text     = "Keine E-Mails an diesem Tag",
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    contentPadding      = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(files!!, key = { it.name }) { file ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { openFile = file },
                        ) {
                            Row(
                                modifier              = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment     = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text       = file.name,
                                        fontWeight = FontWeight.Medium,
                                        style      = MaterialTheme.typography.bodySmall,
                                        maxLines   = 2,
                                    )
                                    Text(
                                        text  = file.dateLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text  = formatArchivSize(file.size),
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
