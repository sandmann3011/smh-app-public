package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar

// „Mietbienen für Firmen“: erklärt das Angebot (gleiche Inhalte wie die Website /mietbienen);
// die Anfrage läuft über das Formular der Website.

private data class Leistung(val icon: ImageVector, val titel: String, val text: String)

private val IDEEN = listOf(
    Leistung(Icons.Outlined.Redeem, "Das besondere Weihnachtsgeschenk",
        "Honig vom eigenen Firmengelände – ein Präsent für Kunden und Geschäftspartner, das in Erinnerung bleibt."),
    Leistung(Icons.Outlined.Sell, "Kundengeschenk mit Ihrem Logo",
        "Mit individuellem Etikett wird jedes Glas zur Visitenkarte Ihres Unternehmens – für Messen, Jubiläen oder als Dankeschön."),
    Leistung(Icons.Outlined.Favorite, "Dankeschön für Ihr Team",
        "Ein Glas Honig aus der eigenen Imkerei – eine Wertschätzung, über die sich Mitarbeitende freuen."),
    Leistung(Icons.Outlined.Eco, "Gelebte Nachhaltigkeit",
        "Bienen fördern Artenvielfalt und Bestäubung in Ihrer Region – ein sichtbarer Beitrag für Ihr Nachhaltigkeits- und CSR-Engagement. " +
            "Dazu erhalten Sie eine quartalsweise Berichterstattung für Ihren Nachhaltigkeitsbericht."),
)

private val LEISTUNGEN = listOf(
    Leistung(Icons.Outlined.Place, "Aufstellen am Wunschstandort",
        "Wir stellen das Bienenvolk an einem von Ihnen festgelegten Standort auf, z. B. auf dem Firmengelände – " +
            "sicher aufgestellt und inklusive Verkehrssicherung."),
    Leistung(Icons.Outlined.Hive, "Regelmäßige Pflege",
        "Unsere Imker kümmern sich das ganze Jahr um das Bienenvolk – Durchsicht, Gesundheit, Fütterung und Überwinterung."),
    Leistung(Icons.Outlined.WaterDrop, "Honigernte",
        "Wir ernten den Honig fachgerecht, sobald er reif ist."),
    Leistung(Icons.Outlined.LocalDrink, "Abfüllung in Gläser",
        "Der Honig Ihres Volkes wird für Sie in Gläser abgefüllt."),
    Leistung(Icons.Outlined.VerifiedUser, "Inklusive Verkehrssicherung",
        "Wir sorgen für eine sichere Aufstellung des Bienenvolks und übernehmen die Verkehrssicherung am Standort."),
)

@Composable
fun MietbienenScreen(onBack: () -> Unit, onAnfrage: () -> Unit) {
    Scaffold(topBar = { SmhTopBar(title = "Mietbienen für Firmen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ihr eigenes Bienenvolk – Ihr eigener Honig", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            Text(
                "Mit Mietbienen holen Sie Natur auf Ihr Gelände – ganz ohne eigenen Aufwand. " +
                    "Wir übernehmen alles rund um das Bienenvolk – der gesamte Honig gehört Ihnen.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Im Angebot enthalten", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp))
            LEISTUNGEN.forEach { LeistungKarte(it) }

            // Honigmenge
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("ca. 30 kg", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Honig pro Jahr", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(
                        "Der gesamte Honig Ihres Mietvolkes gehört Ihnen. " +
                            "Die Menge ist immer individuell und hängt vom Sammelverhalten der Bienen ab. " +
                            "Durchschnittlich erwarten wir von unseren Völkern rund 30 kg pro Jahr.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // Werbung: wofür der Honig genutzt werden kann
            Text("Ihr Honig – Ihre Möglichkeiten", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            IDEEN.forEach { LeistungKarte(it) }

            // Etikett
            LeistungKarte(Leistung(Icons.Outlined.Sell, "Ihr eigenes Etikett",
                "Auf Wunsch statten wir die Gläser mit einem individuellen Etikett aus, z. B. mit Ihrem Firmenlogo. " +
                    "Sprechen Sie uns darauf an."))

            // Optionales Zusatzangebot
            Card(modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Outlined.Celebration, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Optionales Zusatzangebot", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("Sommerfest an der Bienenbeute", style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("Inklusive Kurzvortrag über Bienen. Auf Wunsch organisieren wir das komplette Fest für Sie – " +
                            "mit Dekoration, Catering und allem, was dazugehört.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }

            // Preis und Laufzeit
            Card(modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ihr Angebot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("ab ", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(bottom = 4.dp))
                        Text("120 €", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(" pro Monat", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Text("zzgl. Fahrtkostenpauschale, abhängig von der Entfernung",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text("Laufzeit 12 Monate, danach verlängert sich der Vertrag automatisch um jeweils ein Jahr.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text("Angeboten im Umkreis von 70 km um 89356 Haldenwang",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }

            Button(onClick = onAnfrage, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(Icons.Outlined.MailOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("Unverbindlich anfragen")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LeistungKarte(l: Leistung) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(l.icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(l.titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(l.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
