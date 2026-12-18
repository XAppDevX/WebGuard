package com.webguard.parental.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.webguard.parental.data.PrefsManager
import com.webguard.parental.vpn.WebGuardVpnService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val prefs = PrefsManager(context)
            if (prefs.masterProtectionEnabled && prefs.vpnDesiredEnabled) {
                // VpnService.prepare returns null when VPN permission is already granted
                if (VpnService.prepare(context) == null) {
                    WebGuardVpnService.start(context)
                }
            }
        }
    }
}
