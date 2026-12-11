package de.sags_mit_honig.app.navigation

// ---------------------------------------------------------------------------
// Base URL
// ---------------------------------------------------------------------------
const val BASE_URL = de.sags_mit_honig.shared.SmhConfig.BASE_URL

// ---------------------------------------------------------------------------
// Menu item shown inside each tab
// ---------------------------------------------------------------------------
data class MenuItem(
    val label: String,
    val url: String,
    val description: String = "",
    val group: String? = null,
    val badge: Int = 0,
    /** Kurzer Status rechts im Eintrag, z. B. „aktiviert“ oder „beantragen“. */
    val status: String? = null,
    /** Status ist erreicht (gedämpfte Farbe) statt einer offenen Aufforderung. */
    val statusErledigt: Boolean = false,
)

// ---------------------------------------------------------------------------
// Tab definitions with their menu items
// ---------------------------------------------------------------------------
object NavTabs {

    val shop = listOf(
        MenuItem("Produktübersicht",    "native://shop",            "Alle Honig-Produkte ansehen"),
        MenuItem("Warenkorb",           "native://cart",            "Aktuelle Artikel im Warenkorb"),
        MenuItem("Meine Bestellungen",  "native://myorders",        "Bestellhistorie"),
        MenuItem("Meine Gutscheine",    "native://myvouchers",      "Eigene Gutscheincodes"),
        MenuItem("Patenschaft",         "native://meinePatenschaft","Eigene Bienenpatenschaft verwalten"),
        MenuItem("Mietbienen für Firmen", "native://mietbienen",    "Ein eigenes Bienenvolk für Ihr Unternehmen"),
        MenuItem("Veranstaltungskalender", "native://veranstaltungen", "Öffentliche Veranstaltungen von Vereinen / Verbänden / Messen"),
        MenuItem("Blog",                "native://blog",            "Newsletter & Neuigkeiten"),
        MenuItem("Online-Widerruf",     "native://widerruf",        "Widerrufsformular gemäß §356 BGB"),
    )

    val dashboard = listOf(
        MenuItem("Neue Benachrichtigungen",   "native://benachrichtigungen",  "Ausstehende Anträge und Aktionen"),
        MenuItem("Vereinszugänge verwalten",  "native://vereineAdmin",         "Vereinsübersicht und -verwaltung"),
        MenuItem("Businesssupport",       "native://adminSupport",      "Support-Anfragen der Händler und Vereine"),
        MenuItem("Bestellungen",          "native://orders",            "Alle Bestellungen"),
        MenuItem("Statistiken",           "native://statistics",        "Umsatz & Kennzahlen"),
        MenuItem("Alle Nutzer",           "native://allUsers",          "Nutzerverwaltung"),
        MenuItem("Alle Paten",            "native://allePaten",         "Patenschaftsübersicht"),
        MenuItem("Alle Gutscheine",       "native://allVouchers",       "Gutscheinoverview"),
        MenuItem("Newsletter",            "native://newsletterAdmin",   "Newsletter verwalten"),
        MenuItem("Businessshop Produkte", "native://businessmaterial",  "Businessshop-Produkte verwalten"),
        MenuItem("Etiketten-Designs",     "native://etikettDesigns",    "Designs für Nassklebeetiketten anbieten und hochladen"),
        MenuItem("Händlerrechnungen",     "native://dealerBills",       "Händlerrechnungen"),
        MenuItem("Kategorien",            "native://categories",        "Produktkategorien"),
        MenuItem("Zahlungen",             "native://allPayments",       "Zahlungsübersicht"),
        MenuItem("Banking / PSD2",        "native://banking",           "SEPA-Sammellastschrift erstellen & herunterladen"),
        MenuItem("Mandatsprotokoll",      "native://mandatLog",         "SEPA-Mandatsaktionen"),
        MenuItem("FAQ für Imker",          "native://adminFaq",          "FAQ-Einträge verwalten"),
        MenuItem("Nutzerhinweise",        "native://adminNotices",      "Hinweise für alle Nutzer"),
        MenuItem("Gemeldete Chat-Inhalte", "native://chatMeldungen",    "Gemeldete Nachrichten prüfen (innerhalb 24 h)"),
        MenuItem("Push-Mitteilung",       "native://pushMitteilung",    "Push-Nachricht an ausgewählte App-Nutzer senden"),
        MenuItem("Logfiles",              "native://logfiles",          "Systemlogs"),
        MenuItem("E-Mail-Archiv",         "native://emailarchiv",       "Nachweis aller versendeten E-Mails"),
        MenuItem("Portal-Parameter",      "$BASE_URL/portal/parameter", "Systemeinstellungen"),
        MenuItem("Dateiübertragungen",    "native://fileTransferLog",   "Upload- und Download-Protokoll"),
    )

