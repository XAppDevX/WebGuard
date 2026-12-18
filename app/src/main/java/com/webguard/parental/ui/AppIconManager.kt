package com.webguard.parental.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp

object AppIconManager {

    const val ICON_DRAGON = "dragon"
    const val ICON_AXOLOTL = "axolotl"

    private const val ALIAS_DRAGON = "com.webguard.parental.ui.LauncherDragon"
    private const val ALIAS_AXOLOTL = "com.webguard.parental.ui.LauncherAxolotl"

    fun getSelectedIcon(): String {
        return WebGuardApp.instance.prefs.selectedAppIcon
    }

    fun getPreviewDrawableRes(): Int {
        return if (getSelectedIcon() == ICON_AXOLOTL) {
            R.drawable.ic_preview_axolotl
        } else {
            R.drawable.ic_preview_dragon
        }
    }

    fun setAppIcon(context: Context, iconKey: String): Boolean {
        val targetKey = if (iconKey == ICON_AXOLOTL) ICON_AXOLOTL else ICON_DRAGON
        val pm = context.packageManager
        val dragonComp = ComponentName(context.packageName, ALIAS_DRAGON)
        val axolotlComp = ComponentName(context.packageName, ALIAS_AXOLOTL)

        val enableComp = if (targetKey == ICON_AXOLOTL) axolotlComp else dragonComp
        val disableComp = if (targetKey == ICON_AXOLOTL) dragonComp else axolotlComp

        return try {
            // Enable the new launcher alias BEFORE disabling the old one
            pm.setComponentEnabledSetting(
                enableComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                disableComp,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            WebGuardApp.instance.prefs.selectedAppIcon = targetKey
            true
        } catch (_: Exception) {
            false
        }
    }
}
