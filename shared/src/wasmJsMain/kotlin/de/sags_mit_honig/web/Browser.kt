package de.sags_mit_honig.web

import kotlinx.browser.window

// Kleine Browser-Helfer für das Web-Modul.

/** Heutiges Datum in der Zeitzone des Browsers als „JJJJ-MM-TT“. */
@JsFun("() => { const d = new Date(); const p = n => String(n).padStart(2, '0'); return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()); }")
external fun todayIso(): String

/**
 * Tab wird verlassen ([onHidden], z. B. Wechsel oder Schließen) bzw. geschlossen: Liefert [isBusy]
 * dann true, fragt der Browser nach, ob die Seite wirklich verlassen werden soll.
 */
@JsFun("""(onHidden, isBusy) => {
    document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') onHidden(); });
    window.addEventListener('beforeunload', (e) => { if (isBusy()) { e.preventDefault(); e.returnValue = ''; } });
}""")
external fun onPageLeave(onHidden: () -> Unit, isBusy: () -> Boolean)

/** Öffnet eine Adresse unseres Servers in einem neuen Tab (gleicher Ursprung, Sitzung bleibt). */
fun openServerUrl(url: String) {
    val path = url.substringAfter("sags-mit-honig.de", url)
    window.open(path, "_blank")
}

/** Lässt eine Textdatei (CSV/TXT) auswählen und liefert ihren Inhalt. */
@JsFun("""(accept, onText) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = accept;
    input.onchange = () => {
        const file = input.files && input.files[0];
        if (!file) return;
        const reader = new FileReader();
        reader.onload = () => onText(String(reader.result || ''));
        reader.readAsText(file);
    };
    input.click();
}""")
external fun pickTextFile(accept: String, onText: (String) -> Unit)

/** Lässt eine beliebige Datei auswählen; liefert Namen und Inhalt (Base64, ohne „data:…,“-Vorspann). */
@JsFun("""(onFile) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.onchange = () => {
        const file = input.files && input.files[0];
        if (!file) return;
        const reader = new FileReader();
        reader.onload = () => {
            const url = String(reader.result || '');
            onFile(file.name, url.substring(url.indexOf(',') + 1));
        };
        reader.readAsDataURL(file);
    };
    input.click();
}""")
external fun pickBinaryFile(onFile: (String, String) -> Unit)
