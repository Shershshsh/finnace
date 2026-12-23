package com.example.updater

import com.example.data.local.PreferencesStore
import com.example.telemetry.AppTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val releasePageUrl: String,
    val publishedAt: String,
    val releaseCertSha256: String? = null,
    val signingVariant: String? = null
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data object NotConfigured : AppUpdateState
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String
    ) : AppUpdateState

    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val downloadUrl: String,
        val apkFileName: String? = null,
        val isDirectApk: Boolean,
        val apkSizeBytes: Long,
        val releasePageUrl: String,
        val publishedAt: String,
        val releaseCertSha256: String? = null,
        val signingVariant: String? = null
    ) : AppUpdateState

    data class Downloading(
        val update: UpdateAvailable,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class Verifying(
        val update: UpdateAvailable
    ) : AppUpdateState

    data class PermissionRequired(
        val update: UpdateAvailable,
        val apkFilePath: String?
    ) : AppUpdateState

    data class Installing(
        val update: UpdateAvailable,
        val apkFilePath: String
    ) : AppUpdateState

    data class SignatureMismatch(
        val update: UpdateAvailable,
        val installedFingerprintShort: String,
        val apkFingerprintShort: String,
        val apkFilePath: String? = null,
        val releaseSigningVariant: String? = update.signingVariant,
        val isPreDownloadCheck: Boolean = false
    ) : AppUpdateState

    data class VersionDowngrade(
        val update: UpdateAvailable,
        val installedVersionCode: Long,
        val apkVersionCode: Long
    ) : AppUpdateState

    data class Error(
        val message: String,
        val retryUpdate: UpdateAvailable? = null
    ) : AppUpdateState
}

/**
 * Checks GitHub Releases API for newer finnace APKs for the built-in self-updater.
 */
