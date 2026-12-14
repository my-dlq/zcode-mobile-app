package ai.zcode.remote.ui.settings

import ai.zcode.remote.R
import ai.zcode.remote.data.model.UserScript
import ai.zcode.remote.data.repository.UserScriptRepository
import ai.zcode.remote.data.repository.UserScriptRepository.ImportResult
import ai.zcode.remote.databinding.ActivityUserScriptSettingsBinding
import ai.zcode.remote.databinding.DialogImportUserScriptUrlBinding
import ai.zcode.remote.databinding.ItemUserScriptBinding
import ai.zcode.remote.ui.BaseActivity
import ai.zcode.remote.utils.ToastUtils
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.webkit.WebViewFeature
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

class UserScriptSettingsActivity : BaseActivity() {
    private lateinit var binding: ActivityUserScriptSettingsBinding
    private lateinit var repository: UserScriptRepository
    private val worker = Executors.newSingleThreadExecutor()
    private val rows = linkedMapOf<String, ItemUserScriptBinding>()
    private var busy = false
    private var lastImportUrl = ""
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> render() }

    private val importPicker = registerForActivityResult(object : ActivityResultContracts.OpenMultipleDocuments() {
        override fun createIntent(context: Context, input: Array<String>): Intent {
            // 部分厂商的默认文件管理器会隐藏脚本目录，让用户可以选系统文件选择器。
            return Intent.createChooser(super.createIntent(context, input), context.getString(R.string.user_scripts_import))
        }
    }) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        runFileOperation {
            val results = uris.distinct().map(repository::importScript)
            val imported = results.count { it == ImportResult.IMPORTED }
            val reason = results.firstOrNull { it != ImportResult.IMPORTED }?.let { importError(it) }
            when {
                reason == null -> getString(R.string.user_scripts_imported, imported)
                imported == 0 -> reason
                else -> getString(R.string.user_scripts_import_partial, imported, results.size - imported, reason)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityUserScriptSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        repository = UserScriptRepository.getInstance(this)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnImport.setOnClickListener {
            // 文件管理器对 .js 的 MIME 类型不一致，导入时再检查扩展名与内容。
            importPicker.launch(arrayOf("*/*"))
        }
        binding.btnImportUrl.setOnClickListener { showImportUrlDialog() }
        binding.tvUnsupported.isVisible = !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }

    override fun onStart() {
        super.onStart()
        repository.observe(settingsListener)
        render()
    }

    override fun onStop() {
        repository.stopObserving(settingsListener)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun render() {
        val state = repository.getState()
        binding.switchScripts.setOnCheckedChangeListener(null)
        binding.switchScripts.isChecked = state.enabled
        binding.switchScripts.setOnCheckedChangeListener { _, checked -> repository.setEnabled(checked) }
        binding.btnImport.isEnabled = !busy
        binding.btnImportUrl.isEnabled = !busy
        binding.tvEmpty.isVisible = state.scripts.isEmpty()
        binding.tvImported.isVisible = state.scripts.isNotEmpty()
        if (rows.keys.toList() != state.scripts.map { it.id }) {
            rows.clear()
            binding.scriptList.removeAllViews()
            state.scripts.forEach { script ->
                val row = ItemUserScriptBinding.inflate(layoutInflater, binding.scriptList, false)
                row.tvScriptName.text = script.name
                row.btnDelete.contentDescription = getString(R.string.user_scripts_delete_item, script.name)
                row.btnDelete.setOnClickListener { confirmDeletion(script) }
                rows[script.id] = row
                binding.scriptList.addView(row.root)
            }
        }
        state.scripts.forEach { script ->
            val row = rows.getValue(script.id)
            row.btnDelete.isEnabled = !busy
            row.tvLegacyDisabled.isVisible = state.enabled && !script.enabled
        }
    }

    private fun showImportUrlDialog() {
        val builder = MaterialAlertDialogBuilder(this)
        val content = DialogImportUserScriptUrlBinding.inflate(layoutInflater.cloneInContext(builder.context))
        val dialog = builder
            .setTitle(R.string.user_scripts_import_url)
            .setView(content.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.user_scripts_url_submit, null)
            .create()
        val input = content.etScriptUrl
        input.setText(lastImportUrl)
        input.setSelection(input.length())
        input.doAfterTextChanged { content.tilScriptUrl.error = null }
        input.requestFocus()

        fun submit() {
            val address = input.text.toString().trim()
            if (UserScriptRepository.parseImportUrl(address) == null) {
                content.tilScriptUrl.error = getString(R.string.user_scripts_url_invalid)
                return
            }
            lastImportUrl = address
            dialog.dismiss()
            runFileOperation(importingUrl = true) {
                importError(repository.importFromUrl(address), fromUrl = true)
                    ?: getString(R.string.user_scripts_imported, 1)
            }
        }

        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { submit() }
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
            submit()
            true
        }
    }

    private fun importError(result: ImportResult, fromUrl: Boolean = false): String? = when (result) {
        ImportResult.IMPORTED -> null
        ImportResult.INVALID_FILE -> getString(
            if (fromUrl) R.string.user_scripts_url_invalid_script else R.string.user_scripts_invalid_file
        )
        ImportResult.TOO_LARGE -> getString(R.string.user_scripts_too_large, UserScriptRepository.MAX_SCRIPT_MIB)
        ImportResult.IO_ERROR -> getString(R.string.user_scripts_io_error)
        ImportResult.INVALID_URL -> getString(R.string.user_scripts_url_invalid)
        ImportResult.DOWNLOAD_ERROR -> getString(R.string.user_scripts_url_download_failed)
    }

    private fun confirmDeletion(script: UserScript) {
        val dialog = MaterialAlertDialogBuilder(this)
            .setIcon(R.drawable.ic_delete)
            .setTitle(R.string.user_scripts_delete_title)
            .setMessage(getString(R.string.user_scripts_delete_message, script.name))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                runFileOperation {
                    if (repository.deleteScript(script.id)) null else getString(R.string.user_scripts_delete_failed)
                }
            }
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(
            MaterialColors.getColor(binding.root, R.attr.zcDanger)
        )
    }

    private fun runFileOperation(importingUrl: Boolean = false, operation: () -> String?) {
        if (busy) return
        busy = true
        if (importingUrl) binding.btnImportUrl.setText(R.string.user_scripts_url_downloading)
        render()
        worker.execute {
            val message = operation()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false
                if (importingUrl) binding.btnImportUrl.setText(R.string.user_scripts_import_url)
                render()
                if (message != null) ToastUtils.show(this, message)
            }
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, UserScriptSettingsActivity::class.java))
        }
    }
}
