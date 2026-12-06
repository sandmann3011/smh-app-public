package de.sags_mit_honig.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.launch
import de.sags_mit_honig.shared.review.rememberAppReviewLauncher

@Composable
fun OrderCompletedScreen(onBack: () -> Unit) {
    val launchReview = rememberAppReviewLauncher()
    val scope   = rememberCoroutineScope()

    // Phase 0 = Sternauswahl, Phase 1 = Danke (positiv), Phase 2 = Danke (negativ)
    var phase        by remember { mutableStateOf(0) }
    var selectedStar by remember { mutableStateOf(0) }

    Scaffold(
        topBar = { SmhTopBar(title = "Bestellung aufgegeben", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            modifier              = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 32.dp, vertical = 40.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.Center,
        ) {
            when (phase) {

                // ── Sternauswahl ─────────────────────────────────────────────
                0 -> {
                    Text("🍯", fontSize = 56.sp)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Vielen Dank für deine Bestellung!",
                        style     = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Wie zufrieden bist du mit deiner Erfahrung\nbei sags-mit-honig.de?",
                        style     = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color     = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(28.dp))

                    // 5 Sterne
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (star in 1..5) {
                            StarButton(
                                filled  = star <= selectedStar,
                                onClick = { selectedStar = star },
                            )
                        }
                    }

                    Spacer(Modifier.height(28.dp))

                    Button(
                        onClick  = {
                            if (selectedStar >= 4) {
                                // Positive Bewertung → Store-Bewertung starten
                                scope.launch { launchReview() }
                                phase = 1
                            } else if (selectedStar in 1..3) {
                                // Negatives Feedback → intern abfangen
                                phase = 2
                            }
                        },
                        enabled  = selectedStar > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Bewertung abgeben") }

                    Spacer(Modifier.height(12.dp))

                    TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                        Text("Überspringen")
                    }
                }

                // ── Danke positiv (4–5 Sterne) ───────────────────────────────
                1 -> {
                    Text("⭐", fontSize = 56.sp)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Danke für deine tolle Bewertung!",
                        style      = MaterialTheme.typography.titleMedium,
                        textAlign  = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Dein Feedback hilft anderen Imkerfreunden,\nunsere Plattform zu entdecken.",
                        style     = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color     = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(32.dp))
                    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                        Text("Zurück zum Shop")
                    }
                }

                // ── Danke negativ (1–3 Sterne) ───────────────────────────────
                2 -> {
                    Text("🙏", fontSize = 56.sp)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Danke für dein ehrliches Feedback!",
                        style      = MaterialTheme.typography.titleMedium,
                        textAlign  = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Wir nehmen deine Erfahrung ernst und\narbeiten kontinuierlich an Verbesserungen.\nBei Fragen erreichst du uns jederzeit\nüber den Support.",
                        style     = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color     = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(32.dp))
                    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                        Text("Zurück zum Shop")
                    }
                }
            }
        }
    }
}

@Composable
private fun StarButton(filled: Boolean, onClick: () -> Unit) {
    val amber     = Color(0xFFF59E0B)
    val outline   = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val color     by animateColorAsState(if (filled) amber else outline, tween(150))
    val scale     by animateFloatAsState(if (filled) 1.15f else 1f, tween(150))

    Icon(
        imageVector        = if (filled) Icons.Filled.Star else Icons.Outlined.Star,
        contentDescription = null,
        tint               = color,
        modifier           = Modifier
            .size(44.dp)
            .scale(scale)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication        = null,
                onClick           = onClick,
            ),
    )
}

// Startet den In-App Review Flow. Gibt false zurück wenn nicht verfügbar (noch nicht im Store).
