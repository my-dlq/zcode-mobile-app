package ai.zcode.remote.utils

import ai.zcode.remote.R
import android.content.Context
import android.content.Intent
import android.net.Uri

internal object GitHubProject {
    private const val REPO = "my-dlq/zcode-mobile-app"
    const val URL_WEB = "https://github.com/$REPO"
    const val URL_API = "https://api.github.com/repos/$REPO"

    fun open(context: Context) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(URL_WEB)))
        } catch (_: Exception) {
            ToastUtils.show(context, context.getString(R.string.toast_no_browser))
        }
    }
}
