package com.webguard.parental.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import com.webguard.parental.WebGuardApp
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class ReleaseInfo(
    val tagName: String,
    val displayVersion: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo, val currentVersion: String) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String, val latestRelease: ReleaseInfo?) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object GitHubUpdater {

    const val REPO_OWNER = "XAppDevX"
    const val REPO_NAME = "WebGuard"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

    private val executor by lazy { Executors.newSingleThreadExecutor() }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    fun getInstalledVersionName(context: Context): String {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pInfo.versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    /**
     * Compares semantic versions like "1.7.0" vs "v1.8.0".
     * Returns true strictly when remoteTag is newer than currentVersion.
     */
    fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
        val cur = parseVersionParts(currentVersion)
        val rem = parseVersionParts(remoteTag)
        val maxLen = maxOf(cur.size, rem.size)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val r = rem.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split('.').map { it.toIntOrNull() ?: 0 }
    }

    fun checkForUpdate(context: Context, callback: (UpdateCheckResult) -> Unit) {
        val currentVersion = getInstalledVersionName(context)
        executor.execute {
            val result = checkForUpdateBlocking(currentVersion)
            mainHandler.post { callback(result) }
        }
    }

    private fun checkForUpdateBlocking(currentVersion: String): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "WebGuard-Android/$currentVersion")
            }

            val code = conn.responseCode
            if (code == 404) {
                return UpdateCheckResult.UpToDate(currentVersion, latestRelease = null)
            }
            if (code !in 200..299) {
                return UpdateCheckResult.Error("GitHub returned HTTP $code while checking for updates.")
            }

            val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(bodyText)
            val tagName = json.optString("tag_name", "").trim()
            val notes = json.optString("body", "").trim()
            val assets = json.optJSONArray("assets")

            var bestUrl: String? = null
            var bestName: String? = null
            var bestSize = 0L

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                        bestUrl = url
                        bestName = name
                        bestSize = asset.optLong("size", 0L)
                        if (name.contains("WebGuard", ignoreCase = true)) break
                    }
                }
            }

            if (tagName.isEmpty() || bestUrl == null || bestName == null) {
                return UpdateCheckResult.UpToDate(currentVersion, latestRelease = null)
            }

            val displayVer = if (tagName.startsWith("v", ignoreCase = true)) tagName else "v$tagName"
            val info = ReleaseInfo(
                tagName = tagName,
                displayVersion = displayVer,
                releaseNotes = notes,
                apkDownloadUrl = bestUrl,
                apkFileName = bestName,
                apkSizeBytes = bestSize
            )

            if (isRemoteNewer(currentVersion, tagName)) {
                UpdateCheckResult.UpdateAvailable(info, currentVersion)
            } else {
                UpdateCheckResult.UpToDate(currentVersion, info)
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error("Could not reach GitHub: ${t.message ?: "check internet connection"}")
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (percent: Int) -> Unit,
        onComplete: (apkFile: File?, error: String?) -> Unit
    ) {
        executor.execute {
            var conn: HttpURLConnection? = null
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val targetFile = File(updatesDir, "WebGuard-update.apk")
                if (targetFile.exists()) targetFile.delete()

                // Follow HTTPS redirects manually as well in case GitHub redirects across hosts
                var currentUrl = release.apkDownloadUrl
                var redirects = 0
                while (redirects < 6) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "WebGuard-Android")
                    }
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")
                        conn.disconnect()
                        if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                        currentUrl = loc
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $code)")
                    }
                    break
                }

                val activeConn = conn ?: throw IllegalStateException("No connection")
                val totalBytes = activeConn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes

                activeConn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    mainHandler.post { onProgress(pct) }
                                }
                            }
                        }
                        output.flush()
                    }
                }

                mainHandler.post { onComplete(targetFile, null) }
            } catch (t: Throwable) {
                mainHandler.post { onComplete(null, "Download failed: ${t.message}") }
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings(context: Context) {
        WebGuardApp.instance.prefs.setAdminPauseMinutes(5)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        // Pause Tamper Protection briefly so Package Installer isn't intercepted during update
        WebGuardApp.instance.prefs.setAdminPauseMinutes(5)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        context.startActivity(intent)
    }
}
