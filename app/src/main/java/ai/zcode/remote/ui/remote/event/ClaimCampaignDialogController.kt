package ai.zcode.remote.ui.remote.event

import android.view.Gravity
import android.os.Build
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ai.zcode.remote.data.repository.AppSettingsRepository
import ai.zcode.remote.ui.BaseActivity
import ai.zcode.remote.utils.ToastUtils
import ai.zcode.remote.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Main-thread reminders for task conversations and explicit notification entry. */
class ClaimCampaignDialogController(
    private val activity: BaseActivity,
    private val claim: (String, (Boolean) -> Unit) -> Unit,
) {
    private data class Prompt(val campaign: ClaimCampaign, val explicit: Boolean)
    private val pending = linkedMapOf<String, Prompt>()
    private var dialog: AlertDialog? = null
    private var activePrompt: Prompt? = null
    private var claimKey: String? = null
    private var visible = false
    private var inConversation = false

    fun receive(campaigns: List<ClaimCampaign>, fromNotification: Boolean = false) {
        campaigns.forEach {
            if (it.key != activePrompt?.campaign?.key && it.key != claimKey) {
                pending[it.key] = Prompt(it, fromNotification || pending[it.key]?.explicit == true)
            }
        }
        showNext()
    }

    fun setVisible(value: Boolean) {
        visible = value
        if (value) showNext()
    }

    fun setInConversation(value: Boolean) {
        inConversation = value
        if (!value && activePrompt?.explicit == false && claimKey == null) dialog?.dismiss()
        showNext()
    }

    fun status(key: String, dialogOpen: Boolean) {
        if (dialogOpen) {
            // 前台领取流程已经在 WebView 居中显示。暂缓其它活动提醒，直到用户关闭这一个弹窗。
            claimKey = key
            pending.remove(key)
            activePrompt?.takeIf { it.campaign.key != key }?.let { pending[it.campaign.key] = it }
            dialog?.dismiss()
        } else if (claimKey == key) {
            claimKey = null
            showNext()
        }
    }

    fun pageStarted() {
        // 整页重载会销毁 JS 弹窗，释放原页面的领取占用。
        if (dialog == null) claimKey = null
    }

    private fun showNext() {
        if (!visible || activity.isFinishing || activity.isDestroyed || dialog != null || claimKey != null) return
        val entry = pending.values.firstOrNull { it.explicit || inConversation } ?: return
        val campaign = entry.campaign
        pending.remove(campaign.key)
        activePrompt = entry
        val prompt = MaterialAlertDialogBuilder(activity)
            .setTitle(campaign.title)
            .setMessage(campaign.detail)
            .setNegativeButton(R.string.claim_action_later, null)
            .setPositiveButton(R.string.claim_action_claim, null)
            .create()
        show(prompt)
        bindClaimAction(prompt, campaign.key)
    }

    private fun bindClaimAction(prompt: AlertDialog, key: String) {
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            prompt.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            claimKey = key
            claim(key) { accepted ->
                if (accepted) {
                    // Let the WebView's verification popup receive touches.
                    prompt.dismiss()
                } else if (claimKey == key) {
                    claimKey = null
                    if (dialog === prompt) {
                        prompt.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        ToastUtils.show(activity, activity.getString(R.string.claim_not_ready))
                    } else {
                        showNext()
                    }
                }
            }
        }
    }

    private fun show(prompt: AlertDialog) {
        dialog = prompt
        prompt.setOnDismissListener {
            if (dialog === prompt) {
                dialog = null
                activePrompt = null
                showNext()
            }
        }
        prompt.show()
        prompt.window?.apply {
            setGravity(Gravity.CENTER)
            // Center in the entire phone display, including the cutout/status-bar inset.
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            attributes = attributes.apply {
                if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
            }
            if (AppSettingsRepository.getInstance(activity).isFullscreenEnabled()) {
                WindowCompat.setDecorFitsSystemWindows(this, false)
                WindowCompat.getInsetsController(this, decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    fun clear() {
        visible = false
        pending.clear()
        claimKey = null
        activePrompt = null
        inConversation = false
        val previous = dialog
        dialog = null
        previous?.setOnDismissListener(null)
        previous?.dismiss()
    }
}
