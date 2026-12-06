package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable

/** Größte Datei, die der Chat-Upload annimmt (Server: 20 MB). */
const val MAX_UPLOAD_BYTES = 20 * 1024 * 1024

/** Startet die Videoaufnahme; das Ergebnis kommt im Callback von [rememberVideoRecorder]. */
interface VideoRecorderLauncher {
    fun recordVideo()
}

/**
 * Videoaufnahme mit der Kamera (Android: Kamera-App mit Größen-/Längenbegrenzung,
 * iOS: Kamera in mittlerer Qualität). Abbruch liefert kein Ergebnis.
 */
@Composable
expect fun rememberVideoRecorder(maxSeconds: Int = 120, onRecorded: (PickedFile) -> Unit): VideoRecorderLauncher

/** Sprachaufnahme (AAC in .m4a). [isRecording] und [elapsedSeconds] sind Compose-Zustand. */
interface AudioRecorder {
    val isRecording: Boolean
    val elapsedSeconds: Int
    /** Fragt bei Bedarf die Mikrofon-Berechtigung ab und beginnt die Aufnahme. */
    fun start()
    /** Beendet die Aufnahme und liefert sie (null, wenn nichts aufgenommen wurde). */
    fun stop(): PickedFile?
    /** Beendet und verwirft die Aufnahme. */
    fun cancel()
}

@Composable
expect fun rememberAudioRecorder(): AudioRecorder
