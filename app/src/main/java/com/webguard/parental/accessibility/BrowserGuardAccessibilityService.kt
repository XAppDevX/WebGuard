package com.webguard.parental.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.webguard.parental.WebGuardApp
import com.webguard.parental.data.ActivityLogStore
import com.webguard.parental.data.BrowserCatalog
import com.webguard.parental.ui.BlockedOverlayActivity
import com.webguard.parental.ui.PinActivity
import java.util.ArrayDeque

class BrowserGuardAccessibilityService : AccessibilityService() {

    private var cachedBrowserPackages: Set<String> = emptySet()
    private var lastBrowserRefreshMs: Long = 0L
    private var lastContentScanMs: Long = 0L
    private var lastBlockActionMs: Long = 0L
    private var connectedAtElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        isServiceConnected = true
        connectedAtElapsedMs = SystemClock.elapsedRealtime()
        try {
            refreshBrowserCacheIfNeeded(force = true)
        } catch (t: Throwable) {
            Log.w(TAG, "Browser cache refresh failed on connect", t)
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        isServiceConnected = false
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Nothing to clean up
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            handleAccessibilityEventSafe(event)
        } catch (t: Throwable) {
            // Never crash on cross-profile / work-profile / transient window SecurityExceptions
            Log.w(TAG, "Ignored accessibility error", t)
        }
    }

    private fun handleAccessibilityEventSafe(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in IGNORED_SYSTEM_DIALOG_PACKAGES) return

        val app = WebGuardApp.instance
        val prefs = app.prefs
        if (!prefs.masterProtectionEnabled) return
        if (prefs.isAdminPaused()) return

        val now = System.currentTimeMillis()
        if (now - lastBlockActionMs < BLOCK_COOLDOWN_MS) return

        val isWindowState = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowState && now - lastContentScanMs < CONTENT_SCAN_THROTTLE_MS) {
            return
        }
        if (!isWindowState) {
            lastContentScanMs = now
        }

        // 1. Tamper Protection (wait 12s after service first connects so Work Profile / Android
        //    Accessibility confirmation dialogs never get interrupted)
        val pastStartupGrace = (SystemClock.elapsedRealtime() - connectedAtElapsedMs) > STARTUP_GRACE_MS
        if (pastStartupGrace && prefs.tamperProtectionEnabled && prefs.hasPin() && !app.isParentSessionUnlocked) {
            if (checkTamperAttempt(pkg)) {
                return
            }
        }

        // 2. Standalone Browsers & Chrome Custom Tabs (which run under browser package)
        if (prefs.blockStandaloneBrowsers) {
            refreshBrowserCacheIfNeeded(force = false)
            if (pkg in cachedBrowserPackages && pkg !in prefs.unblockedBrowserPackages) {
                val appLabel = BrowserCatalog.getAppLabel(this, pkg)
                ActivityLogStore.record(this, "BROWSER", appLabel, "Browser blocked ($pkg)")
                triggerBlock(
                    title = "Blocked by Parent Controls",
                    detail = "$appLabel is blocked on this phone.",
                    goHomeFirst = true
                )
                return
            }
        }

        // 3. Embedded Browsers (WebViews & In-App Browser Activities inside any app)
        if (prefs.blockEmbeddedBrowsers) {
            if (pkg !in BrowserCatalog.NEVER_BLOCK_PACKAGES && pkg !in prefs.trustedWebViewApps) {
                val className = event.className?.toString()?.lowercase().orEmpty()
                val matchedActivity = isWindowState && EMBEDDED_ACTIVITY_KEYWORDS.any { className.contains(it) }
                val root = safeRootInActiveWindow()
                val matchedWebViewNode = if (!matchedActivity) hasVisibleWebView(root) else false

                if (matchedActivity || matchedWebViewNode) {
                    val appLabel = BrowserCatalog.getAppLabel(this, pkg)
                    ActivityLogStore.record(
                        this,
                        "WEBVIEW",
                        appLabel,
                        if (matchedWebViewNode) "Hidden in-app browser closed" else "In-app web view closed"
                    )
                    triggerBlock(
                        title = "Hidden Browser Blocked",
                        detail = "Web pages inside $appLabel are blocked by parent controls.",
                        goHomeFirst = false
                    )
                    return
                }
            }
        }
    }

    private fun safeRootInActiveWindow(): AccessibilityNodeInfo? {
        return try {
            rootInActiveWindow
        } catch (_: Throwable) {
            null
        }
    }

    private fun checkTamperAttempt(pkg: String): Boolean {
        if (pkg == "com.android.vpndialogs") {
            ActivityLogStore.record(this, "TAMPER", "VPN Disconnect Dialog", "Blocked by Parent PIN lock")
            triggerTamperPinPrompt("Turning off protection requires your Parent PIN.")
            return true
        }

        val root = safeRootInActiveWindow() ?: return false

        if (pkg == "com.google.android.packageinstaller" || pkg == "com.android.packageinstaller") {
            val texts = collectVisibleTextLower(root, maxNodes = 40)
            if (texts.any { it.contains("webguard") }) {
                ActivityLogStore.record(this, "TAMPER", "Uninstall Attempt", "Blocked uninstall of WebGuard")
                triggerTamperPinPrompt("Uninstalling WebGuard requires your Parent PIN.")
                return true
            }
            return false
        }

        if (pkg == "com.android.settings") {
            val texts = collectVisibleTextLower(root, maxNodes = 65)
            // Never interfere with Android's Work Profile cross-profile confirmation banners
            if (texts.any { it.contains("work profile") }) {
                return false
            }
            val matchedKeyword = TAMPER_SETTINGS_KEYWORDS.firstOrNull { kw ->
                texts.any { it.contains(kw) }
            }
            if (matchedKeyword != null) {
                ActivityLogStore.record(
                    this,
                    "TAMPER",
                    "Settings ($matchedKeyword)",
                    "Protected phone setting blocked"
                )
                triggerTamperPinPrompt("This phone setting requires your Parent PIN.")
                return true
            }
        }
        return false
    }

    private fun hasVisibleWebView(root: AccessibilityNodeInfo?): Boolean {
        if (root == null) return false
        return try {
            val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            queue.add(root to 0)
            var visited = 0

            while (queue.isNotEmpty() && visited < MAX_WEBVIEW_SCAN_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++

                val cls = node.className?.toString()
                if (cls != null && isWebViewClassName(cls) && node.isVisibleToUser) {
                    return true
                }

                if (depth < MAX_WEBVIEW_SCAN_DEPTH) {
                    val count = node.childCount
                    for (i in 0 until count) {
                        val child = try {
                            node.getChild(i)
                        } catch (_: Throwable) {
                            null
                        } ?: continue
                        queue.add(child to (depth + 1))
                    }
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun isWebViewClassName(className: String): Boolean {
        return className == "android.webkit.WebView" ||
            className.endsWith(".WebView") ||
            className.contains("ChromiumWebView", ignoreCase = true) ||
            className.contains("GeckoView", ignoreCase = true)
    }

    private fun collectVisibleTextLower(root: AccessibilityNodeInfo, maxNodes: Int): List<String> {
        val result = ArrayList<String>(32)
        try {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0

            while (queue.isNotEmpty() && visited < maxNodes) {
                val node = queue.removeFirst()
                visited++
                val t = node.text?.toString()?.trim()
                if (!t.isNullOrEmpty()) {
                    result.add(t.lowercase())
                }
                val desc = node.contentDescription?.toString()?.trim()
                if (!desc.isNullOrEmpty()) {
                    result.add(desc.lowercase())
                }
                val count = node.childCount
                for (i in 0 until count) {
                    val child = try {
                        node.getChild(i)
                    } catch (_: Throwable) {
                        null
                    } ?: continue
                    queue.add(child)
                }
            }
        } catch (_: Throwable) {
        }
        return result
    }

    private fun triggerBlock(title: String, detail: String, goHomeFirst: Boolean) {
        lastBlockActionMs = System.currentTimeMillis()
        try {
            if (goHomeFirst) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            } else {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        } catch (_: Throwable) {
        }
        try {
            val intent = Intent(this, BlockedOverlayActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(BlockedOverlayActivity.EXTRA_TITLE, title)
                putExtra(BlockedOverlayActivity.EXTRA_DETAIL, detail)
            }
            startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not show BlockedOverlayActivity", t)
        }
    }

    private fun triggerTamperPinPrompt(message: String) {
        lastBlockActionMs = System.currentTimeMillis()
        try {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } catch (_: Throwable) {
        }
        try {
            val intent = Intent(this, PinActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_ADMIN_PAUSE)
                putExtra(PinActivity.EXTRA_PROMPT_MESSAGE, message)
            }
            startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not show PinActivity for tamper prompt", t)
        }
    }

    private fun refreshBrowserCacheIfNeeded(force: Boolean) {
        val now = System.currentTimeMillis()
        if (force || now - lastBrowserRefreshMs > BROWSER_CACHE_TTL_MS || cachedBrowserPackages.isEmpty()) {
            cachedBrowserPackages = try {
                BrowserCatalog.getDetectedBrowserPackages(this)
            } catch (_: Throwable) {
                BrowserCatalog.KNOWN_BROWSER_PACKAGES
            }
            lastBrowserRefreshMs = now
        }
    }

    companion object {
        private const val TAG = "WebGuardA11y"

        @Volatile
        private var activeInstance: BrowserGuardAccessibilityService? = null

        @Volatile
        var isServiceConnected: Boolean = false
            private set

        fun disableServiceNow(): Boolean {
            val inst = activeInstance ?: return false
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    inst.disableSelf()
                    isServiceConnected = false
                    true
                } else {
                    false
                }
            } catch (_: Throwable) {
                false
            }
        }

        private const val STARTUP_GRACE_MS = 12_000L
        private const val BLOCK_COOLDOWN_MS = 900L
        private const val CONTENT_SCAN_THROTTLE_MS = 300L
        private const val BROWSER_CACHE_TTL_MS = 30_000L
        private const val MAX_WEBVIEW_SCAN_NODES = 120
        private const val MAX_WEBVIEW_SCAN_DEPTH = 14

        private val IGNORED_SYSTEM_DIALOG_PACKAGES = setOf(
            "android",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.managedprovisioning",
            "com.google.android.apps.work.clouddpc",
            "com.android.intentresolver"
        )

        private val EMBEDDED_ACTIVITY_KEYWORDS = listOf(
            "webviewactivity",
            "inappbrowser",
            "customtabactivity",
            "translucentcustomtab",
            "browseractivity",
            "webbrowseractivity",
            "webdialogactivity",
            "authtabactivity",
            "helpwebview",
            "in_app_browser"
        )

        private val TAMPER_SETTINGS_KEYWORDS = listOf(
            "webguard",
            "private dns",
            "always-on vpn",
            "block connections without vpn",
            "disconnect vpn",
            "device admin",
            "accessibility",
            "erase all data",
            "factory reset",
            "multiple users",
            "add guest"
        )
    }
}
