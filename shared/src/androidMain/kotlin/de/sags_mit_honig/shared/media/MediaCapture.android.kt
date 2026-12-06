package de.sags_mit_honig.shared.media

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Kamera-App mit Längen- und Größenbegrenzung, damit das Video den Upload nicht sprengt. */
private class CaptureLimitedVideo(private val maxSeconds: Int) : ActivityResultContracts.CaptureVideo() {
    override fun createIntent(context: Context, input: Uri): Intent =
        super.createIntent(context, input)
            .putExtra(MediaStore.EXTRA_DURATION_LIMIT, maxSeconds)
            .putExtra(MediaStore.EXTRA_SIZE_LIMIT, (MAX_UPLOAD_BYTES - 1024 * 1024).toLong())
}

private fun captureFile(context: Context, name: String): File =
    File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, name) }

@Composable
actual fun rememberVideoRecorder(maxSeconds: Int, onRecorded: (PickedFile) -> Unit): VideoRecorderLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnRecorded by rememberUpdatedState(onRecorded)
    var videoFile by remember { mutableStateOf<File?>(null) }
    var pending by remember { mutableStateOf(false) }

    val capture = rememberLauncherForActivityResult(CaptureLimitedVideo(maxSeconds)) { success ->
        val file = videoFile ?: return@rememberLauncherForActivityResult
        if (success && file.length() > 0) scope.launch {
            val bytes = withContext(Dispatchers.IO) { file.readBytes().also { file.delete() } }
            currentOnRecorded(PickedFile(bytes, "video_${System.currentTimeMillis()}.mp4", "video/mp4"))
        }
    }
    fun launch() {
        val file = captureFile(context, "video_${System.currentTimeMillis()}.mp4")
        videoFile = file
        capture.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && pending) launch()
        pending = false
    }
    return remember(capture, permission) {
        object : VideoRecorderLauncher {
            override fun recordVideo() {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                ) launch()
                else { pending = true; permission.launch(Manifest.permission.CAMERA) }
            }
        }
    }
}

@Composable
actual fun rememberAudioRecorder(): AudioRecorder {
    val context = LocalContext.current
    val recorder = remember { AndroidAudioRecorder(context) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) recorder.begin()
    }
    recorder.requestPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(recorder.isRecording) {
        while (recorder.isRecording) { delay(1000); recorder.tick() }
    }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }
    return recorder
}

private class AndroidAudioRecorder(private val context: Context) : AudioRecorder {
    override var isRecording by mutableStateOf(false)
        private set
    override var elapsedSeconds by mutableStateOf(0)
        private set
    var requestPermission: () -> Unit = {}
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    fun tick() { elapsedSeconds++ }

    override fun start() {
        if (isRecording) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) begin() else requestPermission()
    }

    fun begin() {
        val out = captureFile(context, "audio_${System.currentTimeMillis()}.m4a")
        try {
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(64_000)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            elapsedSeconds = 0
            isRecording = true
        } catch (_: Exception) {
            out.delete()
        }
    }

    private fun finish(): File? {
        val r = recorder ?: return null
        recorder = null
        isRecording = false
        val ok = try { r.stop(); true } catch (_: Exception) { false }   // zu kurz → stop() wirft
        r.release()
        return file.takeIf { ok }
    }

    override fun stop(): PickedFile? {
        val f = finish() ?: return null
        val bytes = f.readBytes().also { f.delete() }
        return bytes.takeIf { it.isNotEmpty() }?.let { PickedFile(it, f.name, "audio/mp4") }
    }

    override fun cancel() {
        finish()?.delete()
    }
}
