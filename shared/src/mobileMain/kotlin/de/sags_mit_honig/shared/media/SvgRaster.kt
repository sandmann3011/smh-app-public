package de.sags_mit_honig.shared.media

/**
 * Rendert ein SVG quadratisch in [sizePx] auf weißem Hintergrund und liefert JPEG-Bytes
 * (z. B. QR-Code vom Server zum Anzeigen und Teilen). Fehler → null.
 * Android: AndroidSVG; iOS: unsichtbare WKWebView (Skia-SVG kann dort keine Texte setzen).
 */
expect suspend fun renderSvgToJpeg(svg: ByteArray, sizePx: Int, quality: Int = 92): ByteArray?