    val customer = listOf(
        MenuItem("Kunden suchen",  "native://customerSearch", "Kunden nach Name/E-Mail suchen"),
        MenuItem("Kunden anlegen", "native://customerCreate", "Neuen Kunden erstellen"),
    )

    val customerShop = listOf(
        MenuItem("Produktübersicht", "native://shop",                      "Alle Honig-Produkte ansehen"),
        MenuItem("Warenkorb",        "native://cart",                      "Warenkorb des Kunden"),
        MenuItem("Kundendaten",      "native://customerDetails",           "Kundendaten"),
        MenuItem("Bestellungen",     "native://customerOrders",            "Bestellhistorie"),
        MenuItem("Lieferadressen",   "native://customerDeliveryAddresses", "Lieferadressen verwalten"),
        MenuItem("Gutscheine",    "native://customerVouchers",     "Gutscheincodes des Kunden"),
        MenuItem("Patenschaften", "native://customerPatenschaften", "Patenschaften des Kunden"),
    )

    /** Nur wenn der geladene Kunde Händler ist. */
    val customerDealer = MenuItem("Händlerprodukte", "native://customerDealerProducts", "Aktive und inaktive Produkte des Händlers")

    val business = listOf(
        MenuItem("Produkte verwalten",    "native://myproducts",          "Produkte anlegen & bearbeiten"),
        MenuItem("Aufgaben",              "native://aufgaben",            "To-dos & Checklisten"),
        MenuItem("Bienenstände",          "native://bienenstaende",       "Standortübersicht"),
        MenuItem("Businessshop Produkte", "native://businessmaterialorder","Businessshop bestellen"),
        MenuItem("Honigbuch",             "native://honigbuch",           "Erntebuch"),
        MenuItem("Bestellungen bei mir",  "native://businessorders",      "Bestellungen meiner Produkte, + für Barverkauf"),
        MenuItem("Meine Statistiken",     "native://mystatistics",        "Eigene Umsatzstatistiken"),
        MenuItem("Preisvergleich",         "native://preisvergleich",      "Eigene Honigpreise im Regionalvergleich"),
        MenuItem("Kontoauszug",           "native://businesspayments",    "Händlerkonto & Buchungen"),
        MenuItem("Meine Rechnungen",      "native://myrechnungen",        "Eigene Händlerrechnungen"),
        MenuItem("Support",               "native://dealerSupport",       "Anfragen an den Support"),
        MenuItem("Honigvermarktung",        "native://shareApp",            "Flyer, QR-Karte und Poster mit deinem Namen"),
        MenuItem("FAQ für Imker",           "native://businessFaq",         "Häufige Fragen und Antworten"),
    )

    val account = listOf(
        MenuItem("Mein Konto",        "native://myaccount",         "Persönliche Daten"),
        MenuItem("Profilbild",        "native://profilePicture",    "Foto hochladen"),
        MenuItem("Vereinsfunktionen",  "native://vereinsfunktionen",  "Vereinszugang beantragen oder Verein beitreten"),
        MenuItem("Händlerzugang",      "native://haendlerzugang",     "Eigenen Honig auf sags-mit-honig.de anbieten"),
        MenuItem("Lieferadressen",    "native://deliveryAddresses", "Adressen verwalten",                              group = "Einstellungen"),
        MenuItem("Newsletter",        "native://newsletter",        "E-Mail-Benachrichtigungen",                       group = "Einstellungen"),
        MenuItem("Blockierte Nutzer", "native://blockierteNutzer",  "Im Chat blockierte Nutzer verwalten",             group = "Einstellungen"),
        MenuItem("Benachrichtigungen", "native://pushEinstellungen", "Push-Mitteilungen von sags-mit-honig und Verein", group = "Einstellungen"),
        MenuItem("Start-Tab",         "native://startTab",          "Womit die App starten soll",                      group = "Einstellungen"),
        MenuItem("Chat-Sicherung",    "native://chatBackup",        "Verlauf-Backup für Gerätewechsel verwalten",      group = "Einstellungen"),
        MenuItem("Meine Geräte",      "native://myDevices",         "Geräte im verschlüsselten Chat verwalten",        group = "Einstellungen"),
        MenuItem("App bewerten",      "native://appBewerten",       "Sterne und Kommentar im Play Store bzw. App Store", group = "Einstellungen"),
        MenuItem("Datenschutzerklärung", "native://datenschutz",   "Unsere Datenschutzbestimmungen",  group = "Datenschutz"),
        MenuItem("Datennutzung",         "native://datennutzung",   "Anonyme Daten für Statistiken freigeben", group = "Datenschutz"),
        MenuItem("Impressum",         "native://impressum",         "Rechtliche Informationen",                        group = "Rechtliches"),
        MenuItem("AGB",               "native://agb",               "Allgemeine Geschäftsbedingungen",                 group = "Rechtliches"),
        MenuItem("Quellcode & Lizenzen", "native://opensource",     "Freie Software unter AGPL-3.0",                   group = "Rechtliches"),
        MenuItem("Abmelden",              "$BASE_URL/logout",           "Sitzung beenden"),
    )

