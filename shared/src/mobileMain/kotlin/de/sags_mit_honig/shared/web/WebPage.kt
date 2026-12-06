package de.sags_mit_honig.shared.web

import de.sags_mit_honig.app.ui.screens.ChatParams
import de.sags_mit_honig.shared.ui.ComingSoonScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.ui.LocalAppActions

/**
 * Bildschirme, die jede Plattform auf ihre eigene Art zeigt. Gemeinsame
 * Bildschirme rufen z. B. `LocalPlatformScreens.current.WebPage(...)` auf.
 * Die Android-App stellt ihre bewährten WebViewScreen/PdfViewerScreen bereit
 * (MainActivity), iOS nutzt [DefaultPlatformScreens].
 */
interface PlatformScreens {
    /**
     * Webseite (mit Sitzungs-Cookie). [onBackDetected]: Android erkennt bestimmte
     * Weiterleitungen (z. B. nach der Kundensuche) und kehrt dann zurück;
     * [shareUrl]: Teilen-Knopf in der Kopfzeile.
     */
    @Composable
    fun WebPage(
        title: String,
        url: String,
        onBack: () -> Unit,
        onBackDetected: (() -> Unit)? = null,
        enableZoom: Boolean = false,
        shareUrl: String? = null,
    )

    /** PDF-Dokument von einer URL (z. B. Rechnung). */
    @Composable
    fun PdfDocument(title: String, url: String, onBack: () -> Unit)

    /**
     * Plattform-eigener Bildschirm für einen native://-Menüpunkt, der (noch) nicht
     * gemeinsam ist – z. B. Androids Chat-Sicherung. iOS zeigt dort einen Platzhalter.
     */
    fun hasNativeScreen(url: String): Boolean = false

    @Composable
    fun NativeScreen(url: String, title: String, onBack: () -> Unit) {}

    /** Ende-zu-Ende-verschlüsselter Chat (gemeinsam für Android und iOS). */
    @Composable
    fun Chat(params: ChatParams, onBack: () -> Unit) = de.sags_mit_honig.app.ui.screens.VereinChatScreen(
        chatId            = params.chatId,
        chatTitle         = params.chatTitle,
        chatType          = params.chatType,
        recipientUserId   = params.recipientUserId,
        groupMemberIds    = params.groupMemberIds,
        isCustomGroup     = params.isCustomGroup,
        creatorUserId     = params.creatorUserId,
        readOnly          = params.readOnly,
        chatLevel         = params.chatLevel,
        isSystemChat      = params.isSystemChat,
        loadOrgCandidates = params.loadOrgCandidates,
        onBack            = onBack,
    )
}

val LocalPlatformScreens = staticCompositionLocalOf<PlatformScreens> { DefaultPlatformScreens }

/** Standard (iOS): WKWebView für Webseiten und PDFs, Sitzungs-Cookie wird mitgegeben. */
object DefaultPlatformScreens : PlatformScreens {
    @Composable
    override fun PdfDocument(title: String, url: String, onBack: () -> Unit) = WebPage(title, url, onBack)

    @Composable
    override fun WebPage(
        title: String,
        url: String,
        onBack: () -> Unit,
        onBackDetected: (() -> Unit)?,
        enableZoom: Boolean,
        shareUrl: String?,
    ) {
        var loading by remember { mutableStateOf(true) }
        val share = rememberSharer()
        Scaffold(topBar = {
            SmhTopBar(
                title = title, canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    if (shareUrl != null) {
                        IconButton(onClick = { share(title, shareUrl, null) }) {
                            Icon(Icons.Default.Share, contentDescription = "Teilen")
                        }
                    }
                },
            )
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                val appActions = LocalAppActions.current
                PlatformWebView(
                    url             = url,
                    modifier        = Modifier.fillMaxSize(),
                    onLoadingChange = { loading = it },
                    // Wie Androids SmhWebView: Logout bzw. Kunden-Weiterleitung erkennen
                    onNavigate      = { target ->
                        when {
                            target.contains("/logout") -> { appActions.logout(); true }
                            target.contains("/user/details") -> { (onBackDetected ?: onBack)(); true }
                            else -> false
                        }
                    },
                )
                AnimatedVisibility(visible = loading, modifier = Modifier.align(Alignment.TopCenter)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Gemeinsame Hülle mit der Signatur von Androids WebViewScreen (für übernommenen Code). */
@Composable
fun PlatformWebViewScreen(
    title: String,
    url: String,
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
    onBackDetected: (() -> Unit)? = null,
    enableZoom: Boolean = false,
    shareUrl: String? = null,
) = LocalPlatformScreens.current.WebPage(title, url, onBack, onBackDetected, enableZoom, shareUrl)

/** Gemeinsame Hülle mit der Signatur von Androids PdfViewerScreen (für übernommenen Code). */
@Composable
fun PlatformPdfScreen(title: String, url: String, onBack: () -> Unit) =
    LocalPlatformScreens.current.PdfDocument(title, url, onBack)
