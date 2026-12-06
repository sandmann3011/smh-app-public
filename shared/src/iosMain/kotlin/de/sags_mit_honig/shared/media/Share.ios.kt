@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberSharer(): (subject: String, text: String, attachment: ShareAttachment?) -> Unit = remember {
    { _, text, attachment ->
        val items = mutableListOf<Any>(text)
        attachment?.let { a ->
            val fileUrl = NSURL.fileURLWithPath(NSTemporaryDirectory() + a.fileName)
            val data = a.bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = a.bytes.size.convert()) }
            if (data.writeToURL(fileUrl, atomically = true)) items += fileUrl
        }
        val controller = UIActivityViewController(activityItems = items, applicationActivities = null)
        topViewController()?.let { top ->
            // iPad: Teilen-Blatt braucht einen Anker
            controller.popoverPresentationController?.sourceView = top.view
            top.presentViewController(controller, animated = true, completion = null)
        }
    }
}

@Suppress("DEPRECATION")
private fun topViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}
