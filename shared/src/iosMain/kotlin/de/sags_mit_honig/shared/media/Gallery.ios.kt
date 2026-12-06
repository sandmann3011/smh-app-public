@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.UIImage
import platform.UIKit.UIImageWriteToSavedPhotosAlbum
import platform.UIKit.UISaveVideoAtPathToSavedPhotosAlbum
import platform.UIKit.UIVideoAtPathIsCompatibleWithSavedPhotosAlbum

// iOS legt Medien in der Mediathek (Aufnahmen) ab; beim ersten Mal fragt iOS nach der Erlaubnis
// (NSPhotoLibraryAddUsageDescription).
actual suspend fun saveToGallery(bytes: ByteArray, fileName: String, mimeType: String): Boolean {
    if (bytes.isEmpty()) return false
    val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
    return if (mimeType.startsWith("video")) {
        val path = NSTemporaryDirectory() + fileName
        if (!data.writeToFile(path, atomically = true)) return false
        if (!UIVideoAtPathIsCompatibleWithSavedPhotosAlbum(path)) return false
        UISaveVideoAtPathToSavedPhotosAlbum(path, null, null, null)
        true
    } else {
        val image = UIImage(data = data) ?: return false   // UIImage(data:) ist failable
        UIImageWriteToSavedPhotosAlbum(image, null, null, null)
        true
    }
}

@Composable
actual fun RequestGallerySavePermission() {}
