package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.web.PlatformHtmlView
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.BlogDetailResult
import de.sags_mit_honig.app.utils.BlogPost
import de.sags_mit_honig.app.utils.BlogPostDetail
import de.sags_mit_honig.app.utils.BlogRepository
import kotlinx.coroutines.launch

@Composable
fun BlogDetailScreen(post: BlogPost, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var detail     by remember { mutableStateOf<BlogPostDetail?>(null) }
    var isLoading  by remember { mutableStateOf(true) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }

    // Lokale Reactions-States (für optimistisches UI)
    var myReactions by remember { mutableStateOf(post.myReactions) }
    var reactions   by remember { mutableStateOf(post.reactions) }

    LaunchedEffect(post.id) {
        when (val r = BlogRepository.loadDetail(post.id)) {
            is BlogDetailResult.Success -> {
                detail      = r.post
                myReactions = r.post.myReactions
                reactions   = r.post.reactions
            }
            is BlogDetailResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    fun onReact(reaction: String) {
        val alreadyActive = reaction in myReactions
        myReactions = if (alreadyActive) myReactions - reaction else myReactions + reaction
        val delta = if (alreadyActive) -1 else 1
        reactions = reactions.toMutableMap().also { m ->
            m[reaction] = (m[reaction] ?: 0) + delta
            if ((m[reaction] ?: 0) <= 0) m.remove(reaction)
        }
        scope.launch { BlogRepository.react(post.id, reaction) }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = post.subject,
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                isLoading -> CircularProgressIndicator()

                errorMsg != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text("Newsletter konnte nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                detail != null -> Column(modifier = Modifier.fillMaxSize()) {
                    // Reactions oben
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            val totalReactions = reactions.values.sum()
                            if (totalReactions > 0) {
                                ReactionSummaryRow(reactions)
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(8.dp))
                            }
                            ReactionButtonRow(
                                myReactions = myReactions,
                                onReact     = ::onReact,
                            )
                        }
                    }

                    HorizontalDivider()

                    // HTML-Inhalt via WebView
                    val bgColor = MaterialTheme.colorScheme.surface
                    val textColor = MaterialTheme.colorScheme.onSurface

                    val htmlContent = buildString {
                        append("""
                            <html><head>
                            <meta name="viewport" content="width=device-width, initial-scale=1.0">
                            <style>
                                body {
                                    font-family: sans-serif;
                                    font-size: 15px;
                                    line-height: 1.6;
                                    color: #${textColor.toArgb().and(0xFFFFFF).toString(16).padStart(6,'0')};
                                    background: #${bgColor.toArgb().and(0xFFFFFF).toString(16).padStart(6,'0')};
                                    margin: 16px;
                                    padding: 0;
                                }
                                img { max-width: 100%; height: auto; border-radius: 8px; }
                                a { color: #4CAF50; }
                                table { width: 100% !important; }
                            </style>
                            </head><body>
                        """.trimIndent())
                        append(detail!!.content)
                        append("</body></html>")
                    }

                    PlatformHtmlView(
                        html     = htmlContent,
                        baseUrl  = "https://www.sags-mit-honig.de",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
