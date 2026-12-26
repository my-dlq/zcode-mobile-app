package ai.zcode.remote.ui.main

import ai.zcode.remote.BuildConfig
import ai.zcode.remote.R
import ai.zcode.remote.data.model.UpdateInfo
import ai.zcode.remote.data.repository.UpdateRepository
import ai.zcode.remote.databinding.DialogUpdateBinding
import ai.zcode.remote.utils.ToastUtils
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import java.io.File
import java.util.Locale

/**
 * 更新对话框：展示新版本信息 → 确认后应用内下载（进度条）→ 完成后拉起系统安装器。
 *
 * 「忽略此版本」写入 UpdateRepository，仅影响启动静默检查；手动检查永远弹窗。
 */
class UpdateDialog : DialogFragment() {

    private var _binding: DialogUpdateBinding? = null
    private val binding get() = _binding!!

    private lateinit var updateInfo: UpdateInfo
    private var downloader: UpdateDownloader? = null
    private var readyFile: File? = null
    private var state = UpdateInstallState.DOWNLOAD
    private var problem: ApkProblem? = null

    // 设置页没有约定 resultCode。只消费本次请求，部分系统仅触发 onResume。
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (_binding != null && ::updateInfo.isInitialized) resumeInstall()
    }

    fun setUpdateInfo(info: UpdateInfo) {
        this.updateInfo = info
        arguments = (arguments ?: Bundle()).apply { putSerializable(ARG_UPDATE_INFO, info) }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogUpdateBinding.inflate(LayoutInflater.from(context))

        val dialog = AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        // Fragment 重建不保留普通字段，更新信息必须从参数恢复。
        if (!::updateInfo.isInitialized) {
            @Suppress("DEPRECATION")
            val restored = arguments?.getSerializable(ARG_UPDATE_INFO) as? UpdateInfo
            if (restored != null) updateInfo = restored
        }
        if (!::updateInfo.isInitialized) {
            // 兼容没有参数的旧恢复状态，关闭空弹窗且不访问未创建的下载器。
            binding.root.post { if (isAdded) dismissAllowingStateLoss() }
            return dialog
        }

        val pending = UpdateRepository.getInstance(requireContext()).pendingUpdate()
        state = UpdateInstallState.restore(
            waiting = savedInstanceState?.getBoolean(STATE_WAITING) == true,
            hasSavedApk = pending?.versionName == updateInfo.versionName,
        )
        problem = savedInstanceState?.getString(STATE_PROBLEM)?.let { name ->
            ApkProblem.entries.find { it.name == name }
        }
        initView()
        showActions()
        return dialog
    }

    private fun initView() {
        binding.tvUpdateTitle.text = getString(R.string.update_found_title, updateInfo.versionName)
        binding.tvCurrentVersion.text = getString(R.string.update_current_version, BuildConfig.VERSION_NAME)
        binding.tvFileSize.text = getString(R.string.update_file_size, formatFileSize(updateInfo.fileSize))

        if (updateInfo.releaseNotes.isNotBlank()) {
            UpdateNotesRenderer.render(binding.tvReleaseNotes, updateInfo.releaseNotes)
        } else {
            binding.tvReleaseNotes.visibility = View.GONE
            binding.scrollReleaseNotes.visibility = View.GONE
        }

        binding.btnIgnore.setOnClickListener {
            UpdateRepository.getInstance(requireContext()).setIgnoredVersion(updateInfo.versionName)
            ToastUtils.show(requireContext(), getString(R.string.toast_update_ignored, updateInfo.versionName))
            dismiss()
        }

        binding.btnLater.setOnClickListener { dismiss() }

        binding.btnUpdateNow.setOnClickListener {
            if (problem == ApkProblem.DOWNGRADE) {
                val manager = parentFragmentManager
                dismissNow()
                manager.setFragmentResult(REQUEST_RECHECK, Bundle.EMPTY)
            } else {
                prepareInstall()
            }
        }
        binding.btnCancelDownload.setOnClickListener {
            finishTask()
            showActions()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // 从授权页恢复时，即使进程被回收也只允许复查本地文件。
        outState.putBoolean(STATE_WAITING, state.resumeAfterRecreation)
        outState.putString(STATE_PROBLEM, problem?.name)
    }

    override fun onResume() {
        super.onResume()
        if (!::updateInfo.isInitialized || _binding == null) return
        when {
            state == UpdateInstallState.WAITING_FOR_SETTINGS -> resumeInstall()
            readyFile != null -> launchIfResumed()
        }
    }

    private fun canInstall(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        requireContext().packageManager.canRequestPackageInstalls()

    private fun resumeInstall() {
        if (state != UpdateInstallState.WAITING_FOR_SETTINGS) return
        state = state.settingsReturned(canInstall())
        if (state == UpdateInstallState.RECHECKING) prepareInstall()
        else showActions(R.string.update_permission_needed)
    }

    private fun prepareInstall() {
        if (downloader != null || state == UpdateInstallState.WAITING_FOR_SETTINGS) return
        val task = UpdateDownloader(requireContext().applicationContext)
        downloader = task
        problem = null
        with(binding) {
            layoutProgress.isVisible = true
            tvInstallStatus.isVisible = false
            scrollReleaseNotes.isVisible = false
            progressBar.progress = 0
            progressBar.isIndeterminate = true
            tvProgressText.setText(if (state.localOnly) R.string.update_verifying else R.string.update_downloading_preparing)
            btnIgnore.isVisible = false
            btnLater.isVisible = false
            btnUpdateNow.isVisible = false
            btnCancelDownload.setText(if (state.localOnly) R.string.action_cancel else R.string.action_cancel_download)
            btnCancelDownload.isVisible = true
        }

        task.prepare(
            updateInfo, state.localOnly,
            listener = { percent, bytes, total ->
                binding.progressBar.isIndeterminate = percent == 100
                binding.progressBar.progress = percent
                binding.tvProgressText.text = if (percent == 100) getString(R.string.update_verifying)
                    else getString(R.string.update_downloading, percent, formatFileSize(bytes), formatFileSize(total))
            },
            onCompleted = { file ->
                val returning = state == UpdateInstallState.RECHECKING
                finishTask()
                state = UpdateInstallState.SAVED
                readyFile = file
                launchIfResumed(allowSettings = !returning)
            },
            onInvalid = { issue ->
                finishTask()
                state = UpdateInstallState.DOWNLOAD
                problem = issue
                showActions()
            },
            onError = { message ->
                finishTask()
                if (state.localOnly) {
                    showActions(R.string.update_apk_unverified)
                } else {
                    showActions()
                    ToastUtils.showLong(requireContext(), getString(R.string.toast_download_failed, message))
                }
            },
        )
    }

    private fun finishTask() {
        downloader?.shutdown()
        downloader = null
        if (state == UpdateInstallState.RECHECKING) state = UpdateInstallState.SAVED
    }

    private fun launchIfResumed(allowSettings: Boolean = true) {
        val file = readyFile ?: return
        if (!isResumed || parentFragmentManager.isStateSaved || isRemoving) return
        readyFile = null
        val context = requireContext()
        if (!canInstall()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                showActions(R.string.update_permission_needed)
                if (!allowSettings) return
                state = UpdateInstallState.WAITING_FOR_SETTINGS
                try {
                    settingsLauncher.launch(Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ))
                } catch (_: Exception) {
                    state = UpdateInstallState.SAVED
                    showActions(R.string.toast_install_redirect_failed)
                }
            }
            return
        }

        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            // 取消系统确认后可以直接继续，无需回到关于页重新检查版本。
            showActions()
        } catch (_: Exception) {
            showActions(R.string.toast_install_launch_failed)
        }
    }

    private fun showActions(message: Int? = null) = with(binding) {
        val issue = problem
        val status = message ?: issue?.message ?: if (state.localOnly) R.string.update_downloaded else null
        layoutProgress.isVisible = false
        btnCancelDownload.isVisible = false
        btnLater.isVisible = true
        btnIgnore.isVisible = !state.localOnly && issue == null
        scrollReleaseNotes.isVisible = updateInfo.releaseNotes.isNotBlank() && status == null
        tvInstallStatus.isVisible = status != null
        if (status != null) tvInstallStatus.setText(status)
        btnUpdateNow.isVisible = issue != ApkProblem.SIGNATURE && issue != ApkProblem.WRONG_PACKAGE
        btnUpdateNow.setText(when {
            issue == ApkProblem.DOWNGRADE -> R.string.action_check_update
            issue != null -> R.string.update_redownload
            state.localOnly && !canInstall() -> R.string.update_allow
            state.localOnly -> R.string.update_continue
            else -> R.string.action_update_now
        })
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "--"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1) String.format(Locale.US, "%.1f MB", mb)
        else String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }

    override fun onDestroyView() {
        downloader?.shutdown()
        downloader = null
        readyFile = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        internal const val REQUEST_RECHECK = "update_recheck"
        private const val STATE_WAITING = "update_waiting"
        private const val STATE_PROBLEM = "update_problem"
        private const val ARG_UPDATE_INFO = "update_info"
        fun newInstance(info: UpdateInfo): UpdateDialog {
            return UpdateDialog().apply {
                setUpdateInfo(info)
            }
        }
    }
}
