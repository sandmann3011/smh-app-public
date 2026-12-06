package de.sags_mit_honig.shared.media

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

@Composable
actual fun rememberSharer(): (subject: String, text: String, attachment: ShareAttachment?) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { subject, text, attachment ->
            val fileUri = attachment?.let {
                try {
                    val dir = File(context.cacheDir, "share").also { d -> d.mkdirs() }
                    val file = File(dir, it.fileName).also { f -> f.writeBytes(it.bytes) }
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                } catch (_: Exception) { null }
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
                if (fileUri != null) {
                    type = attachment.mimeType
                    putExtra(Intent.EXTRA_STREAM, fileUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
            }
            context.startActivity(Intent.createChooser(intent, subject))
        }
    }
}
