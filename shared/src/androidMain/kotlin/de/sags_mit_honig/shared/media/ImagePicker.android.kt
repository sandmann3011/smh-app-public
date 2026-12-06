package de.sags_mit_honig.shared.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
actual fun rememberImagePicker(onPicked: (PickedImage) -> Unit): ImagePickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnPicked by rememberUpdatedState(onPicked)
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCamera by remember { mutableStateOf(false) }

    fun deliver(uri: Uri) {
        scope.launch { readPickedImage(context, uri)?.let { currentOnPicked(it) } }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(::deliver)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) cameraUri?.let(::deliver)
    }
    fun launchCamera() {
        createCameraUri(context)?.let { uri -> cameraUri = uri; camera.launch(uri) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && pendingCamera) launchCamera()
        pendingCamera = false
    }

    return remember(gallery, camera, permission) {
        object : ImagePickerLauncher {
            override fun pickFromGallery() = gallery.launch("image/*")
            override fun takePhoto() {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                ) launchCamera()
                else { pendingCamera = true; permission.launch(Manifest.permission.CAMERA) }
            }
        }
    }
}

/** Legt eine leere Bilddatei für die Kamera-App an (FileProvider "<paket>.fileprovider"). */
private fun createCameraUri(context: Context): Uri? =
    try {
        val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
            ?: File(context.filesDir, "Pictures").also { it.mkdirs() }
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (_: Exception) { null }

private suspend fun readPickedImage(context: Context, uri: Uri): PickedImage? = withContext(Dispatchers.IO) {
    try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        var fileName = "bild"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) fileName = cursor.getString(idx) ?: fileName
        }
        if (!fileName.contains('.')) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
            fileName = "$fileName.$ext"
        }
        PickedImage(bytes, fileName, mime)
    } catch (_: Exception) { null }
}

actual fun editImageBytes(bytes: ByteArray, degrees: Int, crop: BildAusschnitt?): ByteArray {
    val deg = ((degrees % 360) + 360) % 360
    if (deg == 0 && (crop == null || crop.istGanz)) return bytes
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
    val rotated = if (deg == 0) bitmap else {
        val matrix = Matrix().apply { postRotate(deg.toFloat()) }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
    val result = if (crop == null || crop.istGanz) rotated else {
        val (x, y, w, h) = crop.inPixeln(rotated.width, rotated.height)
        Bitmap.createBitmap(rotated, x, y, w, h)
    }
    val out = ByteArrayOutputStream()
    result.compress(Bitmap.CompressFormat.JPEG, 90, out)
    return out.toByteArray()
}
