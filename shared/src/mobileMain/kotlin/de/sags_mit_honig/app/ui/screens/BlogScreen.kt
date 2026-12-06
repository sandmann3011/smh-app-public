package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import de.sags_mit_honig.shared.media.rememberSharer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.BlogPost
import de.sags_mit_honig.app.utils.BlogRepository
import de.sags_mit_honig.app.utils.BlogResult
import kotlinx.coroutines.launch

// ─── Reaction-Konfiguration ──────────────────────────────────────────────────

private data class ReactionType(val key: String, val emoji: String, val label: String)

private val REACTIONS = listOf(
    ReactionType("like", "👍", "Gefällt mir"),
    ReactionType("love", "❤️", "Liebe es"),
    ReactionType("haha", "😂", "Haha"),
    ReactionType("wow",  "😮", "Wow"),
    ReactionType("sad",  "😢", "Schade"),
)

private fun formatSentAt(raw: String): String = try {
    val dt = LocalDateTime.parse(raw.replace(" ", "T"))
    dt.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.GERMAN))
} catch (_: Exception) { raw }

// ─── Screen ──────────────────────────────────────────────────────────────────

@Composable
fun BlogScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()

    var posts      by remember { mutableStateOf<List<BlogPost>>(emptyList()) }
    var isLoading  by remember { mutableStateOf(true) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }
    var selected   by remember { mutableStateOf<BlogPost?>(null) }
    var sucheOffen by remember { mutableStateOf(false) }
    var suche      by remember { mutableStateOf("") }

    if (selected != null) {
        BlogDetailScreen(post = selected!!, onBack = { selected = null })
        return
    }

    fun reload() {
        scope.launch {
            isLoading = true; errorMsg = null
            when (val r = BlogRepository.loadPosts()) {
                is BlogResult.Success -> posts = r.posts.sortedByDescending { it.sentAt }
                is BlogResult.Failure -> errorMsg = r.reason
            }
            isLoading = false
        }
    }

    fun react(post: BlogPost, reaction: String) {
        // Optimistisches UI-Update
        val alreadyActive = reaction in post.myReactions
        posts = posts.map { p ->
            if (p.id != post.id) p else {
                val newMine = if (alreadyActive) p.myReactions - reaction else p.myReactions + reaction
                val delta = if (alreadyActive) -1 else 1
                val newReactions = p.reactions.toMutableMap().also { m ->
                    m[reaction] = (m[reaction] ?: 0) + delta
                    if ((m[reaction] ?: 0) <= 0) m.remove(reaction)
                }
                p.copy(reactions = newReactions, myReactions = newMine)
            }
        }
        scope.launch { BlogRepository.react(post.id, reaction) }
    }

    LaunchedEffect(Unit) { reload() }

    val begriffe = suche.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val gefiltert = if (begriffe.isEmpty()) posts else posts.filter { p ->
        val inhalt = (p.subject + " " + p.text).lowercase()
        begriffe.all { it in inhalt }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title = "Newsletter", canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    IconButton(onClick = { sucheOffen = !sucheOffen; if (!sucheOffen) suche = "" }) {
                        Icon(if (sucheOffen) Icons.Default.Close else Icons.Default.FilterList,
                            if (sucheOffen) "Suche schließen" else "Suchen",
                            tint = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (sucheOffen) {
                OutlinedTextField(
                    value = suche, onValueChange = { suche = it },
                    placeholder = { Text("Im Newsletter suchen") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (suche.isNotEmpty()) IconButton(onClick = { suche = "" }) { Icon(Icons.Default.Clear, "Leeren") }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    isLoading -> CircularProgressIndicator()

                    errorMsg != null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(32.dp),
                    ) {
                        Text("Newsletter konnten nicht geladen werden.")
                        Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error)
                        Button(onClick = { reload() }) { Text("Erneut versuchen") }
                    }

                    posts.isEmpty() -> Text("Noch keine Newsletter vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)

                    gefiltert.isEmpty() -> Text("Keine Treffer für „${suche.trim()}“.", color = MaterialTheme.colorScheme.onSurfaceVariant)

                    else -> LazyColumn(
                        modifier            = Modifier.fillMaxSize(),
                        contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(gefiltert, key = { it.id }) { post ->
                            BlogPostCard(
                                post    = post,
                                onOpen  = { selected = post },
                                onReact = { react(post, it) },
                                onShare = {
                                    val text = buildString {
                                        append(post.subject).append("\n").append(formatSentAt(post.sentAt)).append("\n\n")
                                        append(post.text.ifBlank { "" })
                                        append("\n\n– Newsletter von sags-mit-honig.de\nhttps://www.sags-mit-honig.de")
                                    }
                                    share(post.subject, text, null)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─── Karte ───────────────────────────────────────────────────────────────────

@Composable
private fun BlogPostCard(
    post: BlogPost,
    onOpen: () -> Unit,
    onReact: (String) -> Unit,
    onShare: () -> Unit,
) {
    var aufgeklappt by remember(post.id) { mutableStateOf(false) }
    var gekuerzt by remember(post.id) { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Kopf: Titel und Datum, antippen öffnet die volle Ansicht mit Bildern
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.clickable(onClick = onOpen),
            ) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.MailOutline, contentDescription = null,
                        modifier = Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(post.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text(formatSentAt(post.sentAt), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Text direkt in der Karte, lange Beiträge aufklappbar
            if (post.text.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    post.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (aufgeklappt) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!aufgeklappt) gekuerzt = it.hasVisualOverflow },
                )
                if (gekuerzt || aufgeklappt) {
                    TextButton(onClick = { aufgeklappt = !aufgeklappt }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (aufgeklappt) "Weniger anzeigen" else "Weiterlesen")
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            // Reaktionen (nur Emojis mit Anzahl), Bilder-Ansicht und Teilen
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReactionButtonRow(
                    myReactions = post.myReactions,
                    onReact     = onReact,
                    counts      = post.reactions,
                    modifier    = Modifier.weight(1f),
                )
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, "Teilen", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// ─── Reaction-Zusammenfassung (Emojis + Zähler) ──────────────────────────────

@Composable
internal fun ReactionSummaryRow(reactions: Map<String, Int>) {
    val sorted = REACTIONS.filter { (reactions[it.key] ?: 0) > 0 }
        .sortedByDescending { reactions[it.key] ?: 0 }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        sorted.take(3).forEach { rt ->
            Text(rt.emoji, fontSize = 14.sp)
        }
        val total = reactions.values.sum()
        Text(
            "$total",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

// ─── Reaktions-Buttons (nur Emoji, kompakt) ─────────────────────────────────

@Composable
fun ReactionButtonRow(
    myReactions: List<String>,
    onReact: (String) -> Unit,
    counts: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    Row(
        modifier              = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment     = Alignment.CenterVertically,
    ) {
        REACTIONS.forEach { rt ->
            val active = rt.key in myReactions
            val bgColor by animateColorAsState(
                targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                label       = "reaction_bg_${rt.key}",
            )
            Surface(
                onClick = { onReact(rt.key) },
                shape   = RoundedCornerShape(50),
                color   = bgColor,
                modifier = Modifier.semantics { contentDescription = rt.label },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    Text(rt.emoji, fontSize = 15.sp)
                    val n = counts[rt.key] ?: 0
                    if (n > 0) Text(
                        " $n", fontSize = 11.sp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
