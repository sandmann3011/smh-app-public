# R8 darf den App-Code möglichst weit verkleinern und optimieren. Kotlin, Coroutines,
# Compose, Ktor und kotlinx-serialization bringen eigene, gezielte Regeln mit
# (consumer rules) – pauschale „-keep class …“-Regeln für diese Bibliotheken
# verhinderten die Optimierung (Play Console: DEX-Optimierung nur 22 %).

# Signal Protocol (libsignal-android): native Bibliothek ruft Klassen und Methoden
# per JNI über ihren Namen auf – nichts umbenennen oder entfernen
-keep class org.signal.libsignal.** { *; }
-dontwarn org.signal.libsignal.**

# AndroidX Security (verschlüsselte Einstellungen, Tink intern per Reflexion)
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.errorprone.annotations.**

# WebView JavaScript interfaces (derzeit keine, schadet nicht)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Ktor: optionale Abhängigkeiten, die auf Android fehlen
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**

# Anmeldung mit Google (Credential Manager lädt den Anbieter per Reflexion)
-keep class androidx.credentials.playservices.** { *; }

# Lesbare Absturzberichte in der Play Console (Mapping-Datei wird mit hochgeladen)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
