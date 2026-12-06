package de.sags_mit_honig.shared.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration

// Links in Chatnachrichten anklickbar machen (App und Web). Compose öffnet LinkAnnotation.Url
// selbst über den UriHandler der Plattform (Browser bzw. neuer Tab).

private val LINK_REGEX = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"]+""")

/** Satzzeichen am Ende gehören meist zum Satz, nicht zum Link („siehe https://…/seite.“). */
private const val TRAILING = ".,;:!?)]}'\""

/** Liefert den Text mit anklickbaren, unterstrichenen Links (http, https, www.). */
fun AnnotatedString.withLinks(linkColor: Color): AnnotatedString {
    val matches = LINK_REGEX.findAll(text).toList()
    if (matches.isEmpty()) return this
    val styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    return AnnotatedString.Builder(this).apply {
        for (m in matches) {
            val raw = m.value.trimEnd { it in TRAILING }
            if (raw.length < 5) continue
            val url = if (raw.startsWith("www.", ignoreCase = true)) "https://$raw" else raw
            addLink(LinkAnnotation.Url(url, styles), m.range.first, m.range.first + raw.length)
        }
    }.toAnnotatedString()
}

fun String.withLinks(linkColor: Color): AnnotatedString = AnnotatedString(this).withLinks(linkColor)
