
package ai.zcode.remote.ui.about

import ai.zcode.remote.ui.BaseActivity

import ai.zcode.remote.BuildConfig
import ai.zcode.remote.R
import ai.zcode.remote.databinding.ActivityAboutBinding
import ai.zcode.remote.ui.main.UpdateCheckFlow
import ai.zcode.remote.utils.GitHubProject
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * 关于页：应用信息、版本号、检查更新入口、GitHub 项目主页跳转。
 * 检查更新逻辑复用 UpdateCheckFlow（与 MainActivity 启动静默检查同一条链路）。
 */
class AboutActivity : BaseActivity() {

    private lateinit var binding: ActivityAboutBinding
    private lateinit var updateFlow: UpdateCheckFlow

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateFlow = UpdateCheckFlow(this)

        binding.tvAboutVersion.text = getString(
            R.string.about_version_format,
            BuildConfig.VERSION_NAME
        )

        binding.btnBack.setOnClickListener { finish() }

        binding.rowCheckUpdate.setOnClickListener {
            updateFlow.check(manual = true)
        }

        binding.rowGithub.setOnClickListener { GitHubProject.open(this) }
    }

    override fun onDestroy() {
        super.onDestroy()
        updateFlow.shutdown()
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, AboutActivity::class.java))
        }
    }
}