    val ovb = listOf(
        MenuItem("Vereinsnachrichten",        "native://ovb/kommunikation",  "Interne Vereinsnachrichten",              group = "Kommunikation im Verein"),
        MenuItem("Vereinskalender",           "native://ovb/kalender",       "Termine und Veranstaltungen",             group = "Kommunikation im Verein"),
        MenuItem("Vereinsgeräte reservieren", "native://ovb/geraete",        "Geräte ausleihen und reservieren",        group = "Kommunikation im Verein"),
        MenuItem("Umfragen & Abstimmungen",   "native://ovb/umfragen",       "Vereinsinterne Abstimmungen",             group = "Kommunikation im Verein"),
        MenuItem("Push an Mitglieder",        "native://ovb/push",              "Push-Mitteilung an Mitglieder senden",   group = "Kommunikation im Verein"),
        MenuItem("App-Nutzer im Verein",      "native://ovb/mitglieder",        "Vereinsinterne App-Nutzer verwalten",    group = "Mitglieder"),
        MenuItem("Vorstandsmitglieder",       "native://ovb/vorstandverwaltung","Vorstandsmitglieder festlegen",          group = "Mitglieder"),
        MenuItem("Mitglieder einladen",       "native://ovb/einladen",          "Neue Mitglieder zur App einladen",       group = "Mitglieder"),
        MenuItem("Beitrittsanträge",          "native://ovb/beitrittsantraege", "Digitale Beitrittsanträge prüfen und entscheiden", group = "Mitglieder"),
        MenuItem("Gemeinsame Dateien",        "native://ovb/daten",             "Geteilte Dokumente und Dateien",         group = "Dateien"),
        MenuItem("Vorstandsdateien",          "native://ovb/vorstanddateien",   "Interne Vorstandsdokumente",             group = "Dateien"),
        MenuItem("WebDAV-Zugangsdaten anzeigen", "native://ovb/webdav",         "Vereinsdateien als Netzlaufwerk (Windows, Mac, Office)", group = "Dateien"),
        MenuItem("Abrechnungen",              "native://ovb/rechnungen",        "App-Nutzungsrechnungen",                 group = "Abrechnungen"),
        MenuItem("Support",                   "native://ovb/support",           "Support-Anfragen an sags-mit-honig.de",  group = "Abrechnungen"),
        MenuItem("Öffentliche Veranstaltungen","native://ovb/veranstaltungen",   "Öffentliche Veranstaltungen anlegen und verwalten", group = "Veranstaltungen"),
        MenuItem("Mein Bezirk",               "native://ovb/bezirk",            "Regierungsbezirk für die Zuordnung zum Bezirksverband auswählen", group = "Einstellungen"),
    )

