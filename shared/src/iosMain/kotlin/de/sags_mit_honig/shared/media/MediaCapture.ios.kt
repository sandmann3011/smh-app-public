@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import androidx.compose.runtime.*
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.delay
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIApplication
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerCameraCaptureMode
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerMediaURL
import platform.UIKit.UIImagePickerControllerQualityTypeMedium
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

@Composable
actual fun rememberVideoRecorder(maxSeconds: Int, onRecorded: (PickedFile) -> Unit): VideoRecorderLauncher {
    val currentOnRecorded by rememberUpdatedState(onRecorded)
    return remember { IosVideoRecorder(maxSeconds) { currentOnRecorded(it) } }
}

private class IosVideoRecorder(private val maxSeconds: Int, private val onRecorded: (PickedFile) -> Unit) : VideoRecorderLauncher {
    private var delegate: NSObject? = null   // UIKit hält Delegates nur schwach

    override fun recordVideo() {
        val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(camera)) return  // z. B. Simulator
        val picker = UIImagePickerController().apply {
            sourceType = camera
            mediaTypes = listOf("public.movie")
            cameraCaptureMode = UIImagePickerControllerCameraCaptureMode.UIImagePickerControllerCameraCaptureModeVideo
            videoMaximumDuration = maxSeconds.toDouble()
            videoQuality = UIImagePickerControllerQualityTypeMedium
        }
        val d = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                picker.dismissViewControllerAnimated(true, null)
                val url = didFinishPickingMediaWithInfo[UIImagePickerControllerMediaURL] as? NSURL ?: return
                val data = NSData.dataWithContentsOfURL(url) ?: return
                val file = PickedFile(data.toBytes(), "video_${nowSeconds()}.mov", "video/quicktime")
                dispatch_async(dispatch_get_main_queue()) { onRecorded(file) }
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, null)
            }
        }
        delegate = d
        picker.delegate = d
        topController()?.presentViewController(picker, animated = true, completion = null)
    }
}

@Composable
actual fun rememberAudioRecorder(): AudioRecorder {
    val recorder = remember { IosAudioRecorder() }
    LaunchedEffect(recorder.isRecording) {
        while (recorder.isRecording) { delay(1000); recorder.tick() }
    }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }
    return recorder
}

private class IosAudioRecorder : AudioRecorder {
    override var isRecording by mutableStateOf(false)
        private set
    override var elapsedSeconds by mutableStateOf(0)
        private set
    private var recorder: AVAudioRecorder? = null
    private var url: NSURL? = null

    fun tick() { elapsedSeconds++ }

    override fun start() {
        if (isRecording) return
        val session = AVAudioSession.sharedInstance()
        @Suppress("DEPRECATION")
        session.requestRecordPermission { granted ->
            if (granted) dispatch_async(dispatch_get_main_queue()) { begin() }
        }
    }

    private fun begin() {
        if (isRecording) return
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, error = null)
        session.setActive(true, error = null)
        val fileUrl = NSURL.fileURLWithPath(NSTemporaryDirectory() + "audio_${nowSeconds()}.m4a")
        val settings = mapOf<Any?, Any?>(
            AVFormatIDKey to kAudioFormatMPEG4AAC,
            AVSampleRateKey to 44_100.0,
            AVNumberOfChannelsKey to 1,
            AVEncoderBitRateKey to 64_000,
        )
        val r = AVAudioRecorder(uRL = fileUrl, settings = settings, error = null)
        if (!r.record()) return
        recorder = r
        url = fileUrl
        elapsedSeconds = 0
        isRecording = true
    }

    private fun finish(): NSURL? {
        val r = recorder ?: return null
        recorder = null
        isRecording = false
        r.stop()
        AVAudioSession.sharedInstance().setActive(false, error = null)
        return url
    }

    override fun stop(): PickedFile? {
        val fileUrl = finish() ?: return null
        val data = NSData.dataWithContentsOfURL(fileUrl)
        NSFileManager.defaultManager.removeItemAtURL(fileUrl, error = null)
        val bytes = data?.toBytes()?.takeIf { it.isNotEmpty() } ?: return null
        return PickedFile(bytes, fileUrl.lastPathComponent ?: "audio.m4a", "audio/mp4")
    }

    override fun cancel() {
        finish()?.let { NSFileManager.defaultManager.removeItemAtURL(it, error = null) }
    }
}

private fun nowSeconds(): Long = NSDate().timeIntervalSince1970.toLong()

@Suppress("DEPRECATION")
private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

private fun NSData.toBytes(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}
