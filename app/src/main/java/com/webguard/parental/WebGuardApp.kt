package com.webguard.parental

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.webguard.parental.data.PrefsManager

class WebGuardApp : Application() {

    lateinit var prefs: PrefsManager
        private set

    @Volatile
    var isParentSessionUnlocked: Boolean = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PrefsManager(this)
        createNotificationChannels()

        // Automatically re-lock the parent dashboard whenever the app goes into background
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                isParentSessionUnlocked = false
            }
        })
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val vpnChannel = NotificationChannel(
            CHANNEL_VPN,
            "WebGuard Protection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows when WebGuard domain filtering is active"
            setShowBadge(false)
        }
        manager.createNotificationChannel(vpnChannel)
    }

    companion object {
        const val CHANNEL_VPN = "webguard_vpn_channel"

        @Volatile
        lateinit var instance: WebGuardApp
            private set
    }
}
