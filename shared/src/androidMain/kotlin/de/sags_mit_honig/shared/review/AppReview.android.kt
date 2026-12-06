package de.sags_mit_honig.shared.review

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.tasks.await

@Composable
actual fun rememberAppReviewLauncher(): suspend () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        suspend {
            val launched = launchInAppReview(context as? Activity)
            if (!launched) {
                // Ersatz: Play Store direkt öffnen
                val url = "https://play.google.com/store/apps/details?id=${context.packageName}"
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }
}

private suspend fun launchInAppReview(activity: Activity?): Boolean {
    if (activity == null) return false
    return try {
        val manager = ReviewManagerFactory.create(activity)
        val info    = manager.requestReviewFlow().await()
        manager.launchReviewFlow(activity, info).await()
        true
    } catch (_: Exception) {
        false
    }
}
