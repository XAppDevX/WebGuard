package com.webguard.parental.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.accessibility.BrowserGuardAccessibilityService
import com.webguard.parental.admin.DeviceOwnerManager
import com.webguard.parental.admin.WebGuardDeviceAdminReceiver
import com.webguard.parental.databinding.ActivitySetupWizardBinding
import com.webguard.parental.vpn.VpnState
import com.webguard.parental.vpn.WebGuardVpnService

class SetupWizardActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupWizardBinding
    private val prefs get() = WebGuardApp.instance.prefs
    private val doManager by lazy { DeviceOwnerManager(this) }

    private var currentStep = 1
    private var vpnCancelledMessage: String? = null

    private val vpnStateListener: (VpnState, String?) -> Unit = { _, _ ->
        if (!isFinishing && !isDestroyed) {
            renderStep()
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vpnCancelledMessage = null
            prefs.vpnDesiredEnabled = true
            prefs.masterProtectionEnabled = true
            WebGuardVpnService.start(this)
            renderStep()
        } else {
            vpnCancelledMessage =
                "Android VPN permission was canceled or blocked by another Always-on VPN (such as VPN by Google or a Work Profile VPN). Tap the button right below to open Phone VPN Settings and turn off the other VPN, then come back and tap Turn On Website Blocker."
            renderStep()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!WebGuardApp.instance.isParentSessionUnlocked) {
            startActivity(Intent(this, PinActivity::class.java))
            finish()
            return
        }

        binding = ActivitySetupWizardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        currentStep = when {
            !WebGuardVpnService.isRunning -> 1
            !BrowserGuardAccessibilityService.isServiceConnected -> 2
            else -> 3
        }

        binding.btnWatchSetupVideo.setOnClickListener {
            startActivity(Intent(this, VideoGuideActivity::class.java))
        }

        binding.btnWizardBack.setOnClickListener {
            if (currentStep > 1) {
                currentStep--
                renderStep()
            } else {
                finishWizard()
            }
        }

        binding.btnWizardSkip.setOnClickListener {
            if (currentStep < 3) {
                currentStep++
                renderStep()
            } else {
                finishWizard()
            }
        }

        binding.btnWizardNext.setOnClickListener {
            if (currentStep < 3) {
                currentStep++
                renderStep()
            } else {
                finishWizard()
            }
        }

        renderStep()
    }

    override fun onStart() {
        super.onStart()
        WebGuardVpnService.addStateListener(vpnStateListener)
    }

    override fun onStop() {
        super.onStop()
        WebGuardVpnService.removeStateListener(vpnStateListener)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.isAdminPaused()) {
            WebGuardApp.instance.isParentSessionUnlocked = true
        }
        renderStep()
    }

    private fun renderStep() {
        binding.tvWizardStepBadge.text = "STEP $currentStep OF 3"
        binding.wizardProgress.progress = currentStep
        binding.btnWizardBack.text = if (currentStep == 1) "Close" else "Back"

        when (currentStep) {
            1 -> renderStep1WebsiteBlocker()
            2 -> renderStep2BrowserBlocker()
            3 -> renderStep3LockItDown()
        }
    }

    private fun renderStep1WebsiteBlocker() {
        val state = WebGuardVpnService.state
        val errorMsg = WebGuardVpnService.lastError ?: vpnCancelledMessage
        val done = state == VpnState.RUNNING
        val starting = state == VpnState.STARTING

        binding.tvWizardTitle.text = "Turn On Website Blocker"
        binding.tvWizardDescription.text =
            "WebGuard runs on a Zero-Trust policy: ALL websites (Google, YouTube, X/Twitter, TikTok, and every other site) are blocked by default unless you approve them."
        binding.tvWizardInstructions.text =
            "1. Tap the glowing button below.\n" +
                "2. Tap OK on Android's 'Connection request' popup (everything stays 100% on this phone).\n" +
                "3. If another VPN (like Google VPN) is currently active, use the 'Open Phone VPN Settings' button inside the red notice above to turn it off first."

        when {
            done -> {
                setStatusBanner(
                    isSuccess = true,
                    isError = false,
                    text = "✓  All set! Website Blocker is ON (Zero-Trust active)."
                )
                binding.btnStepStatusAction.visibility = View.GONE
            }
            starting -> {
                setStatusBanner(
                    isSuccess = false,
                    isError = false,
                    text = "Starting Website Blocker..."
                )
                binding.btnStepStatusAction.visibility = View.GONE
            }
            !errorMsg.isNullOrBlank() -> {
                setStatusBanner(
                    isSuccess = false,
                    isError = true,
                    text = errorMsg
                )
                // Direct redirect button right inside the VPN-blocked prompt card!
                binding.btnStepStatusAction.visibility = View.VISIBLE
                binding.btnStepStatusAction.text = "Open Phone VPN Settings →"
                binding.btnStepStatusAction.setOnClickListener {
                    openPhoneVpnSettings()
                }
            }
            else -> {
                setStatusBanner(
                    isSuccess = false,
                    isError = false,
                    text = "Step needed: Turn on Website Blocker"
                )
                binding.btnStepStatusAction.visibility = View.GONE
            }
        }

        binding.btnWizardPrimaryAction.text = when {
            done -> "Website Blocker is ON"
            starting -> "Starting..."
            else -> "Turn On Website Blocker"
        }
        binding.btnWizardPrimaryAction.isEnabled = !done && !starting
        binding.btnWizardPrimaryAction.setOnClickListener {
            try {
                val prepareIntent = VpnService.prepare(this)
                if (prepareIntent != null) {
                    prefs.setAdminPauseMinutes(3)
                    vpnPermissionLauncher.launch(prepareIntent)
                } else {
                    vpnCancelledMessage = null
                    prefs.vpnDesiredEnabled = true
                    prefs.masterProtectionEnabled = true
                    WebGuardVpnService.start(this)
                    renderStep()
                }
            } catch (t: Throwable) {
                Toast.makeText(
                    this,
                    "Could not open VPN dialog: ${t.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        binding.btnWizardSecondaryAction.visibility = View.GONE

        binding.tvWizardFootnote.visibility = View.VISIBLE
        binding.tvWizardFootnote.text =
            "You will see a small key icon at the top of the screen while protection is running. That is normal."

        binding.btnWizardNext.text = "Next Step"
        binding.btnWizardNext.isEnabled = done
        binding.btnWizardSkip.visibility = if (done) View.GONE else View.VISIBLE
    }

    private fun renderStep2BrowserBlocker() {
        val done = BrowserGuardAccessibilityService.isServiceConnected
        binding.btnStepStatusAction.visibility = View.GONE
        binding.tvWizardTitle.text = "Block Browsers & Hidden Web Views"
        binding.tvWizardDescription.text =
            "Kids often sneak onto websites by tapping links inside games or Settings. This step closes browsers and hidden mini-browsers automatically, and locks Settings behind your PIN."
        binding.tvWizardInstructions.text =
            "1. Tap 'Open Phone Accessibility' below.\n" +
                "2. Find and tap 'WebGuard Parent Controls'.\n" +
                "3. Turn the switch ON, then tap Allow (if Android mentions a Work Profile, tap OK/Allow).\n\n" +
                "If WebGuard is grayed out ('Restricted setting'):\n" +
                "• Tap 'Unlock Restricted Setting' below first\n" +
                "• Tap the 3 dots (⋮) in the top-right corner\n" +
                "• Tap 'Allow restricted settings', then come back here."

        setStatusBanner(
            isSuccess = done,
            isError = false,
            text = if (done) {
                "✓  All set! Browser & Hidden Web Blocker is ON."
            } else {
                "Step needed: Turn on WebGuard in Accessibility"
            }
        )

        binding.btnWizardPrimaryAction.text = if (done) "Browser Blocker is ON" else "Open Phone Accessibility"
        binding.btnWizardPrimaryAction.isEnabled = !done
        binding.btnWizardPrimaryAction.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnWizardSecondaryAction.visibility = if (done) View.GONE else View.VISIBLE
        binding.btnWizardSecondaryAction.text = "Unlock Restricted Setting (If Grayed Out)"
        binding.btnWizardSecondaryAction.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        binding.tvWizardFootnote.visibility = View.GONE
        binding.btnWizardNext.text = "Next Step"
        binding.btnWizardNext.isEnabled = done
        binding.btnWizardSkip.visibility = if (done) View.GONE else View.VISIBLE
    }

    private fun renderStep3LockItDown() {
        val adminOn = doManager.isDeviceAdmin()
        binding.btnStepStatusAction.visibility = View.GONE
        binding.tvWizardTitle.text = "Lock It Down (Recommended)"
        binding.tvWizardDescription.text =
            "Two quick extra switches so your child cannot uninstall WebGuard or turn off protection after a phone restart."
        binding.tvWizardInstructions.text =
            "1. Tap 'Prevent App Uninstall' below → tap Activate.\n" +
                "2. Tap 'Keep Blocker Always On' below → tap the gear icon next to WebGuard → turn ON 'Always-on VPN' and 'Block connections without VPN'."

        setStatusBanner(
            isSuccess = adminOn,
            isError = false,
            text = if (adminOn) {
                "✓  Uninstall protection is ON! You're ready to finish."
            } else {
                "Optional on a test phone — strongly recommended on a child's phone"
            }
        )

        binding.btnWizardPrimaryAction.text = if (adminOn) "Uninstall Protection is ON" else "Prevent App Uninstall"
        binding.btnWizardPrimaryAction.isEnabled = !adminOn
        binding.btnWizardPrimaryAction.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(
                    DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                    WebGuardDeviceAdminReceiver.getComponentName(this@SetupWizardActivity)
                )
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Stops your child from uninstalling WebGuard without your Parent PIN."
                )
            }
            startActivity(intent)
        }

        binding.btnWizardSecondaryAction.visibility = View.VISIBLE
        binding.btnWizardSecondaryAction.text = "Keep Blocker Always On (Phone VPN Settings)"
        binding.btnWizardSecondaryAction.setOnClickListener {
            openPhoneVpnSettings()
        }

        binding.tvWizardFootnote.visibility = View.VISIBLE
        binding.tvWizardFootnote.text =
            "You can undo everything anytime with the 'Revert All Changes' button in WebGuard."

        binding.btnWizardNext.text = "Finish Setup"
        binding.btnWizardNext.isEnabled = true
        binding.btnWizardSkip.visibility = View.GONE
    }

    private fun openPhoneVpnSettings() {
        prefs.setAdminPauseMinutes(5)
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun setStatusBanner(isSuccess: Boolean, isError: Boolean, text: String) {
        when {
            isSuccess -> {
                binding.cardStepStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.wg_primary_container))
                binding.cardStepStatus.strokeColor = ContextCompat.getColor(this, R.color.wg_outline_accent)
                binding.tvStepStatus.setTextColor(ContextCompat.getColor(this, R.color.wg_on_primary_container))
            }
            isError -> {
                binding.cardStepStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.wg_danger_container))
                binding.cardStepStatus.strokeColor = ContextCompat.getColor(this, R.color.wg_danger)
                binding.tvStepStatus.setTextColor(ContextCompat.getColor(this, R.color.wg_danger))
            }
            else -> {
                binding.cardStepStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.wg_warning_container))
                binding.cardStepStatus.strokeColor = ContextCompat.getColor(this, R.color.wg_warning)
                binding.tvStepStatus.setTextColor(ContextCompat.getColor(this, R.color.wg_warning))
            }
        }
        binding.tvStepStatus.text = text
    }

    private fun finishWizard() {
        prefs.setupWizardCompleted = true
        prefs.clearAdminPause()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
        finish()
    }
}