object GitHubReleaseChecker {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    suspend fun checkLatestRelease(
        rawRepoSlug: String,
        currentVersionName: String,
        trigger: String
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val repoSlug = PreferencesStore.normalizeGithubRepoSlug(rawRepoSlug)
        if (repoSlug.isEmpty()) {
            return@withContext AppUpdateState.NotConfigured
        }

        AppTelemetry.logEvent(
            name = "update_check_started",
            params = mapOf(
                "repo" to repoSlug,
                "current_version" to currentVersionName,
                "trigger" to trigger
            )
        )

        val apiUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "finnace-android/$currentVersionName")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                val msg = "Релизы в репозитории $repoSlug ещё не опубликованы"
                AppTelemetry.logEvent(
                    name = "update_check_result",
                    params = mapOf("status" to "no_releases", "repo" to repoSlug, "http_code" to code)
                )
                return@withContext AppUpdateState.Error(msg)
            }
            if (code == HttpURLConnection.HTTP_FORBIDDEN) {
                val msg = "Превышен лимит запросов GitHub API. Попробуйте позже"
                AppTelemetry.logEvent(
                    name = "update_check_result",
                    params = mapOf("status" to "rate_limited", "repo" to repoSlug, "http_code" to code)
                )
                return@withContext AppUpdateState.Error(msg)
            }
            if (code !in 200..299) {
                val msg = "Не удалось проверить обновления (HTTP $code)"
                AppTelemetry.logEvent(
                    name = "update_check_result",
                    params = mapOf("status" to "http_error", "repo" to repoSlug, "http_code" to code)
                )
                return@withContext AppUpdateState.Error(msg)
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val release = parseReleaseJson(body)
                ?: return@withContext AppUpdateState.Error("Некорректный ответ GitHub Releases")

            val latestClean = normalizeVersionString(release.tagName)
            val currentClean = normalizeVersionString(currentVersionName)
            val hasUpdate = isNewerVersion(release.tagName, currentVersionName)

            if (hasUpdate) {
                val downloadUrl = release.apkDownloadUrl ?: release.releasePageUrl
                AppTelemetry.logEvent(
                    name = "update_check_result",
                    params = mapOf(
                        "status" to "update_available",
                        "repo" to repoSlug,
                        "current_version" to currentClean,
                        "latest_version" to latestClean,
                        "has_direct_apk" to (release.apkDownloadUrl != null),
                        "apk_size_bytes" to release.apkSizeBytes
                    ),
                    flushImmediately = true
                )
                AppUpdateState.UpdateAvailable(
                    currentVersion = currentClean,
                    latestVersion = latestClean,
                    releaseName = release.releaseName.ifBlank { "finnace v$latestClean" },
                    releaseNotes = release.releaseNotes.trim(),
                    downloadUrl = downloadUrl,
                    apkFileName = release.apkFileName,
                    isDirectApk = release.apkDownloadUrl != null,
                    apkSizeBytes = release.apkSizeBytes,
                    releasePageUrl = release.releasePageUrl,
                    publishedAt = release.publishedAt,
                    releaseCertSha256 = release.releaseCertSha256,
                    signingVariant = release.signingVariant
                )
            } else {
                AppTelemetry.logEvent(
                    name = "update_check_result",
                    params = mapOf(
                        "status" to "up_to_date",
                        "repo" to repoSlug,
                        "current_version" to currentClean,
                        "latest_version" to latestClean
                    )
                )
                AppUpdateState.UpToDate(
                    currentVersion = currentClean,
                    latestVersion = latestClean
                )
            }
        } catch (err: Exception) {
            AppTelemetry.logError(
                groupId = "github_update_check",
                message = "Update check failed for $repoSlug",
                throwable = err
            )
            AppUpdateState.Error("Нет связи с GitHub. Проверьте интернет и адрес репозитория")
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseReleaseJson(rawJson: String): GitHubReleaseInfo? = runCatching {
        val obj = JSONObject(rawJson)
        val tag = obj.optString("tag_name", "").trim()
        if (tag.isEmpty()) return null

        val name = obj.optString("name", tag).trim()
        val body = obj.optString("body", "")
        val htmlUrl = obj.optString("html_url", "").trim()
        val publishedAt = obj.optString("published_at", "").take(10)

        var bestApkUrl: String? = null
        var bestApkName: String? = null
        var bestApkSize = 0L

        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "")
                if (assetName.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    // Prefer release APK if multiple APKs are attached
                    val isBetter = bestApkUrl == null ||
                        (assetName.contains("release", ignoreCase = true) &&
                            bestApkName?.contains("release", ignoreCase = true) != true)
                    if (isBetter) {
                        bestApkUrl = downloadUrl
                        bestApkName = assetName
                        bestApkSize = asset.optLong("size", 0L)
                    }
                }
            }
        }

        val releaseCertSha256 = extractReleaseSha256(body)
        val signingVariant = extractSigningVariant(body, bestApkName)

        GitHubReleaseInfo(
            tagName = tag,
            releaseName = name,
            releaseNotes = body,
            apkDownloadUrl = bestApkUrl,
            apkFileName = bestApkName,
            apkSizeBytes = bestApkSize,
            releasePageUrl = htmlUrl,
            publishedAt = publishedAt,
            releaseCertSha256 = releaseCertSha256,
            signingVariant = signingVariant
        )
    }.getOrNull()

    private val COLON_SHA256_REGEX = Regex("""([0-9A-Fa-f]{2}:){31}[0-9A-Fa-f]{2}""")
    private val HEX_SHA256_NEAR_LABEL_REGEX = Regex("""(?iu)sha-?256[^0-9A-Fa-f]{0,20}([0-9A-Fa-f]{64})""")
    private val SIGNING_VARIANT_REGEX = Regex("""(?iu)(?:тип подписи|подпись)[^`\n]{0,30}`(release|debug)`""")

    internal fun extractReleaseSha256(releaseNotes: String): String? {
        if (releaseNotes.isBlank()) return null
        val colonMatch = COLON_SHA256_REGEX.find(releaseNotes)?.value
        if (colonMatch != null) {
            return InAppApkUpdater.normalizeSha256(colonMatch)
        }
        val hexMatch = HEX_SHA256_NEAR_LABEL_REGEX.find(releaseNotes)?.groupValues?.getOrNull(1)
        return InAppApkUpdater.normalizeSha256(hexMatch)
    }

    internal fun extractSigningVariant(releaseNotes: String, apkFileName: String? = null): String? {
        val fromNotes = SIGNING_VARIANT_REGEX.find(releaseNotes)?.groupValues?.getOrNull(1)?.lowercase()
        if (fromNotes == "release" || fromNotes == "debug") return fromNotes
        if (apkFileName != null && apkFileName.contains("release", ignoreCase = true)) {
            return "release"
        }
        return null
    }

    fun normalizeVersionString(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").substringBefore("+")
    }

    fun isNewerVersion(latestTag: String, currentVersionName: String): Boolean {
        val latestParts = parseVersionParts(latestTag)
        val currentParts = parseVersionParts(currentVersionName)
        if (latestParts.isEmpty() || currentParts.isEmpty()) return false
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val clean = normalizeVersionString(raw)
        if (clean.isEmpty()) return emptyList()
        return clean.split('.').mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }
}
