package com.example.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.telemetry.AppTelemetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed interface ApkCompatibilityResult {
    data class Compatible(
        val installedVersionCode: Long,
        val apkVersionCode: Long,
        val signingFingerprintShort: String
    ) : ApkCompatibilityResult

    data class SignatureMismatch(
        val installedFingerprintShort: String,
        val apkFingerprintShort: String
    ) : ApkCompatibilityResult

    data class VersionDowngrade(
        val installedVersionCode: Long,
        val apkVersionCode: Long
    ) : ApkCompatibilityResult

    data class WrongPackage(
        val expectedPackage: String,
        val actualPackage: String
    ) : ApkCompatibilityResult

    data class InvalidApk(val reason: String) : ApkCompatibilityResult
}

sealed interface InstallStatusEvent {
    data class PendingUserAction(val confirmIntent: Intent) : InstallStatusEvent
    data object Succeeded : InstallStatusEvent
    data class Failed(
        val statusCode: Int,
        val userMessage: String,
        val rawMessage: String?
    ) : InstallStatusEvent
}

/**
 * Receives asynchronous PackageInstaller session commit callbacks and forwards them
 * to [InAppApkUpdater.installEvents] so the active Activity can show the native system
 * update sheet or display an exact Russian error message.
 */
class UpdateInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                if (confirmIntent != null) {
                    AppTelemetry.logEvent("inapp_update_confirm_prompt", flushImmediately = true)
                    InAppApkUpdater.emitInstallEvent(InstallStatusEvent.PendingUserAction(confirmIntent))
                } else {
                    InAppApkUpdater.emitInstallEvent(
                        InstallStatusEvent.Failed(
                            statusCode = status,
                            userMessage = "Система не смогла открыть окно подтверждения установки.",
                            rawMessage = rawMessage
                        )
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                AppTelemetry.logEvent("inapp_update_install_success", flushImmediately = true)
                InAppApkUpdater.emitInstallEvent(InstallStatusEvent.Succeeded)
            }
            else -> {
                val userMsg = InAppApkUpdater.mapInstallerStatusToRussian(status, rawMessage)
                AppTelemetry.logEvent(
                    name = "inapp_update_install_failed",
                    params = mapOf(
                        "status" to status,
                        "raw_message" to (rawMessage ?: "")
                    ),
                    flushImmediately = true
                )
                InAppApkUpdater.emitInstallEvent(
                    InstallStatusEvent.Failed(
                        statusCode = status,
                        userMessage = userMsg,
                        rawMessage = rawMessage
                    )
                )
            }
        }
    }
}

/**
 * Handles secure in-app APK downloading from GitHub Releases, pre-install package/version/signature
 * compatibility checks, and native PackageInstaller.Session updates right inside finnace.
 */
object InAppApkUpdater {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_REDIRECTS = 6
    private const val MAX_APK_SIZE_BYTES = 200L * 1024L * 1024L
    private const val UPDATES_SUBDIR = "updates"
    private const val UPDATE_APK_FILENAME = "finnace-update.apk"
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // "PK\x03\x04"

    private val _installEvents = MutableSharedFlow<InstallStatusEvent>(extraBufferCapacity = 8)
    val installEvents: SharedFlow<InstallStatusEvent> = _installEvents.asSharedFlow()

    internal fun emitInstallEvent(event: InstallStatusEvent) {
        _installEvents.tryEmit(event)
    }

    /**
     * Validates that a download/redirect URL uses HTTPS and points strictly to GitHub Releases
     * or GitHub's official asset CDN hosts.
     */
    fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false
        return host == "github.com" ||
            host == "api.github.com" ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun getUpdateApkFile(context: Context): File {
        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        return File(updatesDir, UPDATE_APK_FILENAME)
    }

    fun cleanupCachedUpdates(context: Context) {
        runCatching {
            val updatesDir = File(context.cacheDir, UPDATES_SUBDIR)
            if (updatesDir.exists()) {
                updatesDir.listFiles()?.forEach { file ->
                    if (file.isFile) file.delete()
                }
            }
        }
    }

