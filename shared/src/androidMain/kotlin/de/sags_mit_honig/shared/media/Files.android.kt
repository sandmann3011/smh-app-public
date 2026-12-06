package de.sags_mit_honig.shared.media

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import de.sags_mit_honig.shared.net.SessionCookieJar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit): FilePickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnPicked by rememberUpdatedState(onPicked)
    fun deliver(uri: Uri?) {
        if (uri != null) scope.launch { readPickedFile(context, uri)?.let { currentOnPicked(it) } }
    }
    val getContent = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), ::deliver)
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::deliver)
    return remember(getContent, openDocument) {
        object : FilePickerLauncher {
            override fun pick(mimeTypes: List<String>) {
                if (mimeTypes.size == 1) getContent.launch(mimeTypes.first())
                else openDocument.launch(mimeTypes.toTypedArray())
            }
        }
    }
}

private suspend fun readPickedFile(context: Context, uri: Uri): PickedFile? = withContext(Dispatchers.IO) {
    try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        var name = "datei"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { name = it }
        }
        if (!name.contains('.')) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { name = "$name.$it" }
        }
        PickedFile(bytes, name, mime)
    } catch (_: Exception) { null }
}

@Composable
actual fun rememberFileOpener(): (fileName: String, mimeType: String, bytes: ByteArray) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { name, mime, bytes ->
            try {
                val dir = File(context.cacheDir, "open").also { it.mkdirs() }
                val file = File(dir, name).also { it.writeBytes(bytes) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(intent, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }
}

@Composable
actual fun rememberFileDownloader(): (url: String, fileName: String, mimeType: String, title: String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { url, fileName, mime, title ->
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(title)
                SessionCookieJar.cookieHeader()?.let { addRequestHeader("Cookie", it) }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                setMimeType(mime)
            }
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
        }
    }
}
