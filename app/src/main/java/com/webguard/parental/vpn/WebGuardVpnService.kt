package com.webguard.parental.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.ui.PinActivity
import hev.htproxy.TProxyService
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

enum class VpnState {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR
}

class WebGuardVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var socks5Server: LocalFilteringSocks5Server? = null
    private val lifecycleExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                lifecycleExecutor.execute {
                    stopVpnInternal(clearError = true)
                    stopSelf()
                }
                START_NOT_STICKY
            }
            ACTION_RESTART -> {
                try {
                    startForegroundCompat()
                } catch (_: Throwable) {
                }
                updateState(VpnState.STARTING, null)
                lifecycleExecutor.execute {
                    stopVpnInternal(clearError = true)
                    startVpnInternal()
                }
                START_STICKY
            }
            else -> {
                // Must call startForeground synchronously on main thread within 5s on Android 14+
                try {
                    startForegroundCompat()
                } catch (t: Throwable) {
                    Log.e(TAG, "startForeground failed", t)
                    updateState(VpnState.ERROR, "Could not start background protection: ${t.message}")
                    stopSelf()
                    return START_NOT_STICKY
                }
                updateState(VpnState.STARTING, null)
                lifecycleExecutor.execute { startVpnInternal() }
                START_STICKY
            }
        }
    }

    override fun onRevoke() {
        lifecycleExecutor.execute {
            stopVpnInternal(clearError = false)
            updateState(
                VpnState.ERROR,
                "Another VPN turned off WebGuard. Open Phone VPN Settings and disable other VPNs."
            )
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnInternal(clearError = false)
        try {
            lifecycleExecutor.shutdownNow()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun startVpnInternal() {
        if (running && isNativeTunnelAlive()) {
            updateState(VpnState.RUNNING, null)
            return
        }

        // Clean up any stale state first
        stopVpnInternal(clearError = true)
        updateState(VpnState.STARTING, null)

        try {
            // 1. Start local filtering SOCKS5 server on 127.0.0.1
            val proxy = LocalFilteringSocks5Server(
                context = this,
                protectTcp = { sock -> protect(sock) },
                protectUdp = { sock -> protect(sock) }
            )
            val socksPort = proxy.start()
            socks5Server = proxy

            // 2. Establish full-tunnel VPN (try IPv4+IPv6 first, fallback to IPv4-only if needed)
            var pfd = establishTunnel(includeIpv6 = true)
            var usingIpv6 = true
            if (pfd == null) {
                Log.w(TAG, "Dual-stack establish() returned null, retrying IPv4-only")
                pfd = establishTunnel(includeIpv6 = false)
                usingIpv6 = false
            }

            if (pfd == null) {
                val msg = "Android blocked WebGuard from starting its VPN. Another VPN (such as Google VPN or a Work Profile VPN) may be active. Tap 'Open Phone VPN Settings' to turn off any other VPN, then try again."
                Log.e(TAG, msg)
                stopVpnInternal(clearError = false)
                updateState(VpnState.ERROR, msg)
                stopSelf()
                return
            }
            vpnInterface = pfd

            // 3. Write hev-socks5-tunnel YAML config and start lwIP tunnel
            val configFile = File(cacheDir, "webguard_tun.yml")
            configFile.writeText(buildTunnelConfig(socksPort, usingIpv6))

            val started = TProxyService.TProxyStartService(configFile.absolutePath, pfd.fd)
            if (!started) {
                val msg = "Could not start the local filter engine (TProxyStartService failed)."
                Log.e(TAG, msg)
                stopVpnInternal(clearError = false)
                updateState(VpnState.ERROR, msg)
                stopSelf()
                return
            }

            // Give native pthread a moment to parse YAML & bind TUN fd, then verify it stayed alive
            try {
                Thread.sleep(150L)
            } catch (_: InterruptedException) {
            }

            if (!isNativeTunnelAlive()) {
                val msg = "The local filter engine stopped right after starting. Try turning Website Blocker on again."
                Log.e(TAG, msg)
                stopVpnInternal(clearError = false)
                updateState(VpnState.ERROR, msg)
                stopSelf()
                return
            }

            running = true
            updateState(VpnState.RUNNING, null)
            Log.i(TAG, "WebGuard full-tunnel VPN active (SOCKS5 port=$socksPort, ipv6=$usingIpv6)")
        } catch (t: Throwable) {
            val msg = "Website Blocker failed to start: ${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, msg, t)
            stopVpnInternal(clearError = false)
            updateState(VpnState.ERROR, msg)
            stopSelf()
        }
    }

    private fun establishTunnel(includeIpv6: Boolean): ParcelFileDescriptor? {
        return try {
            val builder = Builder()
                .setSession("WebGuard Parental Filter")
                .setMtu(TUN_MTU)
                .addAddress(TUN_IPV4, 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer(TUN_DNS_IPV4)

            if (includeIpv6) {
                builder
                    .addAddress(TUN_IPV6, 126)
                    .addRoute("::", 0)
                    .addDnsServer(TUN_DNS_IPV6)
            }

            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: Exception) {
                Log.w(TAG, "addDisallowedApplication failed for self", e)
            }

            // Exclude native SMS/MMS/RCS/IMS/Wi-Fi-texting system apps so calls & texts
            // over both Wi-Fi and cellular always work even in strict Zero-Trust mode.
            // (Web links tapped inside text messages still open Chrome/WebViews, which stay blocked!)
            if (WebGuardApp.instance.prefs.allowEssentialAndroid) {
                for (pkg in ESSENTIAL_TELEPHONY_AND_MESSAGING_PACKAGES) {
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (_: Exception) {
                        // Package not installed on this device model
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            builder.establish()
        } catch (t: Throwable) {
            Log.w(TAG, "establishTunnel(ipv6=$includeIpv6) threw", t)
            null
        }
    }

    private fun isNativeTunnelAlive(): Boolean {
        return try {
            TProxyService.TProxyIsRunning()
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildTunnelConfig(socksPort: Int, includeIpv6: Boolean): String {
        val ipv6Line = if (includeIpv6) "  ipv6: '$TUN_IPV6'\n" else ""
        return "tunnel:\n" +
            "  mtu: $TUN_MTU\n" +
            "  ipv4: $TUN_IPV4\n" +
            ipv6Line +
            "socks5:\n" +
            "  port: $socksPort\n" +
            "  address: 127.0.0.1\n" +
            "  udp: 'udp'\n" +
            "misc:\n" +
            "  task-stack-size: 81920\n" +
            "  tcp-buffer-size: 65536\n" +
            "  connect-timeout: 10000\n" +
            "  tcp-read-write-timeout: 300000\n" +
            "  udp-read-write-timeout: 60000\n" +
            "  log-level: warn\n"
    }

    private fun stopVpnInternal(clearError: Boolean) {
        running = false
        try {
            if (isNativeTunnelAlive()) {
                TProxyService.TProxyStopService()
            }
        } catch (_: Throwable) {
        }
        try {
            vpnInterface?.close()
        } catch (_: Exception) {
        }
        vpnInterface = null
        try {
            socks5Server?.stop()
        } catch (_: Exception) {
        }
        socks5Server = null
        if (clearError) {
            updateState(VpnState.STOPPED, null)
        }
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, PinActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, WebGuardApp.CHANNEL_VPN)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("WebGuard Protection Active")
            .setContentText("Blocking websites and hidden browsers")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "WebGuardVpn"
        private const val NOTIFICATION_ID = 1001
        private const val TUN_MTU = 8500
        private const val TUN_IPV4 = "198.18.0.1"
        private const val TUN_DNS_IPV4 = "198.18.0.2"
        private const val TUN_IPV6 = "fc00::1"
        private const val TUN_DNS_IPV6 = "fc00::2"

        const val ACTION_START = "com.webguard.parental.vpn.START"
        const val ACTION_STOP = "com.webguard.parental.vpn.STOP"
        const val ACTION_RESTART = "com.webguard.parental.vpn.RESTART"

        // Native SMS, MMS, RCS, VoWiFi/IWLAN, and Carrier IMS packages on Pixel & Motorola
        private val ESSENTIAL_TELEPHONY_AND_MESSAGING_PACKAGES = listOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.android.mms.service",
            "com.motorola.messaging",
            "com.samsung.android.messaging",
            "com.google.android.ims",
            "com.google.android.iwlan",
            "com.shannon.imsservice",
            "com.shannon.rcsservice",
            "com.mediatek.ims",
            "com.qti.ims",
            "org.codeaurora.ims",
            "com.qualcomm.qti.ims",
            "com.sec.imsservice",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.providers.telephony",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.google.android.carrier",
            "com.android.carrierdefaultapp",
            "com.google.android.cellbroadcastreceiver"
        )

        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<(VpnState, String?) -> Unit>()

        @Volatile
        var state: VpnState = VpnState.STOPPED
            private set

        @Volatile
        var lastError: String? = null
            private set

        val isRunning: Boolean
            get() = state == VpnState.RUNNING

        fun addStateListener(listener: (VpnState, String?) -> Unit) {
            listeners.add(listener)
        }

        fun removeStateListener(listener: (VpnState, String?) -> Unit) {
            listeners.remove(listener)
        }

        private fun updateState(newState: VpnState, error: String?) {
            state = newState
            lastError = error
            mainHandler.post {
                for (l in listeners) {
                    try {
                        l(newState, error)
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, WebGuardVpnService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, WebGuardVpnService::class.java).apply {
                action = ACTION_RESTART
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WebGuardVpnService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                updateState(VpnState.STOPPED, null)
            }
        }
    }
}
