package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.ui.PlatformBackHandler
import de.sags_mit_honig.shared.ui.rememberAppVersionName
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private var cachedAvatar: ImageBitmap? = null

fun clearProfilePictureCache() {
    cachedAvatar = null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmhTopBar(
    title: String,
    subtitle: String? = null,
    canNavigateBack: Boolean = false,
    onNavigateBack: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    showProfilePicture: Boolean = false,
) {
    var avatar         by remember { mutableStateOf(cachedAvatar) }
    var showFullscreen by remember { mutableStateOf(false) }

    if (showProfilePicture && avatar == null) {
        LaunchedEffect(Unit) {
            avatar = try {
                val response = SmhHttp.detached { SmhHttp.client.get("https://www.sags-mit-honig.de/index.php/smh-app/profilePicture") }
                if (response.status.value != 200) null
                else {
                    val bytes = response.readRawBytes()
                    withContext(Dispatchers.Default) { bytes.decodeImageBitmap() }?.also { cachedAvatar = it }
                }
            } catch (e: Exception) { null }
        }
    }

    PlatformBackHandler(enabled = canNavigateBack, onBack = onNavigateBack)

    val versionName = rememberAppVersionName()

    TopAppBar(
        title = {
            Column(verticalArrangement = Arrangement.Center) {
                Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text     = subtitle,
                            fontSize = 10.sp,
                            color    = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            modifier = androidx.compose.ui.Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                } else if (versionName.isNotBlank()) {
                    Text(
                        text     = "v$versionName",
                        fontSize = 12.sp,
                        color    = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
        },
        navigationIcon = {
            if (canNavigateBack) {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                }
            }
        },
        actions = {
            actions()
            if (showProfilePicture) {
                val firstName = UserSessionState.firstName
                val lastName  = UserSessionState.lastName
                Row(
                    modifier              = Modifier.padding(end = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text       = "sags-mit-honig.de",
                            fontSize   = 13.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onPrimary,
                            maxLines   = 1,
                        )
                        val fullName = listOf(firstName, lastName)
                            .filter { it.isNotBlank() }.joinToString(" ")
                        if (fullName.isNotBlank()) Text(
                            text     = fullName,
                            fontSize = 11.sp,
                            color    = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                            maxLines = 1,
                        )
                    }
                    if (avatar != null) {
                        Image(
                            bitmap             = avatar!!,
                            contentDescription = "Profilbild",
                            contentScale       = ContentScale.Crop,
                            modifier           = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, MaterialTheme.colorScheme.onPrimary, CircleShape)
                                .clickable { showFullscreen = true },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f))
                                .border(1.5.dp, MaterialTheme.colorScheme.onPrimary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector        = Icons.Outlined.Person,
                                contentDescription = null,
                                modifier           = Modifier.size(22.dp),
                                tint               = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                if (showFullscreen && avatar != null) {
                    Dialog(onDismissRequest = { showFullscreen = false }) {
                        Image(
                            bitmap             = avatar!!,
                            contentDescription = "Profilbild groß",
                            contentScale       = ContentScale.Crop,
                            modifier           = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { showFullscreen = false },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor             = MaterialTheme.colorScheme.primary,
            titleContentColor          = MaterialTheme.colorScheme.onPrimary,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
            actionIconContentColor     = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}
