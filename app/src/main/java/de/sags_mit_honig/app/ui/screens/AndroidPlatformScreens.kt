package de.sags_mit_honig.app.ui.screens

import androidx.compose.runtime.Composable
import de.sags_mit_honig.shared.ui.LocalAppActions
import de.sags_mit_honig.shared.web.PlatformScreens

/** Android-Umsetzung der plattformeigenen Bildschirme für gemeinsame (shared) Bildschirme. */
object AndroidPlatformScreens : PlatformScreens {
    @Composable
    override fun WebPage(
        title: String,
        url: String,
        onBack: () -> Unit,
        onBackDetected: (() -> Unit)?,
        enableZoom: Boolean,
        shareUrl: String?,
    ) {
        val appActions = LocalAppActions.current
        WebViewScreen(
            title          = title,
            url            = url,
            onBack         = onBack,
            onLogout       = appActions::logout,
            onBackDetected = onBackDetected,
            enableZoom     = enableZoom,
            shareUrl       = shareUrl,
        )
    }

    @Composable
    override fun PdfDocument(title: String, url: String, onBack: () -> Unit) =
        PdfViewerScreen(title = title, url = url, onBack = onBack)

    // Android-eigene Bildschirme, die (noch) nicht im shared-Modul sind
    private val nativeScreens: Map<String, @Composable (onBack: () -> Unit) -> Unit> = mapOf(
    )

    override fun hasNativeScreen(url: String) = url in nativeScreens

    @Composable
    override fun NativeScreen(url: String, title: String, onBack: () -> Unit) {
        nativeScreens[url]?.invoke(onBack)
    }
}
