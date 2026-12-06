// Umgehung für Safari 27.2 (WebKit-Bug 329421, JetBrains CMP-10986):
// Safari übergibt Gleitkommazahlen 0/1, die per JS-Endaufruf (tail call) in WebAssembly gehen,
// nach der Optimierung als NaN. Skikos Export-Hüllen haben genau diese Form
//   (...a) => (name = loadedWasm._["name"])(...a)
// → WebGL zeichnet nichts, die Seite bleibt weiß (Eingaben funktionieren weiter).
// Ein Aufruf innerhalb von try steht nicht in Endposition; das Verhalten bleibt sonst gleich.
'use strict';

const HUELLE = /\(\.\.\.([A-Za-z_$][\w$]*)\)\s*=>\s*\(([A-Za-z_$][\w$]*)\s*=\s*([A-Za-z_$][\w$]*)\._(\[\s*"[^"]+"\s*\]|\.[A-Za-z_$][\w$]*)\)\(\.\.\.\1\)/g;

function umschreiben(quelle) {
    let anzahl = 0;
    const neu = quelle.replace(HUELLE, (_, rest, bindung, halter, glied) => {
        anzahl++;
        return `(...${rest}) => { try { return (${bindung} = ${halter}._${glied})(...${rest}); } catch (e) { throw e; } }`;
    });
    return { neu, anzahl };
}

/** Findet verbliebene Endaufruf-Hüllen (auch in verkleinerter Form). */
function finden(quelle) {
    const kurz = /\(\.\.\.([A-Za-z_$][\w$]*)\)=>\(([A-Za-z_$][\w$]*)=([A-Za-z_$][\w$]*)\._(\[\s*"[^"]+"\s*\]|\.[A-Za-z_$][\w$]*)\)\(\.\.\.\1\)/g;
    return (quelle.match(HUELLE) || []).length + (quelle.match(kurz) || []).length;
}

module.exports = function skikoOhneEndaufruf(quelle) {
    const { neu, anzahl } = umschreiben(quelle);
    if (anzahl === 0) {
        throw new Error('skiko-no-tail-call: keine Skiko-Hüllen gefunden in ' + this.resourcePath +
            ' – Form hat sich geändert, Safari-27.2-Umgehung prüfen.');
    }
    return neu;
};
module.exports.umschreiben = umschreiben;
module.exports.finden = finden;
