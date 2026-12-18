<div align="center">

<img src="app/src/main/res/drawable-xhdpi/ic_preview_dragon.png" width="110" alt="WebGuard Dragon Icon" />
&nbsp;&nbsp;&nbsp;
<img src="app/src/main/res/drawable-xhdpi/ic_preview_axolotl.png" width="110" alt="WebGuard Axolotl Icon" />

# 🛡️ WebGuard

**Zero-Trust Parental Controls for Android (Android 8 – 16)**  
*Built for parents — blocks web browsers, hidden in-app browsers, and unapproved websites while keeping calls and texting working.*

[![Download Latest APK](https://img.shields.io/badge/⬇_Download_Latest_APK-WebGuard_v1.7.0-00CC33?style=for-the-badge)](https://github.com/XAppDevX/WebGuard/releases/latest)
[![License: All Rights Reserved](https://img.shields.io/badge/License-All_Rights_Reserved-FF5252?style=for-the-badge)](LICENSE)

</div>

---

## ✨ What WebGuard Does

Kids often bypass normal parental controls by tapping hidden links inside games, apps, or phone Settings to open embedded browsers and reach Google, YouTube, or social media. **WebGuard shuts down every loophole while staying simple enough for any parent to set up in 2 minutes:**

| Feature | How It Protects Your Child |
| :--- | :--- |
| **🔒 Zero-Trust Website Blocker** | Blocks **every website on the internet by default** (Google, YouTube, X/Twitter, TikTok, Instagram, proxy sites, etc.) unless you explicitly approve a site (like a school website). Everything stays **100% on the phone** — no outside servers or accounts. |
| **🚫 Blocks Browsers & Hidden In-App Web Views** | Immediately closes standalone browsers (Chrome, Firefox, Edge, Brave, Google App, YouTube, X) **and** hidden mini-browsers (`WebView` / Chrome Custom Tabs) inside games and Settings. |
| **📞 Calls & Texting Keep Working** | Regular phone calls, cellular SMS/MMS, and **Wi-Fi texting (RCS)** continue working normally — while web links tapped inside text messages remain blocked. |
| **🔑 Parent PIN + Failed Login Alerts** | Every setting is locked behind your secret 4–8 digit Parent PIN. Wrong PIN attempts are logged in the **Activity** tab and trigger a warning banner on the Home screen. |
| **🎬 Built-In Offline Setup Video** | Tap the **▶ Video** button in the top-right corner of the setup wizard anytime to watch a 35-second walkthrough right inside the app (works completely offline). |
| **🐉 Switchable Mascot Icons** | Choose between the **Dragon** (default) and **Axolotl** home-screen icons in **Settings**. |
| **⬇️ One-Tap In-App Updates** | Tap **Settings → Update** (top right) anytime to check GitHub for newer versions and install updates directly on the phone. |
| **↩️ One-Tap Revert All Changes** | Ready to remove restrictions? Tap **Revert All Changes** to cleanly turn off every blocker and unlock uninstall in one step. |

---

## 📱 First-Time Parent Install Guide (No Computer Needed)

### Step 1 — Download & Install WebGuard
1. On your child's Android phone, open **[Latest Releases](https://github.com/XAppDevX/WebGuard/releases/latest)** and tap **`WebGuard-v1.7.0.apk`** to download it.
2. Open the **Files** app → **Downloads** → tap **`WebGuard-v1.7.0.apk`**.
3. If Android asks *"Allow from this source"*, turn the switch **ON** once, then tap **Install** and **Open**.

### Step 2 — Create Your Secret Parent PIN
- Choose a **4 to 8 digit PIN** only you know and enter it twice to confirm.
- WebGuard will immediately open the **3-Step Guided Setup** (with a **▶ Video** button in the top-right corner if you want to watch the 35-second walkthrough).

### Step 3 — Follow the 3 Guided Steps Inside the App
1. **Turn On Website Blocker**  
   Tap **Turn On Website Blocker** → tap **OK** on Android's *"Connection request"* popup.  
   > **Tip:** If you see a red notice saying another VPN (such as *VPN by Google*) is blocking WebGuard, tap **Open Phone VPN Settings →** right inside the notice, turn off the other VPN, and return to WebGuard.
2. **Turn On Browser & Hidden Web Blocker**  
   - **Android 15 / 16 (Motorola Moto G 5G 2025, Google Pixel, etc.):** If WebGuard is grayed out (*"Restricted setting"*), tap **Unlock Restricted Setting** → tap the **3 dots (`⋮`)** in the top-right corner → tap **Allow restricted settings** → press Back.
   - Tap **Open Phone Accessibility** → tap **WebGuard Parent Controls** → turn the switch **ON** → tap **Allow**.
3. **Lock It Down (Recommended)**  
   - Tap **Prevent App Uninstall** → tap **Activate** so your child cannot delete WebGuard.
   - Tap **Keep Blocker Always On** → tap the gear icon next to **WebGuard** → turn ON **Always-on VPN** and **Block connections without VPN**.

### Step 4 — Hand the Phone Back
- Tap **Finish Setup**.
- Use the **Websites** tab to approve any safe school websites you want allowed — everything else stays blocked under Zero-Trust mode.
- Always tap **Lock & Exit** on the **Home** tab before handing the phone back to your child.

---

## 🔄 How to Update WebGuard Later
1. Open **WebGuard** and enter your Parent PIN.
2. Go to the **Settings** tab and tap the **⬇ Update** button in the top-right corner.
3. If a newer version is available on GitHub, tap **Download & Install** — WebGuard handles the rest automatically.

---

## 🛟 Quick Troubleshooting

- **Need to adjust phone settings without getting locked out?**  
  Open WebGuard → enter your Parent PIN → tap **Pause 5 Min** on the **Home** tab. Tap **Turn Back ON** when you're done.
- **Want to completely undo everything or uninstall WebGuard?**  
  Open WebGuard → enter your Parent PIN → tap **Revert All Changes** (on the **Home** or **Settings** tab). This turns off all blockers, disables Accessibility and Uninstall Protection, and restores the phone completely.
- **Want to allow a specific trusted school app to show web pages?**  
  Go to the **Apps** tab → scroll to **Trusted Apps (Allow Built-in Web)** and turn ON only that app.

---

## 🛠️ For Developers / Building from Source

```bash
# Run unit tests & build release APK (JDK 17 + Android SDK API 36 / Build-Tools 35)
gradle testDebugUnitTest assembleRelease --no-daemon

# Install over USB via ADB
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Publishing a New Release (for the In-App Updater)
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build the signed release APK (`gradle testDebugUnitTest assembleRelease`).
3. Create a GitHub Release tagged `v<versionName>` (e.g., `v1.8.0`) and attach the signed `.apk` asset — every installed copy of WebGuard will immediately detect it via **Settings → Update**.

---

## ⚖️ License

**Copyright © 2026 XAppDevX. All Rights Reserved.**

WebGuard's source code, UI, custom Dragon & Axolotl artwork, setup video, and compiled releases are proprietary and protected under [LICENSE](LICENSE). Personal, non-commercial use of official releases from this repository is permitted; copying, modifying, redistributing, re-uploading, or commercial use without prior written permission is strictly prohibited. Third-party open-source attributions are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
