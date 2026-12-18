package com.webguard.parental.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- PIN Management (PBKDF2-HMAC-SHA256) ---

    fun hasPin(): Boolean {
        return !prefs.getString(KEY_PIN_HASH, null).isNullOrEmpty()
    }

    fun setPin(pin: String) {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val hash = hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val hashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expectedHash = Base64.decode(hashB64, Base64.NO_WRAP)
        val actualHash = hashPin(pin, salt)
        val matches = MessageDigest.isEqual(expectedHash, actualHash)
        if (matches) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
        } else {
            val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            val unseen = prefs.getInt(KEY_UNSEEN_FAILED_LOGINS, 0) + 1
            val editor = prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, attempts)
                .putInt(KEY_UNSEEN_FAILED_LOGINS, unseen)
                .putLong(KEY_LAST_FAILED_LOGIN_MS, System.currentTimeMillis())
            if (attempts >= MAX_ATTEMPTS_BEFORE_LOCKOUT) {
                val multiplier = (attempts - MAX_ATTEMPTS_BEFORE_LOCKOUT + 1).coerceAtMost(5)
                editor.putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + multiplier * 30_000L)
            }
            editor.apply()
        }
        return matches
    }

    fun getUnseenFailedLogins(): Int = prefs.getInt(KEY_UNSEEN_FAILED_LOGINS, 0)

    fun getLastFailedLoginTimeMs(): Long = prefs.getLong(KEY_LAST_FAILED_LOGIN_MS, 0L)

    fun clearUnseenFailedLogins() {
        prefs.edit().putInt(KEY_UNSEEN_FAILED_LOGINS, 0).apply()
    }

    fun getLockoutRemainingMs(): Long {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun getFailedAttempts(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 10_000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    // --- Parent Temporary Admin Pause ---

    fun setAdminPauseMinutes(minutes: Int) {
        val until = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        prefs.edit().putLong(KEY_ADMIN_PAUSE_UNTIL, until).apply()
    }

    fun isAdminPaused(): Boolean {
        return System.currentTimeMillis() < prefs.getLong(KEY_ADMIN_PAUSE_UNTIL, 0L)
    }

    fun getAdminPauseRemainingMs(): Long {
        return (prefs.getLong(KEY_ADMIN_PAUSE_UNTIL, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun clearAdminPause() {
        prefs.edit().putLong(KEY_ADMIN_PAUSE_UNTIL, 0L).apply()
    }

    // --- Master & Feature Toggles ---

    var selectedAppIcon: String
        get() = prefs.getString(KEY_APP_ICON, "dragon") ?: "dragon"
        set(value) = prefs.edit().putString(KEY_APP_ICON, value).apply()

    var setupWizardCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_WIZARD_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_SETUP_WIZARD_DONE, value).apply()

    var masterProtectionEnabled: Boolean
        get() = prefs.getBoolean(KEY_MASTER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_MASTER_ENABLED, value).apply()

    var vpnDesiredEnabled: Boolean
        get() = prefs.getBoolean(KEY_VPN_DESIRED, true)
        set(value) = prefs.edit().putBoolean(KEY_VPN_DESIRED, value).apply()

    var blockStandaloneBrowsers: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_BROWSERS, true)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_BROWSERS, value).apply()

    var blockEmbeddedBrowsers: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_EMBEDDED, true)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_EMBEDDED, value).apply()

    var tamperProtectionEnabled: Boolean
        get() = prefs.getBoolean(KEY_TAMPER_PROTECTION, true)
        set(value) = prefs.edit().putBoolean(KEY_TAMPER_PROTECTION, value).apply()

    // --- Zero-Trust & Domain Filtering Settings ---

    // Defaults to TRUE (Zero-Trust Policy: block everything unless explicitly authorized)
    var blockAllWebMode: Boolean
        get() = prefs.getBoolean(KEY_ZERO_TRUST_V3, true)
        set(value) = prefs.edit().putBoolean(KEY_ZERO_TRUST_V3, value).apply()

    var allowEssentialAndroid: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_ESSENTIAL_ANDROID, true)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_ESSENTIAL_ANDROID, value).apply()

    // Used in Zero-Trust mode: popular sites explicitly authorized by parent (empty by default = all blocked)
    var authorizedPopularSiteIds: Set<String>
        get() = prefs.getStringSet(KEY_AUTHORIZED_POPULAR_SITES, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_AUTHORIZED_POPULAR_SITES, value.toSet()).apply()

    fun setPopularSiteAuthorized(siteId: String, authorized: Boolean) {
        val current = authorizedPopularSiteIds.toMutableSet()
        if (authorized) current.add(siteId) else current.remove(siteId)
        authorizedPopularSiteIds = current
    }

    fun isPopularSiteAuthorized(siteId: String): Boolean = siteId in authorizedPopularSiteIds

    // Used if parent turns Zero-Trust OFF (Blocklist mode)
    var blockedPopularSiteIds: Set<String>
        get() {
            if (!prefs.contains(KEY_POPULAR_SITES_INITIALIZED)) {
                return DomainFilterEngine.DEFAULT_BLOCKED_SITE_IDS
            }
            return prefs.getStringSet(KEY_BLOCKED_POPULAR_SITES, emptySet())?.toSet() ?: emptySet()
        }
        set(value) {
            prefs.edit()
                .putBoolean(KEY_POPULAR_SITES_INITIALIZED, true)
                .putStringSet(KEY_BLOCKED_POPULAR_SITES, value.toSet())
                .apply()
        }

    fun setPopularSiteBlocked(siteId: String, blocked: Boolean) {
        val current = blockedPopularSiteIds.toMutableSet()
        if (blocked) current.add(siteId) else current.remove(siteId)
        blockedPopularSiteIds = current
    }

    fun isPopularSiteBlocked(siteId: String): Boolean = siteId in blockedPopularSiteIds

    // Custom blocked domains (for Blocklist mode)
    var customBlockedDomains: Set<String>
        get() = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, value.toSet()).apply()

    var pausedCustomDomains: Set<String>
        get() = prefs.getStringSet(KEY_PAUSED_CUSTOM_DOMAINS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_PAUSED_CUSTOM_DOMAINS, value.toSet()).apply()

    // Approved / Allowed domains (Zero-Trust allowlist + override in Blocklist mode)
    var allowedDomains: Set<String>
        get() = prefs.getStringSet(KEY_ALLOWED_DOMAINS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_ALLOWED_DOMAINS, value.toSet()).apply()

    // Subset of allowedDomains temporarily paused OFF without deleting
    var pausedAllowedDomains: Set<String>
        get() = prefs.getStringSet(KEY_PAUSED_ALLOWED_DOMAINS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_PAUSED_ALLOWED_DOMAINS, value.toSet()).apply()

    var unblockedBrowserPackages: Set<String>
        get() = prefs.getStringSet(KEY_UNBLOCKED_BROWSERS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_UNBLOCKED_BROWSERS, value.toSet()).apply()

    var trustedWebViewApps: Set<String>
        get() = prefs.getStringSet(KEY_TRUSTED_WEBVIEW_APPS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_TRUSTED_WEBVIEW_APPS, value.toSet()).apply()

    fun addCustomBlockedDomain(raw: String): String? {
        val clean = DomainFilterEngine.normalizeDomain(raw)
        if (clean.isEmpty() || !clean.contains('.')) return null
        customBlockedDomains = customBlockedDomains.toMutableSet().apply { add(clean) }
        pausedCustomDomains = pausedCustomDomains.toMutableSet().apply { remove(clean) }
        return clean
    }

    fun setCustomDomainEnabled(domain: String, enabled: Boolean) {
        val paused = pausedCustomDomains.toMutableSet()
        if (enabled) paused.remove(domain) else paused.add(domain)
        pausedCustomDomains = paused
    }

    fun isCustomDomainEnabled(domain: String): Boolean = domain !in pausedCustomDomains

    fun removeCustomBlockedDomain(domain: String) {
        customBlockedDomains = customBlockedDomains.toMutableSet().apply { remove(domain) }
        pausedCustomDomains = pausedCustomDomains.toMutableSet().apply { remove(domain) }
    }

    fun addAllowedDomain(raw: String): String? {
        val clean = DomainFilterEngine.normalizeDomain(raw)
        if (clean.isEmpty() || !clean.contains('.')) return null
        allowedDomains = allowedDomains.toMutableSet().apply { add(clean) }
        pausedAllowedDomains = pausedAllowedDomains.toMutableSet().apply { remove(clean) }
        return clean
    }

    fun setAllowedDomainEnabled(domain: String, enabled: Boolean) {
        val paused = pausedAllowedDomains.toMutableSet()
        if (enabled) paused.remove(domain) else paused.add(domain)
        pausedAllowedDomains = paused
    }

    fun isAllowedDomainEnabled(domain: String): Boolean = domain !in pausedAllowedDomains

    fun removeAllowedDomain(domain: String) {
        allowedDomains = allowedDomains.toMutableSet().apply { remove(domain) }
        pausedAllowedDomains = pausedAllowedDomains.toMutableSet().apply { remove(domain) }
    }

    fun buildFilterConfig(): FilterConfig {
        val activeCustomBlocked = customBlockedDomains - pausedCustomDomains
        val activeAllowed = allowedDomains - pausedAllowedDomains
        return FilterConfig(
            masterEnabled = masterProtectionEnabled && !isAdminPaused(),
            blockAllWebMode = blockAllWebMode,
            allowEssentialAndroid = allowEssentialAndroid,
            authorizedPopularSiteIds = authorizedPopularSiteIds,
            blockedPopularSiteIds = blockedPopularSiteIds,
            activeCustomBlockedDomains = activeCustomBlocked,
            allowedDomains = activeAllowed
        )
    }

    /**
     * Reverts all protection rules, pauses blocking, and resets lists cleanly
     * while preserving the Parent PIN so the parent stays in control.
     */
    fun revertAllSettingsPreservePin() {
        val salt = prefs.getString(KEY_PIN_SALT, null)
        val hash = prefs.getString(KEY_PIN_HASH, null)
        prefs.edit().clear().apply()
        val editor = prefs.edit()
        if (salt != null && hash != null) {
            editor.putString(KEY_PIN_SALT, salt)
            editor.putString(KEY_PIN_HASH, hash)
        }
        editor.putBoolean(KEY_MASTER_ENABLED, false)
        editor.putBoolean(KEY_VPN_DESIRED, false)
        editor.putBoolean(KEY_SETUP_WIZARD_DONE, false)
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "webguard_prefs"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_UNSEEN_FAILED_LOGINS = "unseen_failed_logins"
        private const val KEY_LAST_FAILED_LOGIN_MS = "last_failed_login_ms"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until"
        private const val KEY_ADMIN_PAUSE_UNTIL = "admin_pause_until"
        private const val MAX_ATTEMPTS_BEFORE_LOCKOUT = 5

        private const val KEY_APP_ICON = "selected_app_icon"
        private const val KEY_SETUP_WIZARD_DONE = "setup_wizard_done"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_VPN_DESIRED = "vpn_desired"
        private const val KEY_BLOCK_BROWSERS = "block_browsers"
        private const val KEY_BLOCK_EMBEDDED = "block_embedded"
        private const val KEY_TAMPER_PROTECTION = "tamper_protection"

        private const val KEY_ZERO_TRUST_V3 = "zero_trust_mode_v3"
        private const val KEY_ALLOW_ESSENTIAL_ANDROID = "allow_essential_android"
        private const val KEY_AUTHORIZED_POPULAR_SITES = "authorized_popular_sites_v3"
        private const val KEY_POPULAR_SITES_INITIALIZED = "popular_sites_initialized_v2"
        private const val KEY_BLOCKED_POPULAR_SITES = "blocked_popular_sites_v2"

        private const val KEY_CUSTOM_BLOCKED = "custom_blocked_domains"
        private const val KEY_PAUSED_CUSTOM_DOMAINS = "paused_custom_domains"
        private const val KEY_ALLOWED_DOMAINS = "allowed_domains"
        private const val KEY_PAUSED_ALLOWED_DOMAINS = "paused_allowed_domains"
        private const val KEY_UNBLOCKED_BROWSERS = "unblocked_browser_packages"
        private const val KEY_TRUSTED_WEBVIEW_APPS = "trusted_webview_apps"
    }
}
