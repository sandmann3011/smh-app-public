@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.launch
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSInteger
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit): FilePickerLauncher {
    val currentOnPicked by rememberUpdatedState(onPicked)
    return remember { IosFilePicker { currentOnPicked(it) } }
}

private class IosFilePicker(private val onPicked: (PickedFile) -> Unit) : FilePickerLauncher {
    private var delegate: NSObject? = null  // UIKit hält den Delegate nur schwach

    override fun pick(mimeTypes: List<String>) {
        val types = mimeTypes.mapNotNull { mime ->
            when {
                mime == "*/*" -> UTTypeItem
                mime.endsWith("/*") -> UTType.typeWithIdentifier("public.${mime.substringBefore('/')}")
                else -> UTType.typeWithMIMEType(mime)
            }
        }.ifEmpty { listOf(UTTypeItem) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
                val data = NSData.dataWithContentsOfURL(url) ?: return
                val name = url.lastPathComponent ?: "datei"
                val mime = url.pathExtension?.let { UTType.typeWithFilenameExtension(it)?.preferredMIMEType }
                    ?: "application/octet-stream"
                onPicked(PickedFile(data.toBytes(), name, mime))
            }
        }
        delegate = d
        picker.delegate = d
        topViewController()?.presentViewController(picker, animated = true, completion = null)
    }
}

@Composable
actual fun rememberFileOpener(): (fileName: String, mimeType: String, bytes: ByteArray) -> Unit = remember {
    var dataSource: NSObject? = null
    val opener: (String, String, ByteArray) -> Unit = { name, _, bytes ->
        val url = writeTempFile(name, bytes)
        if (url != null) {
            val ds = object : NSObject(), QLPreviewControllerDataSourceProtocol {
                override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1
                // NSURL erfüllt QLPreviewItem nur per Kategorie – in Kotlin nicht als Typ
                // erkennbar (Cast stürzt ab). Deshalb ein eigenes Vorschau-Objekt.
                val item = FilePreviewItem(url, name)
                override fun previewController(controller: QLPreviewController, previewItemAtIndex: NSInteger): QLPreviewItemProtocol = item
            }
            dataSource = ds
            val preview = QLPreviewController().apply { this.dataSource = ds }
            topViewController()?.presentViewController(preview, animated = true, completion = null)
        }
    }
    opener
}

@Composable
actual fun rememberFileDownloader(): (url: String, fileName: String, mimeType: String, title: String) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        { url, fileName, _, _ ->
            scope.launch {
                val bytes = try {
                    SmhHttp.detached { SmhHttp.redirectingClient.get(url) }.takeIf { it.status.value == 200 }?.readRawBytes()
                } catch (_: Exception) { null }
                val file = bytes?.let { writeTempFile(fileName, it) } ?: return@launch
                // Teilen-Blatt bietet „In Dateien sichern“ an
                val controller = UIActivityViewController(activityItems = listOf(file), applicationActivities = null)
                topViewController()?.let { top ->
                    controller.popoverPresentationController?.sourceView = top.view
                    top.presentViewController(controller, animated = true, completion = null)
                }
            }
        }
    }
}

private fun writeTempFile(name: String, bytes: ByteArray): NSURL? {
    val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
    val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.convert()) }
    return if (data.writeToURL(url, atomically = true)) url else null
}

private fun NSData.toBytes(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return out
}

@Suppress("DEPRECATION")
private fun topViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

/** Vorschau-Eintrag für QLPreviewController (Datei-URL + angezeigter Titel). */
private class FilePreviewItem(private val url: NSURL, private val title: String) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
    override fun previewItemTitle(): String = title
}
