package com.saba.portal.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.saba.portal.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object GitHubUpdateManager {

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/Hussamobeed/Heranportal/releases"
    private const val RELEASES_HTML_URL =
        "https://github.com/Hussamobeed/Heranportal/releases"
    private const val RELEASES_LATEST_URL =
        "https://github.com/Hussamobeed/Heranportal/releases/latest"
    private const val GITHUB_ORIGIN = "https://github.com"
    private const val PREFS_NAME = "heranportal_update_prefs"
    private const val KEY_LAST_AUTO_CHECK = "last_auto_check_ms"
    private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L

    fun shouldRunAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK, 0L)
        return nowMs - last >= AUTO_CHECK_INTERVAL_MS
    }

    fun markAutoCheckDone(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_AUTO_CHECK, nowMs)
            .apply()
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = normalizeVersion(BuildConfig.VERSION_NAME)
        val webAttempt = runCatching { checkForUpdateViaWeb(currentVersion) }
        if (webAttempt.isSuccess) {
            return@withContext webAttempt.getOrThrow()
        }
        checkForUpdateViaApi(currentVersion)
    }

    private fun checkForUpdateViaWeb(currentVersion: String): UpdateCheckResult {
        val conn = (URL(RELEASES_LATEST_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "Heranportal-Android")
        }
        val tagName = try {
            val code = conn.responseCode
            when {
                code in listOf(301, 302, 303, 307, 308) ->
                    extractTagFromLocation(conn.getHeaderField("Location"))
                code == 404 || code == 200 -> null
                else -> throw IllegalStateException("خطأ من GitHub ($code)")
            }
        } finally {
            conn.disconnect()
        }

        if (tagName.isNullOrBlank()) {
            return UpdateCheckResult.UpToDate(currentVersion)
        }
        val remoteVersion = normalizeVersion(tagName)
        if (!isNewerVersion(remoteVersion, currentVersion)) {
            return UpdateCheckResult.UpToDate(currentVersion)
        }

        val apkUrl = runCatching {
            val assetsHtml = fetchText("$RELEASES_HTML_URL/expanded_assets/$tagName")
            extractApkDownloadUrlFromHtml(assetsHtml)
        }.getOrNull() ?: "$RELEASES_HTML_URL/download/$tagName/app-release.apk"

        return UpdateCheckResult.UpdateAvailable(
            GitHubReleaseInfo(
                tagName = tagName,
                versionName = remoteVersion,
                releaseName = tagName,
                releaseNotes = "",
                htmlUrl = "$RELEASES_HTML_URL/tag/$tagName",
                apkDownloadUrl = apkUrl,
                apkSizeBytes = 0L
            )
        )
    }

    private fun checkForUpdateViaApi(currentVersion: String): UpdateCheckResult {
        return try {
            val jsonText = fetchJson(RELEASES_API_URL)
            val releases = JSONArray(jsonText)
            var bestRelease: GitHubReleaseInfo? = null

            for (i in 0 until releases.length()) {
                val json = releases.optJSONObject(i) ?: continue
                if (json.optBoolean("draft") || json.optBoolean("prerelease")) continue

                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isEmpty()) continue

                val assets = json.optJSONArray("assets") ?: continue
                var apkUrl: String? = null
                var apkSize = 0L
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
                if (apkUrl == null) continue

                val candidate = GitHubReleaseInfo(
                    tagName = tagName,
                    versionName = normalizeVersion(tagName),
                    releaseName = json.optString("name", tagName).ifBlank { tagName },
                    releaseNotes = json.optString("body", "").trim(),
                    htmlUrl = json.optString("html_url", RELEASES_HTML_URL),
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize
                )
                if (bestRelease == null || isNewerVersion(candidate.versionName, bestRelease.versionName)) {
                    bestRelease = candidate
                }
            }

            if (bestRelease != null && isNewerVersion(bestRelease.versionName, currentVersion)) {
                UpdateCheckResult.UpdateAvailable(bestRelease)
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "تعذر التحقق من التحديثات")
        }
    }

    internal fun extractTagFromLocation(location: String?): String? {
        if (location.isNullOrBlank()) return null
        val marker = "/releases/tag/"
        val idx = location.indexOf(marker)
        if (idx < 0) return null
        return location.substring(idx + marker.length)
            .substringBefore("?")
            .substringBefore("#")
            .trimEnd('/')
            .takeIf { it.isNotBlank() }
    }

    internal fun extractApkDownloadUrlFromHtml(html: String): String? {
        val regex = Regex("""href="([^"]+/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
        val raw = regex.find(html)?.groupValues?.getOrNull(1) ?: return null
        return if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            raw
        } else {
            "$GITHUB_ORIGIN${if (raw.startsWith("/")) raw else "/$raw"}"
        }
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        expectedSize: Long,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "heranportal-update.apk")
        if (targetFile.exists()) targetFile.delete()

        val connection = openFollowingRedirects(downloadUrl)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("فشل تحميل التحديث ($code)")
            }
            val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: expectedSize
            connection.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastReported = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReported) {
                                lastReported = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            connection.disconnect()
        }

        targetFile
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val remoteParts = parseVersionParts(remote)
        val localParts = parseVersionParts(local)
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    private fun parseVersionParts(version: String): List<Int> {
        val clean = normalizeVersion(version).substringBefore("-")
        return clean.split(".")
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    private fun fetchText(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "Heranportal-Android")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("خطأ من GitHub ($code)")
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchJson(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Heranportal-Android")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.also { body ->
                if (code == 403 || code == 429) {
                    throw IllegalStateException("تم تجاوز حد طلبات GitHub مؤقتاً، حاول بعد قليل")
                }
                if (code !in 200..299) {
                    throw IllegalStateException("خطأ من GitHub ($code)")
                }
                return body ?: ""
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun openFollowingRedirects(urlString: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = urlString
        repeat(maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 60000
                setRequestProperty("User-Agent", "Heranportal-Android")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("رابط التحميل غير مكتمل")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("تجاوزت إعادة التوجيه الحد المسموح")
    }
}
