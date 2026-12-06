@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGImageAlphaInfo
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

@Composable
actual fun rememberImagePicker(onPicked: (PickedImage) -> Unit): ImagePickerLauncher {
    val currentOnPicked by rememberUpdatedState(onPicked)
    return remember { IosImagePicker { currentOnPicked(it) } }
}

private class IosImagePicker(private val onPicked: (PickedImage) -> Unit) : ImagePickerLauncher {

    // Delegates werden von UIKit nur schwach referenziert – hier festhalten.
    private var galleryDelegate: NSObject? = null
    private var cameraDelegate: NSObject? = null

    override fun pickFromGallery() {
        val config = PHPickerConfiguration().apply {
            setFilter(PHPickerFilter.imagesFilter)
            setSelectionLimit(1)
        }
        val picker = PHPickerViewController(configuration = config)
        val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null)
                val result = didFinishPicking.firstOrNull() as? PHPickerResult ?: return
                result.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
                    val image = data?.let { UIImage(data = it) } ?: return@loadDataRepresentationForTypeIdentifier
                    deliver(image)
                }
            }
        }
        galleryDelegate = delegate
        picker.delegate = delegate
        topViewController()?.presentViewController(picker, animated = true, completion = null)
    }

    override fun takePhoto() {
        val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(camera)) return  // z. B. Simulator
        val picker = UIImagePickerController().apply { sourceType = camera }
        val delegate = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                picker.dismissViewControllerAnimated(true, null)
                (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)?.let(::deliver)
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, null)
            }
        }
        cameraDelegate = delegate
        picker.delegate = delegate
        topViewController()?.presentViewController(picker, animated = true, completion = null)
    }

    /** Als JPEG (HEIC & Co. werden umgewandelt), Ausrichtung fest eingerechnet, auf dem Main-Thread. */
    private fun deliver(image: UIImage) {
        val aufrecht = image.normalizedOrientation()
        // Bilder mit Transparenz (z. B. Etikett-Vorlagen) als PNG behalten, sonst JPEG
        val picked = if (aufrecht.hatTransparenz()) {
            val png = UIImagePNGRepresentation(aufrecht) ?: return
            PickedImage(png.toByteArray(), "bild.png", "image/png")
        } else {
            val jpeg = UIImageJPEGRepresentation(aufrecht, 0.9) ?: return
            PickedImage(jpeg.toByteArray(), "bild.jpg", "image/jpeg")
        }
        dispatch_async(dispatch_get_main_queue()) { onPicked(picked) }
    }
}

/** Hat das Bild einen Alphakanal? */
private fun UIImage.hatTransparenz(): Boolean {
    val alpha = CGImageGetAlphaInfo(CGImage ?: return false)
    return alpha == CGImageAlphaInfo.kCGImageAlphaFirst || alpha == CGImageAlphaInfo.kCGImageAlphaLast ||
        alpha == CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst || alpha == CGImageAlphaInfo.kCGImageAlphaPremultipliedLast
}

/** Zeichnet Kamerafotos mit EXIF-Drehung aufrecht neu, damit der Server sie richtig herum bekommt. */
private fun UIImage.normalizedOrientation(): UIImage {
    if (imageOrientation == UIImageOrientation.UIImageOrientationUp) return this
    val format = UIGraphicsImageRendererFormat.defaultFormat().also { it.scale = scale }
    val renderer = UIGraphicsImageRenderer(size = size, format = format)
    return size.useContents {
        val w = width; val h = height
        renderer.imageWithActions { drawInRect(CGRectMake(0.0, 0.0, w, h)) }
    }
}

@Suppress("DEPRECATION")
private fun topViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

actual fun editImageBytes(bytes: ByteArray, degrees: Int, crop: BildAusschnitt?): ByteArray {
    val deg = ((degrees % 360) + 360) % 360
    if (deg == 0 && (crop == null || crop.istGanz)) return bytes
    val image = Image.makeFromEncoded(bytes)
    // Größe nach dem Drehen, darin der gewünschte Ausschnitt in Pixeln
    val (rw, rh) = if (deg % 180 == 0) image.width to image.height else image.height to image.width
    val (x, y, w, h) = if (crop == null || crop.istGanz) listOf(0, 0, rw, rh) else crop.inPixeln(rw, rh)
    val surface = Surface.makeRasterN32Premul(w, h)
    surface.canvas.apply {
        translate(-x.toFloat(), -y.toFloat())
        translate(rw / 2f, rh / 2f)
        rotate(deg.toFloat())
        translate(-image.width / 2f, -image.height / 2f)
        drawImage(image, 0f, 0f)
    }
    return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 90)?.bytes ?: bytes
}
