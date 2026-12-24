package com.webguard.parental.ui

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.webguard.parental.WebGuardApp
import com.webguard.parental.accessibility.BrowserGuardAccessibilityService
import com.webguard.parental.admin.DeviceOwnerManager
import com.webguard.parental.data.ActivityLogStore
import com.webguard.parental.vpn.WebGuardVpnService

object RevertHelper {

    fun confirmAndRevertAll(context: Context, onReverted: () -> Unit) {
        AlertDialog.Builder(context)
            .setTitle("Revert All Changes?")
            .setMessage(
                "This will:\n" +
                    "• Turn OFF the Website Blocker\n" +
                    "• Turn OFF Browser & Hidden Web Blocker\n" +
                    "• Turn OFF Uninstall Protection / Extra Lock\n" +
                    "• Restore all hidden browsers and clear all custom rules\n\n" +
                    "Your phone will be completely back to normal (and WebGuard can be uninstalled safely or set up again anytime)."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Revert All Changes") { _, _ ->
                revertAll(context)
                onReverted()
            }
            .show()
    }

    /** Stops every protection component and restores the clean, disabled state. */
    fun revertAll(context: Context) {
        val prefs = WebGuardApp.instance.prefs
        val doManager = DeviceOwnerManager(context)

        // 1. Release Device Owner (restores hidden browsers, Always-on VPN, user restrictions)
        if (doManager.isDeviceOwner()) {
            doManager.clearDeviceOwner()
        }

        // 2. Remove Device Admin so uninstall is unlocked immediately
        if (doManager.isDeviceAdmin()) {
            doManager.removeDeviceAdmin()
        }

        // 3. Stop VPN Website Blocker
        WebGuardVpnService.stop(context)

        // 4. Turn off Accessibility Service programmatically
        BrowserGuardAccessibilityService.disableServiceNow()

        // 5. Clear activity logs and reset all toggles/lists back to clean OFF state
        ActivityLogStore.clear(context)
        prefs.revertAllSettingsPreservePin()
    }
}
