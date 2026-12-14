package ai.zcode.remote.ui.remote.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserScriptPageTest {
    @Test
    fun onlyMatchesOfficialRemotePages() {
        listOf(
            "https://zcode.z.ai/remote",
            "https://zcode.z.ai/remote/",
            "https://zcode.z.ai:443/remote/v4/?mid=test",
        ).forEach { assertTrue(it, UserScriptPage.matches(it)) }

        listOf(
            "https://zcode.z.ai/",
            "https://zcode.z.ai/remote-settings",
            "https://zcode.z.ai/remote/../settings",
            "https://zcode.z.ai.evil.test/remote/",
            "https://zcode.z.ai@evil.test/remote/",
            "https://zcode.z.ai:8443/remote/",
            "http://zcode.z.ai/remote/",
            "file:///remote/",
            "not a url",
        ).forEach { assertFalse(it, UserScriptPage.matches(it)) }
    }
}
