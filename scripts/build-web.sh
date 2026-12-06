#!/bin/sh
# Baut das Vereinsportal (wasmJs) für die Produktion und legt es nach smh-server/web/
# – von dort wird es nach www.sags-mit-honig.de/web/ hochgeladen.
# Vorher den lokalen Dev-Server (preview „smh-web“) stoppen, sonst kollidieren die Gradle-Läufe.
set -e
cd "$(dirname "$0")/.."
ZIEL="${1:-../smh-server/web}"

./gradlew :shared:wasmJsBrowserDistribution -q
QUELLE=shared/build/dist/wasmJs/productionExecutable

# Alten Build entfernen, .htaccess behalten
find "$ZIEL" -mindepth 1 ! -name .htaccess -exec rm -rf {} +
rsync -a --exclude '*.map' --exclude '*.LICENSE.txt' "$QUELLE/" "$ZIEL/"

echo "Fertig: $ZIEL"
du -sh "$ZIEL"
echo "Hochladen: kompletten Ordner nach /web/ (alte .wasm-Dateien dort vorher löschen)."
