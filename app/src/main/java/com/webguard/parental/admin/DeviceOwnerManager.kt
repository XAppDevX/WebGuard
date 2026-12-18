package com.webguard.parental.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import com.webguard.parental.data.BrowserCatalog

class DeviceOwnerManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val admin = WebGuardDeviceAdminReceiver.getComponentName(context)

    fun isDeviceAdmin(): Boolean = dpm.isAdminActive(admin)

    fun removeDeviceAdmin(): Boolean {
        if (!isDeviceAdmin()) return true
        return try {
            dpm.removeActiveAdmin(admin)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

    fun isPackageHidden(packageName: String): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.isApplicationHidden(admin, packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun setPackageHidden(packageName: String, hidden: Boolean): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.setApplicationHidden(admin, packageName, hidden)
        } catch (_: Exception) {
            false
        }
    }

    fun hideAllBrowsers(hidden: Boolean): Int {
        if (!isDeviceOwner()) return 0
        val browsers = BrowserCatalog.getInstalledBrowsers(context)
        var count = 0
        for (b in browsers) {
            if (setPackageHidden(b.packageName, hidden)) {
                count++
            }
        }
        return count
    }

    fun isUninstallBlocked(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.isUninstallBlocked(admin, context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun setUninstallBlocked(blocked: Boolean): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.setUninstallBlocked(admin, context.packageName, blocked)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isAlwaysOnVpnLocked(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.getAlwaysOnVpnPackage(admin) == context.packageName
        } catch (_: Exception) {
            false
        }
    }

    fun setAlwaysOnVpnLocked(locked: Boolean): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            if (locked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    dpm.setAlwaysOnVpnPackage(admin, context.packageName, true, emptySet())
                } else {
                    dpm.setAlwaysOnVpnPackage(admin, context.packageName, true)
                }
            } else {
                dpm.setAlwaysOnVpnPackage(admin, null, false)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun areHardLockRestrictionsActive(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            val bundle = dpm.getUserRestrictions(admin)
            bundle.getBoolean(UserManager.DISALLOW_SAFE_BOOT, false)
        } catch (_: Exception) {
            false
        }
    }

    fun setHardLockRestrictions(enabled: Boolean): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            val restrictions = mutableListOf(
                UserManager.DISALLOW_SAFE_BOOT,
                UserManager.DISALLOW_ADD_USER,
                UserManager.DISALLOW_CONFIG_VPN,
                UserManager.DISALLOW_FACTORY_RESET
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                restrictions.add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
            }
            for (r in restrictions) {
                if (enabled) {
                    dpm.addUserRestriction(admin, r)
                } else {
                    dpm.clearUserRestriction(admin, r)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun clearDeviceOwner(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            // Undo locks cleanly before releasing Device Owner
            setHardLockRestrictions(false)
            setAlwaysOnVpnLocked(false)
            setUninstallBlocked(false)
            hideAllBrowsers(false)
            dpm.clearDeviceOwnerApp(context.packageName)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getAdbCommand(): String {
        return "adb shell dpm set-device-owner ${context.packageName}/${WebGuardDeviceAdminReceiver::class.java.name}"
    }
}