    val lvb = listOf(
        MenuItem("Nachrichten",          "native://lvb/chat",               "Chat mit Verbänden und Mitgliedern",    group = "Kommunikation"),
        MenuItem("Digitaler Vereinsbeitritt", "native://lvb/digbeitritt",         "Laufende Anträge, Beiträge, ein/aus", group = "Mitglieder"),
        MenuItem("App-Mitglieder",            "native://lvb/stats/mitglieder",               "Anzahl & Aktivität App-nutzender Imker",     group = "Statistiken"),
        MenuItem("Nachwuchsimker",            "native://lvb/stats/nachwuchs",               "Neue Mitglieder & Erstzüchter-Quote",        group = "Statistiken"),
        MenuItem("Völker – Stichtag",         "native://lvb/stats/voelker_stichtag",        "Aktuelle Völkerzahl zum gewählten Datum",    group = "Statistiken"),
        MenuItem("Völker – Klassen",          "native://lvb/stats/voelker_klassen",         "Imker nach Betriebsgröße",                   group = "Statistiken"),
        MenuItem("Völker – Jahresentwicklung","native://lvb/stats/voelker_jahresentwicklung","Völkerzahlen je Jahresende (letzte 5 Jahre)",group = "Statistiken"),
        MenuItem("Stände – Stichtag",         "native://lvb/stats/staende_stichtag",        "Aktuelle Standzahl zum gewählten Datum",     group = "Statistiken"),
        MenuItem("Stände – Klassen",          "native://lvb/stats/staende_klassen",         "Imker nach Standzahl",                       group = "Statistiken"),
        MenuItem("Stände – Jahresentwicklung","native://lvb/stats/staende_jahresentwicklung","Standorte je Jahresende (letzte 5 Jahre)",   group = "Statistiken"),
        MenuItem("Imker – Top 20",            "native://lvb/stats/imker",                   "Top 20 Imker nach Völkerzahl",               group = "Statistiken"),
        MenuItem("Rassenverteilung",          "native://lvb/stats/rassen",                  "Bienenrassenverteilung im Verband",          group = "Statistiken"),
        MenuItem("Honigernte",                "native://lvb/stats/ernte",                   "Erntemenge (kg) je Saison & Region",         group = "Statistiken"),
        MenuItem("Ernte – Jahresvergleich",   "native://lvb/stats/ernte_jahresvergleich",   "Ernte-kg je Jahr (letzte 5 Jahre)",          group = "Statistiken"),
        MenuItem("Wassergehalte",             "native://lvb/stats/wasser",                  "Wassergehalt-Verteilung je Ernte",           group = "Statistiken"),
        MenuItem("Trachten & Honigsorten",    "native://lvb/stats/trachten",                "Blüten-/Wald-/Trachthonig-Verteilung",      group = "Statistiken"),
        MenuItem("Varroabehandlungen",        "native://lvb/stats/varroa",                  "Behandlungsmittel & Häufigkeit",             group = "Statistiken"),
        MenuItem("Varroa – Jahresvergleich",  "native://lvb/stats/varroa_jahresvergleich",  "Varroabehandlungen je Jahr",                 group = "Statistiken"),
        MenuItem("Winterverluste",            "native://lvb/stats/winterverluste",          "Völkerverluste nach Überwinterung",          group = "Statistiken"),
        MenuItem("Verluste – Jahresvergleich","native://lvb/stats/winterverluste_jahresvergleich","Verluste je Jahr (letzte 5 Jahre)",    group = "Statistiken"),
        MenuItem("Schwarmgeschehen",          "native://lvb/stats/schwaerme",               "Schwarmhäufigkeit je Saison",                group = "Statistiken"),
        MenuItem("Schwärme – Jahresvergleich","native://lvb/stats/schwaerme_jahresvergleich","Schwärme je Jahr (letzte 5 Jahre)",         group = "Statistiken"),
        MenuItem("Standortkarte",             "native://lvb/stats/karte",                   "Geografische Karte aller Bienenstände",      group = "Statistiken"),
        MenuItem("Öffentliche Veranstaltungen","native://lvb/veranstaltungen",               "Öffentliche Veranstaltungen anlegen und verwalten", group = "Veranstaltungen"),
    )

    val bvb = listOf(
        MenuItem("Nachrichten",     "native://bvb/chat",           "Chat mit Landesverband, anderen Bezirken und eigenen Ortsvereinen", group = "Kommunikation"),
        MenuItem("Veranstaltungen", "native://bvb/veranstaltungen","Veranstaltungen anlegen und an Ortsvereine senden",                  group = "Veranstaltungen"),
        MenuItem("Mein Landesverband", "native://bvb/landesverband", "Landesverband auswählen, um mit ihm und anderen Bezirken zu kommunizieren", group = "Einstellungen"),
    )
}
