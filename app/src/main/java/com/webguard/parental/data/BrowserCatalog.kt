package com.webguard.parental.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isBrowser: Boolean
)

object BrowserCatalog {

    // Known standalone browsers, alternative browsers, and Google Search app (which embeds its own browser)
    val KNOWN_BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.chromium.webview_shell",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "com.microsoft.emmx",
        "com.microsoft.emmx.beta",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.opera.touch",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.duckduckgo.mobile.android",
        "com.sec.android.app.sbrowser",
        "com.vivaldi.browser",
        "com.kiwibrowser.browser",
        "mark.via.gp",
        "com.UCMobile.intl",
        "com.yandex.browser",
        "org.torproject.torbrowser",
        "com.ecosia.android",
        "com.qwant.liberty",
        "com.alohamobile.browser",
        "com.cloudmosa.puffinFree",
        "com.mx.browser",
        "com.mi.globalbrowser",
        "com.android.browser",
        "com.google.android.googlequicksearchbox",
        "com.google.android.youtube",
        "com.twitter.android"
    )

    // System packages that must NEVER be blocked as browsers
    val NEVER_BLOCK_PACKAGES = setOf(
        "com.webguard.parental",
        "com.webguard.parental.debug",
        "com.android.systemui",
        "com.android.launcher3",
        "com.motorola.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.android.phone",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.android.emergency",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin"
    )

    fun getDetectedBrowserPackages(context: Context): Set<String> {
        val result = mutableSetOf<String>()
        result.addAll(KNOWN_BROWSER_PACKAGES)

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }

        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg !in NEVER_BLOCK_PACKAGES && pkg != context.packageName) {
                result.add(pkg)
            }
        }
        result.removeAll(NEVER_BLOCK_PACKAGES)
        result.remove(context.packageName)
        return result
    }

    fun getInstalledBrowsers(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val browserPkgs = getDetectedBrowserPackages(context)
        val installed = mutableListOf<InstalledAppInfo>()
        for (pkg in browserPkgs) {
            try {
                val appInfo = pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                val label = pm.getApplicationLabel(appInfo).toString()
                installed.add(InstalledAppInfo(pkg, label, isBrowser = true))
            } catch (_: PackageManager.NameNotFoundException) {
                // Not installed on this device
            }
        }
        return installed.sortedBy { it.label.lowercase() }
    }

    fun getUserLaunchableNonBrowserApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val browserPkgs = getDetectedBrowserPackages(context)
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        }

        val seen = mutableSetOf<String>()
        val list = mutableListOf<InstalledAppInfo>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || pkg in browserPkgs || pkg in NEVER_BLOCK_PACKAGES) continue
            if (!seen.add(pkg)) continue
            val label = ri.loadLabel(pm).toString()
            list.add(InstalledAppInfo(pkg, label, isBrowser = false))
        }
        return list.sortedBy { it.label.lowercase() }
    }

    fun getAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info: ApplicationInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
    }
}
