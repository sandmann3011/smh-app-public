import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// ---------------------------------------------------------------------------
// shared – plattformübergreifender Code (Kotlin Multiplatform):
//   commonMain  – Basis für Android, iOS und Web (Browser, WebAssembly)
//   mobileMain  – nur Android und iOS (der Großteil der Oberfläche, wandert nach und nach ins Web)
// ---------------------------------------------------------------------------
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    androidLibrary {
        namespace = "de.sags_mit_honig.shared"
        compileSdk = 36
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        // commonTest auch auf der JVM (Android-Host) ausführen
        withHostTestBuilder {}
    }

    // iPhone (Gerät) + Simulator auf Apple-Silicon-Macs
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    // Browser (WebAssembly): Web-Modul unter www.sags-mit-honig.de/web
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("smhweb")
        browser {
            commonWebpackConfig { outputFileName = "smhweb.js" }
        }
        binaries.executable()
    }

    sourceSets {
        // Nur Android + iOS: alles, was (noch) nicht im Browser läuft. commonMain bleibt die
        // gemeinsame Basis aller Plattformen inklusive Web.
        // Ebenen von Hand verbunden (die Standard-Hierarchie greift mit eigener Ebene nicht mehr)
        val mobileMain by creating { dependsOn(commonMain.get()) }
        androidMain.get().dependsOn(mobileMain)
        val iosMain by creating { dependsOn(mobileMain) }
        iosArm64Main.get().dependsOn(iosMain)
        iosSimulatorArm64Main.get().dependsOn(iosMain)

        commonMain.dependencies {
            // Compose Multiplatform – auf Android wird daraus Jetpack Compose
            implementation(libs.cmp.runtime)
            implementation(libs.cmp.foundation)
            implementation(libs.cmp.ui)
            implementation(libs.cmp.material3)
            implementation(libs.cmp.material.icons.core)
            implementation(libs.cmp.material.icons.extended)

            // Netzwerk (Ktor) + JSON
            implementation(libs.ktor.client.core)
            implementation(libs.kotlinx.serialization.json)
            // Datum/Uhrzeit plattformübergreifend (statt java.time / Calendar)
            api(libs.kotlinx.datetime)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.android)
            // Zurück-Taste, Bild-/Kamera-Auswahl, FileProvider
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            // Standort (Umkreisfilter)
            implementation("com.google.android.gms:play-services-location:21.3.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
            // Play In-App-Bewertung (Bestell-Bestätigung)
            implementation("com.google.android.play:review-ktx:2.0.1")
            // SVG rendern (QR-Code „App weiterempfehlen“)
            implementation("com.caverock:androidsvg-aar:1.4")
        }
        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
            implementation(libs.kotlinx.browser)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// Nur das Web-Modul (wasmJs) auf Compose Multiplatform 1.12.2: behebt die fehlende Bildschirmtastatur
// in iPhone-Safari (Fokus der verborgenen Texteingabe, iOS Safari 27). Android/iOS bleiben auf 1.11.1,
// denn 1.12 verlangt für Android AGP 9.1 und compileSdk 37.
val composeWebVersion = "1.12.2"
configurations.matching { it.name.startsWith("wasmJs") }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group.startsWith("org.jetbrains.compose") &&
            requested.group != "org.jetbrains.compose.material3" &&
            requested.group != "org.jetbrains.compose.material" &&
            requested.version == libs.versions.composeMultiplatform.get()
        ) {
            useVersion(composeWebVersion)
            because("iPhone-Safari: Bildschirmtastatur (Compose 1.12)")
        }
    }
}
// Passende Skiko-Laufzeit für Compose 1.12.2 (das Compose-Gradle-Plugin 1.11.1 brächte sonst 0.144.6 mit)
configurations.matching { it.name == "COMPOSE_SKIKO_JS_WASM_RUNTIME" }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.skiko") useVersion("0.150.2")
    }
}
