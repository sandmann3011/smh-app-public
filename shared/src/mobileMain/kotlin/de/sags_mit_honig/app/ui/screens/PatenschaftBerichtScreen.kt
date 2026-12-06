package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.media.RemoteVideo
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.web.LocalPlatformScreens
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar

private const val MEDIA_BASE = "https://www.sags-mit-honig.de/index.php/smh-app/patenschaft/media/"

private fun mediaUrl(dateipfad: String): String {
    val parts = dateipfad.removePrefix("Patenschaften/").split("/", limit = 2)
    return if (parts.size == 2) "$MEDIA_BASE${parts[0]}/${parts[1]}" else "${MEDIA_BASE}0/$dateipfad"
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp")
private val VIDEO_EXTS = setOf("mp4", "webm", "mov")

@Composable
fun PatenschaftBerichtScreen(
    bericht: PatenschaftBericht,
    onBack: () -> Unit,
) {
    val share = rememberSharer()
    val scope = rememberCoroutineScope()
    var isPreparingShare by remember { mutableStateOf(false) }

    fun shareBericht() {
        val subject = "Bienenpatenschaft: ${bericht.titel}"
        val text = buildString {
            append("${bericht.titel}\n")
            append("${formatDate(bericht.erstelltAm)}\n\n")
            if (bericht.beschreibung.isNotBlank()) append("${bericht.beschreibung}\n\n")
            append("Meine Bienenpatenschaft auf sags-mit-honig.de")
        }

        if (bericht.dateipfad.isNotBlank()) {
            isPreparingShare = true
            scope.launch {
                val attachment = try {
                    val response = SmhHttp.detached { SmhHttp.client.get(mediaUrl(bericht.dateipfad)) }
                    if (response.status.value != 200) null
                    else {
                        val fileName = bericht.dateipfad.substringAfterLast('/')
                        val ext = bericht.dateipfad.substringAfterLast('.', "").lowercase()
                        val mime = when {
                            ext in IMAGE_EXTS -> "image/*"
                            ext in VIDEO_EXTS -> "video/*"
                            ext == "pdf" -> "application/pdf"
                            else -> "*/*"
                        }
                        ShareAttachment(fileName, mime, response.readRawBytes())
                    }
                } catch (e: Exception) { null }
                isPreparingShare = false
                share(subject, text, attachment)
            }
        } else {
            share(subject, text, null)
        }
    }

    val effectiveDateipfade = bericht.dateipfade.ifEmpty {
        if (bericht.dateipfad.isNotBlank()) listOf(bericht.dateipfad) else emptyList()
    }

    var showPdfPath by remember { mutableStateOf<String?>(null) }
    if (showPdfPath != null) {
        LocalPlatformScreens.current.PdfDocument(
            title  = bericht.titel,
            url    = mediaUrl(showPdfPath!!),
            onBack = { showPdfPath = null },
        )
        return
    }
    Scaffold(
        topBar = {
            SmhTopBar(
                title           = bericht.titel,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    IconButton(onClick = { shareBericht() }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Teilen")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(bericht.titel,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium)

            Text(formatDate(bericht.erstelltAm),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            effectiveDateipfade.forEach { pfad ->
                val ext = pfad.substringAfterLast('.', "").lowercase()
                when {
                    ext in IMAGE_EXTS -> {
                        NetworkImage(
                            url                = mediaUrl(pfad),
                            contentDescription = bericht.titel,
                            modifier           = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp, max = 400.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }

                    ext in VIDEO_EXTS -> {
                        RemoteVideo(url = mediaUrl(pfad), fileName = pfad.substringAfterLast('/'))
                    }

                    ext == "pdf" -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            onClick  = { showPdfPath = pfad },
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Outlined.Description, null,
                                    modifier = Modifier.size(32.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("PDF-Dokument",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium)
                                    Text(pfad.substringAfterLast('/'),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    else -> {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Outlined.Description, null,
                                    modifier = Modifier.size(24.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(pfad.substringAfterLast('/'),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (bericht.beschreibung.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text     = bericht.beschreibung,
                        style    = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(88.dp))
        }
    }
}