    /**
     * Streams the APK directly into app-private `cacheDir/updates/finnace-update.apk` with live
     * progress callbacks and strict HTTPS + GitHub host checks on every redirect hop.
     */
    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        expectedSizeBytes: Long,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (!isAllowedDownloadUrl(downloadUrl)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Недопустимый адрес загрузки APK (разрешён только HTTPS GitHub Releases)")
                )
            }

            val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
            val canonicalDir = updatesDir.canonicalFile
            val tmpFile = File(canonicalDir, "$UPDATE_APK_FILENAME.tmp")
            val finalFile = File(canonicalDir, UPDATE_APK_FILENAME)
            if (!tmpFile.canonicalPath.startsWith(canonicalDir.path + File.separator) ||
                !finalFile.canonicalPath.startsWith(canonicalDir.path + File.separator)
            ) {
                return@withContext Result.failure(SecurityException("Некорректный путь кэша обновлений"))
            }

            tmpFile.delete()

            val connection = openValidatedConnection(downloadUrl)
            try {
                val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: expectedSizeBytes
                if (contentLength > MAX_APK_SIZE_BYTES) {
                    return@withContext Result.failure(
                        IllegalStateException("Размер файла обновления превышает допустимый лимит")
                    )
                }

                var downloaded = 0L
                var lastReportTime = 0L
                val buffer = ByteArray(16 * 1024)

                connection.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            downloaded += read
                            if (downloaded > MAX_APK_SIZE_BYTES) {
                                error("Превышен максимальный размер APK")
                            }
                            output.write(buffer, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 120L || downloaded == contentLength) {
                                lastReportTime = now
                                onProgress(downloaded, maxOf(contentLength, downloaded))
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded < 4L || !hasZipMagicHeader(tmpFile)) {
                    tmpFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Скачанный файл повреждён или не является APK")
                    )
                }

                onProgress(downloaded, maxOf(contentLength, downloaded))
                if (finalFile.exists()) finalFile.delete()
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }

                AppTelemetry.logEvent(
                    name = "inapp_update_downloaded",
                    params = mapOf("bytes" to downloaded)
                )
                Result.success(finalFile)
            } finally {
                connection.disconnect()
            }
        } catch (ce: CancellationException) {
            runCatching { File(File(context.cacheDir, UPDATES_SUBDIR), "$UPDATE_APK_FILENAME.tmp").delete() }
            throw ce
        } catch (err: Exception) {
            runCatching { File(File(context.cacheDir, UPDATES_SUBDIR), "$UPDATE_APK_FILENAME.tmp").delete() }
            AppTelemetry.logError("inapp_update_download", "Failed to download APK", err)
            Result.failure(err)
        }
    }

    private fun openValidatedConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            if (!isAllowedDownloadUrl(currentUrl)) {
                throw SecurityException("Перенаправление на неразрешённый домен заблокировано")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/octet-stream, application/vnd.android.package-archive")
                setRequestProperty("User-Agent", "finnace-android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Пустой адрес перенаправления при загрузке APK")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IllegalStateException("Ошибка загрузки APK с GitHub (HTTP $code)")
            }
        }
        throw IllegalStateException("Слишком много перенаправлений при загрузке APK")
    }

    internal fun hasZipMagicHeader(file: File): Boolean {
        if (!file.isFile || file.length() < ZIP_MAGIC.size) return false
        val buf = ByteArray(ZIP_MAGIC.size)
        val read = runCatching { FileInputStream(file).use { it.read(buf) } }.getOrDefault(-1)
        return read == ZIP_MAGIC.size && buf.contentEquals(ZIP_MAGIC)
    }

    /**
     * Inspects the downloaded APK before launching PackageInstaller to catch signature mismatches,
     * version downgrades, or package conflicts with an actionable Russian explanation.
     */
    suspend fun verifyDownloadedApk(
        context: Context,
        apkFile: File
    ): ApkCompatibilityResult = withContext(Dispatchers.IO) {
        if (!apkFile.isFile || !hasZipMagicHeader(apkFile)) {
            return@withContext ApkCompatibilityResult.InvalidApk("Файл обновления повреждён или отсутствует.")
        }

        val pm = context.packageManager
        val installedInfo = getInstalledPackageInfoWithSignatures(pm, context.packageName)
            ?: return@withContext ApkCompatibilityResult.InvalidApk("Не удалось прочитать данные установленного приложения.")
        val archiveInfo = getArchivePackageInfoWithSignatures(pm, apkFile.absolutePath)
            ?: return@withContext ApkCompatibilityResult.InvalidApk("Android не смог разобрать APK-файл обновления.")

        val installedPkg = installedInfo.packageName.ifBlank { context.packageName }
        val archivePkg = archiveInfo.packageName.orEmpty()
        val installedCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val archiveCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val installedDigests = extractSigningSha256Digests(installedInfo)
        val archiveDigests = extractSigningSha256Digests(archiveInfo)

        val result = evaluateCompatibility(
            expectedPackage = installedPkg,
            archivePackage = archivePkg,
            installedVersionCode = installedCode,
            archiveVersionCode = archiveCode,
            installedCertDigests = installedDigests,
            archiveCertDigests = archiveDigests
        )

        AppTelemetry.logEvent(
            name = "inapp_update_verified",
            params = mapOf(
                "result" to result::class.java.simpleName,
                "installed_code" to installedCode,
                "archive_code" to archiveCode,
                "installed_sig_count" to installedDigests.size,
                "archive_sig_count" to archiveDigests.size
            ),
            flushImmediately = true
        )

        result
    }

    internal fun evaluateCompatibility(
        expectedPackage: String,
        archivePackage: String,
        installedVersionCode: Long,
        archiveVersionCode: Long,
        installedCertDigests: Set<String>,
        archiveCertDigests: Set<String>
    ): ApkCompatibilityResult {
        if (archivePackage.isBlank() || archivePackage != expectedPackage) {
            return ApkCompatibilityResult.WrongPackage(
                expectedPackage = expectedPackage,
                actualPackage = archivePackage.ifBlank { "неизвестно" }
            )
        }
        if (archiveVersionCode < installedVersionCode) {
            return ApkCompatibilityResult.VersionDowngrade(
                installedVersionCode = installedVersionCode,
                apkVersionCode = archiveVersionCode
            )
        }
        if (installedCertDigests.isNotEmpty() && archiveCertDigests.isNotEmpty()) {
            val intersects = installedCertDigests.any { it in archiveCertDigests }
            if (!intersects) {
                return ApkCompatibilityResult.SignatureMismatch(
                    installedFingerprintShort = formatShortFingerprint(installedCertDigests.first()),
                    apkFingerprintShort = formatShortFingerprint(archiveCertDigests.first())
                )
            }
        }
        val fingerprint = installedCertDigests.firstOrNull()?.let(::formatShortFingerprint) ?: ""
        return ApkCompatibilityResult.Compatible(
            installedVersionCode = installedVersionCode,
            apkVersionCode = archiveVersionCode,
            signingFingerprintShort = fingerprint
        )
    }

    /**
     * Fast pre-download signature check against the SHA-256 certificate fingerprint published
     * in GitHub Release notes. Returns null if either side lacks digest metadata (in which case
     * the full post-download APK certificate check still acts as the authoritative gate).
     */
    internal fun evaluatePreDownloadSignature(
        installedCertDigests: Set<String>,
        releaseCertSha256: String?
    ): ApkCompatibilityResult? {
        val normalizedRelease = normalizeSha256(releaseCertSha256) ?: return null
        val normalizedInstalled = installedCertDigests.mapNotNull(::normalizeSha256).toSet()
        if (normalizedInstalled.isEmpty()) return null

        return if (normalizedRelease in normalizedInstalled) {
            ApkCompatibilityResult.Compatible(
                installedVersionCode = 0L,
                apkVersionCode = 0L,
                signingFingerprintShort = formatShortFingerprint(normalizedRelease)
            )
        } else {
            ApkCompatibilityResult.SignatureMismatch(
                installedFingerprintShort = formatShortFingerprint(normalizedInstalled.first()),
                apkFingerprintShort = formatShortFingerprint(normalizedRelease)
            )
        }
    }

    fun normalizeSha256(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val hexOnly = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        if (hexOnly.length != 64) return null
        return hexOnly.chunked(2).joinToString(":")
    }

    /**
     * Commits the verified APK into Android's native [PackageInstaller.Session].
     * System confirmation is delivered back through [UpdateInstallResultReceiver] -> [installEvents].
     */
    suspend fun startPackageInstallerSession(
        context: Context,
        apkFile: File
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = packageInstaller.createSession(params)
            var committed = false
            try {
                packageInstaller.openSession(sessionId).use { session ->
                    FileInputStream(apkFile).use { input ->
                        session.openWrite("base.apk", 0L, apkFile.length()).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                            session.fsync(output)
                        }
                    }

                    val callbackIntent = Intent(context, UpdateInstallResultReceiver::class.java)
                    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        callbackIntent,
                        flags
                    )

                    session.commit(pendingIntent.intentSender)
                    committed = true
                }
            } finally {
                if (!committed) {
                    runCatching { packageInstaller.abandonSession(sessionId) }
                }
            }
        }.onFailure { err ->
            AppTelemetry.logError("inapp_update_session", "PackageInstaller session failed", err)
        }
    }

    /**
     * Fallback / manual installer Intent using FileProvider (strictly confined to cacheDir/updates/).
     */
    fun createViewApkIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun getInstalledSigningSha256Digests(context: Context): Set<String> {
        val info = getInstalledPackageInfoWithSignatures(context.packageManager, context.packageName)
            ?: return emptySet()
        return extractSigningSha256Digests(info)
    }

    fun getInstalledSigningFingerprintShort(context: Context): String? {
        val digest = getInstalledSigningSha256Digests(context).firstOrNull() ?: return null
        return formatShortFingerprint(digest)
    }

    fun getInstalledVersionCode(context: Context): Long {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(info)
        }.getOrDefault(BuildConfig.VERSION_CODE.toLong())
    }

    fun formatBytesRu(bytes: Long): String {
        if (bytes <= 0L) return "0 КБ"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format("%.1f МБ", mb)
        } else {
            val kb = bytes.toDouble() / 1024.0
            String.format("%.0f КБ", kb)
        }
    }

    internal fun mapInstallerStatusToRussian(status: Int, rawMessage: String?): String {
        val rawLower = rawMessage?.lowercase().orEmpty()
        return when {
            status == PackageInstaller.STATUS_FAILURE_ABORTED ->
                "Установка обновления отменена пользователем."
            status == PackageInstaller.STATUS_FAILURE_STORAGE ->
                "Недостаточно свободной памяти на телефоне для установки обновления."
            status == PackageInstaller.STATUS_FAILURE_CONFLICT ||
                rawLower.contains("update_incompatible") ||
                rawLower.contains("signatures do not match") ->
                "Конфликт подписи: установленная версия подписана другим ключом. Сохраните JSON-копию, удалите старое приложение и установите обновление заново — дальше всё будет обновляться поверх."
            status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ||
                rawLower.contains("version_downgrade") ->
                "Установлена более новая или несовместимая сборка приложения."
            status == PackageInstaller.STATUS_FAILURE_BLOCKED ->
                "Установка заблокирована политикой безопасности устройства."
            status == PackageInstaller.STATUS_FAILURE_INVALID ->
                "APK-файл обновления повреждён. Попробуйте скачать ещё раз."
            else ->
                if (!rawMessage.isNullOrBlank()) {
                    "Не удалось установить обновление: $rawMessage"
                } else {
                    "Не удалось установить обновление (код $status)."
                }
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfoWithSignatures(pm: PackageManager, apkPath: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkPath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractSigningSha256Digests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> emptyArray()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners ?: emptyArray()
                else -> signingInfo.signingCertificateHistory ?: emptyArray()
            }
        } else {
            info.signatures ?: emptyArray()
        }

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.mapNotNull { sig ->
            runCatching {
                md.reset()
                md.digest(sig.toByteArray()).joinToString(":") { byte -> "%02X".format(byte) }
            }.getOrNull()
        }.toSet()
    }

    internal fun formatShortFingerprint(sha256ColonHex: String): String {
        val parts = sha256ColonHex.split(':').filter { it.isNotBlank() }
        return if (parts.size >= 4) {
            parts.take(4).joinToString(":") + "…"
        } else {
            sha256ColonHex
        }
    }
}
