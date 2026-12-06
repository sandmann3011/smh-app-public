# sags-mit-honig App (Android & iOS)

App für [sags-mit-honig.de](https://www.sags-mit-honig.de) – Kotlin Multiplatform mit Compose
Multiplatform (gemeinsamer Code in `shared/`, Android in `app/`, iOS in `iosApp/`).

## Lizenz

Copyright © 2026 Alexander Seeger

Dieses Programm ist freie Software: Du kannst es unter den Bedingungen der
**GNU Affero General Public License, Version 3** (siehe [`LICENSE`](LICENSE)) weitergeben
und/oder verändern. Es wird in der Hoffnung bereitgestellt, dass es nützlich ist, aber
**ohne jede Gewährleistung**.

Grund für die AGPL ist der Ende-zu-Ende-verschlüsselte Chat auf Basis von
[libsignal](https://github.com/signalapp/libsignal) (AGPL-3.0). Weitere Bibliotheken:
Kotlin, Compose Multiplatform, Ktor, AndroidX (Apache-2.0), AndroidSVG (Apache-2.0),
Firebase/Google Play Services (Google-Nutzungsbedingungen).

## Selbst bauen

- **Android:** `./gradlew :app:assembleDebug`. Für Push-Benachrichtigungen wird eine eigene
  Firebase-Konfiguration `app/google-services.json` benötigt (nicht im öffentlichen Repository).
- **iOS:** `cd iosApp && pod install`, dann `iosApp.xcworkspace` in Xcode öffnen.
