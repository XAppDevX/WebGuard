# Keep DeviceAdminReceiver, Services, and JNI Bridge
-keep class com.webguard.parental.admin.WebGuardDeviceAdminReceiver { *; }
-keep class com.webguard.parental.vpn.WebGuardVpnService { *; }
-keep class com.webguard.parental.accessibility.BrowserGuardAccessibilityService { *; }
-keep class hev.htproxy.TProxyService { *; }
