package com.example

import android.content.pm.PackageInstaller
import com.example.updater.ApkCompatibilityResult
import com.example.updater.InAppApkUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InAppApkUpdaterRobolectricTest {

    @Test
    fun `isAllowedDownloadUrl accepts only HTTPS GitHub release hosts`() {
        assertTrue(InAppApkUpdater.isAllowedDownloadUrl("https://github.com/user/finnace/releases/download/v1.1.5/finnace-v1.1.5.apk"))
        assertTrue(InAppApkUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset-2e65be/abc"))
        assertTrue(InAppApkUpdater.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/asset/123"))
        assertTrue(InAppApkUpdater.isAllowedDownloadUrl("https://api.github.com/repos/user/finnace/releases/latest"))

        assertFalse(InAppApkUpdater.isAllowedDownloadUrl("http://github.com/user/finnace/releases/download/v1.1.5/finnace.apk"))
        assertFalse(InAppApkUpdater.isAllowedDownloadUrl("https://evil-github.com/finnace.apk"))
        assertFalse(InAppApkUpdater.isAllowedDownloadUrl("https://127.0.0.1/finnace.apk"))
        assertFalse(InAppApkUpdater.isAllowedDownloadUrl("file:///sdcard/finnace.apk"))
        assertFalse(InAppApkUpdater.isAllowedDownloadUrl("javascript:alert(1)"))
    }

    @Test
    fun `evaluateCompatibility detects compatible upgrade, signature mismatch, downgrade, and wrong package`() {
        val certA = "37:52:47:CD:4E:F9:9A:B3:9C:98:70:0A"
        val certB = "AA:BB:CC:DD:11:22:33:44:55:66:77:88"

        val ok = InAppApkUpdater.evaluateCompatibility(
            expectedPackage = "com.aistudio.balance.krmxvp",
            archivePackage = "com.aistudio.balance.krmxvp",
            installedVersionCode = 2L,
            archiveVersionCode = 10105L,
            installedCertDigests = setOf(certA),
            archiveCertDigests = setOf(certA)
        )
        assertTrue(ok is ApkCompatibilityResult.Compatible)
        assertEquals("37:52:47:CD…", (ok as ApkCompatibilityResult.Compatible).signingFingerprintShort)

        val mismatch = InAppApkUpdater.evaluateCompatibility(
            expectedPackage = "com.aistudio.balance.krmxvp",
            archivePackage = "com.aistudio.balance.krmxvp",
            installedVersionCode = 2L,
            archiveVersionCode = 10105L,
            installedCertDigests = setOf(certA),
            archiveCertDigests = setOf(certB)
        )
        assertTrue(mismatch is ApkCompatibilityResult.SignatureMismatch)
        mismatch as ApkCompatibilityResult.SignatureMismatch
        assertEquals("37:52:47:CD…", mismatch.installedFingerprintShort)
        assertEquals("AA:BB:CC:DD…", mismatch.apkFingerprintShort)

        val downgrade = InAppApkUpdater.evaluateCompatibility(
            expectedPackage = "com.aistudio.balance.krmxvp",
            archivePackage = "com.aistudio.balance.krmxvp",
            installedVersionCode = 10105L,
            archiveVersionCode = 2L,
            installedCertDigests = setOf(certA),
            archiveCertDigests = setOf(certA)
        )
        assertTrue(downgrade is ApkCompatibilityResult.VersionDowngrade)

        val wrongPkg = InAppApkUpdater.evaluateCompatibility(
            expectedPackage = "com.aistudio.balance.krmxvp",
            archivePackage = "com.other.app",
            installedVersionCode = 2L,
            archiveVersionCode = 10105L,
            installedCertDigests = setOf(certA),
            archiveCertDigests = setOf(certA)
        )
        assertTrue(wrongPkg is ApkCompatibilityResult.WrongPackage)
    }

    @Test
    fun `mapInstallerStatusToRussian produces actionable explanations`() {
        val conflict = InAppApkUpdater.mapInstallerStatusToRussian(
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match"
        )
        assertTrue(conflict.contains("Конфликт подписи"))
        assertTrue(conflict.contains("JSON"))

        val storage = InAppApkUpdater.mapInstallerStatusToRussian(
            PackageInstaller.STATUS_FAILURE_STORAGE,
            null
        )
        assertTrue(storage.contains("памяти"))

        val aborted = InAppApkUpdater.mapInstallerStatusToRussian(
            PackageInstaller.STATUS_FAILURE_ABORTED,
            null
        )
        assertTrue(aborted.contains("отменена"))
    }
}
