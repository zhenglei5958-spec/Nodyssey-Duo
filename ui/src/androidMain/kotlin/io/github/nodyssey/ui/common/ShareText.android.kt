package io.github.nodyssey.ui.common

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberShareText(): (text: String, chooserTitle: String?) -> Unit {
    val context = LocalContext.current
    return { text, chooserTitle ->
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (!chooserTitle.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TITLE, chooserTitle)
                }
                clipData = ClipData.newPlainText(chooserTitle.orEmpty(), text)
            }
        val chooser = Intent.createChooser(send, chooserTitle)
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
