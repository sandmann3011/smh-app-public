package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class LvbInfo(val id: Int, val name: String)

private suspend fun loadLvbList(): List<LvbInfo> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/lvb/list")
            .openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        if (!json.optBoolean("success")) return@withContext emptyList()
        val arr = json.getJSONArray("lvbs")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LvbInfo(id = o.getInt("id"), name = o.getString("name"))
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun loadKommunikationVereinFlag(): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/user/datennutzung")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optJSONObject("perms")?.optBoolean("kommunikation_verein", false) ?: false
    } catch (e: Exception) { false }
}

@Composable
fun LvbScreen(userRole: UserRole, onLogout: () -> Unit) {
    var activeItem           by remember { mutableStateOf<MenuItem?>(null) }
    var kommunikationErlaubt by remember { mutableStateOf(false) }
    var lvbList              by remember { mutableStateOf<List<LvbInfo>>(emptyList()) }
    var pickerDone           by remember { mutableStateOf(false) }
    var listLoaded           by remember { mutableStateOf(false) }

    val isAdmin = userRole == UserRole.ADMIN

    LaunchedEffect(Unit) {
        kommunikationErlaubt = loadKommunikationVereinFlag()
        if (isAdmin) {
            lvbList = loadLvbList()
            listLoaded = true
            if (UserSessionState.activeLvbAntragId != 0) pickerDone = true
        } else {
            lvbList = loadLvbList()
            listLoaded = true
            if (UserSessionState.activeLvbAntragId == 0 && lvbList.size == 1) {
                UserSessionState.activeLvbAntragId = lvbList[0].id
                UserSessionState.activeLvbName     = lvbList[0].name
            }
            pickerDone = true
        }
    }

    // Admin: Picker zeigen bis Auswahl getroffen
    if (isAdmin && !pickerDone) {
        if (!listLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        LvbPickerScreen(
            lvbs     = lvbList,
            current  = UserSessionState.activeLvbAntragId,
            onSelect = { lvb ->
                UserSessionState.activeLvbAntragId = lvb.id
                UserSessionState.activeLvbName     = lvb.name
                pickerDone = true
            },
            onLogout = onLogout,
        )
        return
    }

    val lvbAntragId = UserSessionState.activeLvbAntragId
    val lvbName     = UserSessionState.activeLvbName

    val visibleItems = remember(kommunikationErlaubt) {
        if (kommunikationErlaubt) NavTabs.lvb
        else NavTabs.lvb.filter { it.group != "Kommunikation" }
    }

    activeItem?.let { item ->
        val url = item.url
        when {
            url == "native://lvb/digbeitritt" -> {
                LvbDigitalerBeitrittScreen(lvbAntragId = lvbAntragId, onBack = { activeItem = null })
                return
            }
            url == "native://lvb/chat" -> {
                LvbNachrichtenScreen(lvbAntragId = lvbAntragId, onBack = { activeItem = null })
                return
            }
            url.startsWith("native://lvb/msg/") -> {
                val ziel = url.removePrefix("native://lvb/msg/")
                LvbKommunikationScreen(initialZielgruppe = ziel, onBack = { activeItem = null })
                return
            }
            url == "native://lvb/stats/karte" -> {
                val mapUrl = "https://www.sags-mit-honig.de/index.php/smh-app/lvb/karte"
                PlatformWebViewScreen(title = "Verbandskarte", url = mapUrl, onBack = { activeItem = null }, enableZoom = true)
                return
            }
            url.startsWith("native://lvb/stats/") -> {
                val type = url.removePrefix("native://lvb/stats/")
                LvbStatisticsScreen(
                    initialType  = type,
                    lvbAntragId  = lvbAntragId,
                    onBack       = { activeItem = null },
                )
                return
            }
            url == "native://lvb/veranstaltungen" -> {
                LvbVeranstaltungenScreen(onBack = { activeItem = null })
                return
            }
            else -> {
                PlatformWebViewScreen(title = item.label, url = url, onBack = { activeItem = null }, onLogout = onLogout)
                return
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title    = "Landesverband",
                subtitle = lvbName.ifBlank { null },
                canNavigateBack = false,
                actions = {
                    if (isAdmin) {
                        TextButton(onClick = {
                            pickerDone = false
                            UserSessionState.activeLvbAntragId = 0
                            UserSessionState.activeLvbName     = ""
                        }) { Text("Wechseln") }
                    }
                },
            )
        },
    ) { padding ->
        MenuList(
            items       = visibleItems,
            onItemClick = { activeItem = it },
            modifier    = Modifier.padding(padding),
        )
    }
}

@Composable
private fun LvbPickerScreen(
    lvbs:     List<LvbInfo>,
    current:  Int,
    onSelect: (LvbInfo) -> Unit,
    onLogout: () -> Unit,
) {
    Scaffold(
        topBar = { SmhTopBar(title = "Landesverband wählen", canNavigateBack = false) }
    ) { padding ->
        LazyColumn(
            modifier            = Modifier.fillMaxSize().padding(padding),
            contentPadding      = PaddingValues(vertical = 8.dp),
        ) {
            item {
                Text(
                    "Für welchen Landesverband möchtest du die Statistiken anzeigen?",
                    style    = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
            items(lvbs) { lvb ->
                val isSelected = lvb.id == current
                ListItem(
                    headlineContent = {
                        Text(
                            lvb.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingContent = {
                        Icon(
                            Icons.Default.LocationCity,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(lvb) },
                )
                HorizontalDivider()
            }
            if (lvbs.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Keine Landesverbände vorhanden.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
