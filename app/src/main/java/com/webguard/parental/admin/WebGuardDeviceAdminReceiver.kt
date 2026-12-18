package com.webguard.parental.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class WebGuardDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling WebGuard Device Admin will reduce parental control protection."
    }

    companion object {
        fun getComponentName(context: Context): ComponentName {
            return ComponentName(context, WebGuardDeviceAdminReceiver::class.java)
        }
    }
}
