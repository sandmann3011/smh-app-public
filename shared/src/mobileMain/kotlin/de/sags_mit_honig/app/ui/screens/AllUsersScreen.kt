package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AllUsersRepository
import de.sags_mit_honig.app.utils.AllUsersResult
import de.sags_mit_honig.app.utils.AppUser
import de.sags_mit_honig.app.utils.UserDetailRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun roleLabel(r: String) = when (r.uppercase()) {
    "ADMIN"  -> "Admin"
    "DEALER" -> "Händler"
    "USER"   -> "Nutzer"
    "GUEST"  -> "Gast"
    else     -> r
}

@Composable
private fun roleColors(r: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (r.uppercase()) {
        "ADMIN"  -> cs.errorContainer to cs.onErrorContainer
        "DEALER" -> cs.primaryContainer to cs.onPrimaryContainer
        else     -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "active"   -> cs.tertiaryContainer to cs.onTertiaryContainer
        "inactive" -> cs.errorContainer to cs.onErrorContainer
        else       -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

private fun initials(username: String): String {
    return username.take(2).uppercase()
}

@Composable
private fun UserFilterMenu(
    allStatuses:    List<String>,
    selectedStatuses: Set<String>,
    onToggleStatus: (String) -> Unit,
    allRoles:       List<String>,
    selectedRoles:  Set<String>,
    onToggleRole:   (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val activeFilters = (allStatuses - selectedStatuses).size + (allRoles - selectedRoles).size

    Box {
        BadgedBox(
            badge = { if (activeFilters > 0) Badge { Text("$activeFilters") } },
        ) {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Outlined.FilterList, contentDescription = "Filter")
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            // Status-Sektion
            if (allStatuses.size > 1) {
                Text(
                    text     = "Status",
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                HorizontalDivider()
                allStatuses.forEach { s ->
                    val checked = s in selectedStatuses
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Checkbox(checked = checked, onCheckedChange = null,
                                    modifier = androidx.compose.ui.Modifier.size(20.dp))
                                Text(s.replaceFirstChar { it.uppercase() })
                            }
                        },
                        onClick = { onToggleStatus(s) },
                    )
                }
            }
            // Rollen-Sektion
            if (allRoles.size > 1) {
                if (allStatuses.size > 1) HorizontalDivider()
                Text(
                    text     = "Rolle",
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                HorizontalDivider()
                allRoles.forEach { r ->
                    val checked = r in selectedRoles
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Checkbox(checked = checked, onCheckedChange = null,
                                    modifier = androidx.compose.ui.Modifier.size(20.dp))
                                Text(roleLabel(r))
                            }
                        },
                        onClick = { onToggleRole(r) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllUsersScreen(onBack: () -> Unit, onNavigateToCustomer: (() -> Unit)? = null) {
    val scope     = rememberCoroutineScope()
    var result    by remember { mutableStateOf<AllUsersResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading      by remember { mutableStateOf(true) }
    var query          by remember { mutableStateOf("") }
    var selectedStatuses by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedRoles    by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedUserId by remember { mutableStateOf<Int?>(null) }
    var reloadTrigger  by remember { mutableStateOf(0) }
    var confirmDelete  by remember { mutableStateOf<AppUser?>(null) }
    var snackMsg       by remember { mutableStateOf<String?>(null) }

    if (selectedUserId != null) {
        UserDetailScreen(
            userId    = selectedUserId!!,
            onBack    = { selectedUserId = null },
            onDeleted = {
                selectedUserId = null
                reloadTrigger++
            },
            onNavigateToCustomer = if (onNavigateToCustomer != null) {{
                selectedUserId = null
                onNavigateToCustomer()
            }} else null,
        )
        return
    }

    LaunchedEffect(reloadTrigger) {
        when (val r = AllUsersRepository.load()) {
            is AllUsersResult.Success -> {
                result = r
                // Alle Werte initial selektiert (= kein Filter aktiv)
                selectedStatuses = r.users.map { it.status.lowercase() }.toSet()
                selectedRoles    = r.users.map { it.userRights.uppercase() }.toSet()
            }
            is AllUsersResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    val allStatuses = remember(result) {
        result?.users?.map { it.status.lowercase() }?.distinct()?.sorted() ?: emptyList()
    }
    val allRoles = remember(result) {
        result?.users?.map { it.userRights.uppercase() }?.distinct()?.sorted() ?: emptyList()
    }

    val filtered = remember(result, query, selectedStatuses, selectedRoles) {
        result?.users?.filter { u ->
            val matchesQuery = if (query.isBlank()) true else {
                val q = query.trim().lowercase()
                u.id.toString().contains(q) ||
                u.username.lowercase().contains(q) ||
                u.email.lowercase().contains(q) ||
                u.customerNumber.lowercase().contains(q) ||
                roleLabel(u.userRights).lowercase().contains(q) ||
                u.userRights.lowercase().contains(q) ||
                u.status.lowercase().contains(q)
            }
            val matchesStatus = selectedStatuses.isEmpty() || u.status.lowercase() in selectedStatuses
            val matchesRole   = selectedRoles.isEmpty()    || u.userRights.uppercase() in selectedRoles
            matchesQuery && matchesStatus && matchesRole
        } ?: emptyList()
    }

    // Bestätigungsdialog vor dem Löschen
    confirmDelete?.let { user ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title   = { Text("Nutzer löschen") },
            text    = { Text("Nutzer \"${user.username}\" (${user.email}) wirklich löschen? Diese Aktion kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = user; confirmDelete = null
                        scope.launch {
                            val ok = UserDetailRepository.deleteUser(target.id)
                            if (ok) { reloadTrigger++ }
                            else snackMsg = "Löschen fehlgeschlagen."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Alle Nutzer",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    UserFilterMenu(
                        allStatuses       = allStatuses,
                        selectedStatuses  = selectedStatuses,
                        onToggleStatus    = { s ->
                            selectedStatuses = if (s in selectedStatuses) selectedStatuses - s else selectedStatuses + s
                        },
                        allRoles          = allRoles,
                        selectedRoles     = selectedRoles,
                        onToggleRole      = { r ->
                            selectedRoles = if (r in selectedRoles) selectedRoles - r else selectedRoles + r
                        },
                    )
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier            = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Nutzer konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Nutzer suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Text(
                            text     = "${filtered.size} Nutzer",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    items(filtered, key = { it.id }) { user ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    confirmDelete = user; true
                                } else false
                            }
                        )
                        SwipeToDismissBox(
                            state                      = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent          = {
                                val swiping = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                                val color by animateColorAsState(
                                    if (swiping) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surface,
                                    label = "swipeBg",
                                )
                                Box(
                                    Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    if (swiping) Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Löschen",
                                        tint     = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            },
                        ) {
                            UserCard(user, onClick = { selectedUserId = user.id })
                        }
                    }
                }
            }
            snackMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { snackMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

/** Bereits geladene Profilbilder (pro URL), damit Listen beim Scrollen nicht neu laden. */
private val userAvatarCache = mutableMapOf<String, Bitmap?>()

@Composable
private fun UserAvatar(userId: Int, username: String, size: Int = 38) {
    val url = "$BASE_URL/smh-app/profilePicture?userId=$userId"
    val bitmap by produceState<Bitmap?>(
        initialValue = userAvatarCache[url],
        key1 = userId,
    ) {
        if (!userAvatarCache.containsKey(url)) {
            value = withContext(Dispatchers.IO) {
                try {
                    val cookies = CookieManager.getInstance()
                        .getCookie("https://www.sags-mit-honig.de") ?: ""
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.apply { connectTimeout = 6_000; readTimeout = 6_000; setRequestProperty("Cookie", cookies) }
                    if (conn.responseCode != 200) { conn.disconnect(); null }
                    else { val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }; conn.disconnect(); bmp }
                } catch (_: Exception) { null }
            }
            userAvatarCache[url] = value
        }
    }
    Surface(
        shape    = CircleShape,
        color    = if (bitmap != null) androidx.compose.ui.graphics.Color.Transparent
                   else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(size.dp),
    ) {
        if (bitmap != null) {
            Image(
                bitmap             = bitmap!!.asImageBitmap(),
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                modifier           = Modifier.size(size.dp).clip(CircleShape),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                if (username.isNotEmpty()) {
                    Text(
                        text       = initials(username),
                        style      = MaterialTheme.typography.labelMedium,
                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                } else {
                    Icon(Icons.Default.Person, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size((size * 0.55f).dp))
                }
            }
        }
    }
}

@Composable
private fun UserCard(user: AppUser, onClick: () -> Unit) {
    val (roleBg, roleFg) = roleColors(user.userRights)
    val (statusBg, statusFg) = statusColors(user.status)

    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UserAvatar(userId = user.id, username = user.username)

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = user.username,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = "${user.customerNumber} · ${user.email}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.small, color = roleBg) {
                    Text(
                        text     = roleLabel(user.userRights),
                        color    = roleFg,
                        style    = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Surface(shape = MaterialTheme.shapes.small, color = statusBg) {
                    Text(
                        text     = user.status,
                        color    = statusFg,
                        style    = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
