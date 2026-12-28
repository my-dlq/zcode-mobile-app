package ai.zcode.remote.ui.main

import ai.zcode.remote.data.model.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateInstallTest {
    @get:Rule val folder = TemporaryFolder()
    private val info = UpdateInfo("v0.3.8", "0.3.8", "https://example.invalid/r.apk", 3, "")
    private val installed = ApkIdentity(ApkIdentity.RELEASE_PACKAGE, "0.3.7", 15, setOf("release"))
    private val update = installed.copy(versionName = info.versionName, versionCode = 16)

    @Test fun grantAfterProcessRecreationOnlyRechecksLocalApk() {
        val waiting = UpdateInstallState.WAITING_FOR_SETTINGS
        val restored = UpdateInstallState.restore(waiting.resumeAfterRecreation, hasSavedApk = false)
        val step = restored.settingsReturned(true)
        assertEquals(UpdateInstallState.RECHECKING, step)
        assertTrue(step.localOnly)
        assertTrue(step.resumeAfterRecreation)
    }

    @Test fun denialAndOrdinaryResumesNeverTriggerAnotherSettingsRequest() {
        val declined = UpdateInstallState.WAITING_FOR_SETTINGS.settingsReturned(false)
        assertEquals(UpdateInstallState.SAVED, declined)
        assertEquals(declined, declined.settingsReturned(true))
        assertFalse(declined.resumeAfterRecreation)
        assertTrue(declined.localOnly)
    }

    @Test fun savedApkNeedsExplicitActionWithoutAnOutstandingRequest() {
        val saved = UpdateInstallState.restore(waiting = false, hasSavedApk = true)
        assertTrue(saved.localOnly)
        assertEquals(UpdateInstallState.SAVED, saved.settingsReturned(true))
        assertFalse(UpdateInstallState.restore(false, false).localOnly)
    }

    @Test fun deletedTruncatedAndSameSizeCorruptFilesAreRejected() {
        val file = UpdateDownloader.apkFile(folder.root, info)
        assertEquals(ApkProblem.MISSING, UpdateApkValidator.checkFile(file, info))
        file.writeText("ab")
        assertEquals(ApkProblem.DAMAGED, UpdateApkValidator.checkFile(file, info))
        file.writeText("abc")
        val expected = info.copy(sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        assertNull(UpdateApkValidator.checkFile(file, expected))
        file.writeText("xyz")
        assertEquals(ApkProblem.DAMAGED, UpdateApkValidator.checkFile(file, expected))
    }

    @Test fun correctReleaseAndIndependentDebugInstallationAreSupported() {
        assertNull(update.check(info.versionName, installed))
        assertNull(update.check(info.versionName, null))
        assertNull(update.check(info.versionName, installed.copy(packageName = "ai.zcode.remote.debug")))
        assertEquals(ApkProblem.WRONG_PACKAGE, update.copy(packageName = "other").check(info.versionName, installed))
    }

    @Test fun incompatibleOrUnavailableSignaturesHaveDifferentMessages() {
        val other = update.copy(signers = setOf("other"))
        assertEquals(ApkProblem.SIGNATURE, other.check(info.versionName, installed))
        assertEquals(ApkProblem.UNVERIFIED, update.copy(signers = emptySet()).check(info.versionName, installed))
        assertNull(other.copy(history = setOf("release", "other")).check(info.versionName, installed))
        assertEquals(ApkProblem.SIGNATURE, other.check(info.versionName, installed.copy(history = setOf("other", "release"))))
    }

    @Test fun multipleSignersMustMatchAsASet() {
        val apk = update.copy(signers = setOf("release", "second"), history = setOf("release"))
        assertEquals(ApkProblem.SIGNATURE, apk.check(info.versionName, installed))
        assertNull(apk.check(info.versionName, installed.copy(signers = setOf("second", "release"))))
    }

    @Test fun lowerBuildAndDifferentReleaseAreDistinguished() {
        assertEquals(ApkProblem.DOWNGRADE, update.copy(versionCode = 14).check(info.versionName, installed))
        assertEquals(ApkProblem.WRONG_VERSION, update.copy(versionName = "0.3.9").check(info.versionName, installed))
        assertNull(update.copy(versionCode = 15).check(info.versionName, installed))
    }
}
