package com.webguard.parental.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.accessibility.BrowserGuardAccessibilityService
import com.webguard.parental.databinding.FragmentDashboardBinding
import com.webguard.parental.vpn.VpnState
import com.webguard.parental.vpn.WebGuardVpnService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!
    private val prefs get() = WebGuardApp.instance.prefs

    private var localVpnBlockedMsg: String? = null

    private val vpnStateListener: (VpnState, String?) -> Unit = { _, _ ->
        if (_binding != null && isAdded) {
            refreshUi()
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            localVpnBlockedMsg = null
            prefs.vpnDesiredEnabled = true
            prefs.masterProtectionEnabled = true
            WebGuardVpnService.start(requireContext())
            refreshUi()
        } else {
            localVpnBlockedMsg =
                "VPN permission was canceled or blocked by another Always-on VPN (such as VPN by Google or a Work Profile VPN)."
            refreshUi()
            showVpnConflictDialog()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnViewFailedLogins.setOnClickListener {
            prefs.clearUnseenFailedLogins()
            (activity as? MainActivity)?.openActivityTab()
        }

        binding.btnDismissFailedLogins.setOnClickListener {
            prefs.clearUnseenFailedLogins()
            refreshFailedLoginBanner()
        }

        binding.btnLaunchGuidedSetup.setOnClickListener {
            startActivity(Intent(requireContext(), SetupWizardActivity::class.java))
        }

        binding.btnToggleVpn.setOnClickListener {
            if (WebGuardVpnService.isRunning) {
                prefs.vpnDesiredEnabled = false
                WebGuardVpnService.stop(requireContext())
                refreshUi()
            } else {
                startVpnWithPermission()
            }
        }

        binding.btnDashboardOpenVpnSettings.setOnClickListener {
            openPhoneVpnSettings()
        }

        binding.btnOpenAccessibility.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.tvAndroid15Hint.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${requireContext().packageName}")
            }
            startActivity(intent)
        }

        binding.btnResumeNow.setOnClickListener {
            prefs.clearAdminPause()
            refreshUi()
            Toast.makeText(requireContext(), "Child protection is back ON", Toast.LENGTH_SHORT).show()
        }

        binding.btnPause5Min.setOnClickListener {
            prefs.setAdminPauseMinutes(5)
            refreshUi()
            Toast.makeText(
                requireContext(),
                "Protection paused for 5 minutes so you can use Settings",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnLockApp.setOnClickListener {
            (activity as? MainActivity)?.lockAndExit()
        }

        binding.btnRevertAllChanges.setOnClickListener {
            RevertHelper.confirmAndRevertAll(requireContext()) {
                localVpnBlockedMsg = null
                Toast.makeText(
                    requireContext(),
                    "All WebGuard changes have been reverted.",
                    Toast.LENGTH_LONG
                ).show()
                refreshUi()
            }
        }

        bindSwitches()
        refreshUi()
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
        refreshUi()
    }

    private fun showVpnConflictDialog() {
        if (!isAdded) return
        AlertDialog.Builder(requireContext())
            .setTitle("Another VPN is Blocking WebGuard")
            .setMessage(
                "Android blocked or canceled WebGuard's VPN permission — usually because another Always-on VPN (like VPN by Google or a Work Profile VPN) is turned on.\n\n" +
                    "Tap 'Open Phone VPN Settings' below, turn off the other VPN, then come back and tap Turn On."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Phone VPN Settings") { _, _ ->
                openPhoneVpnSettings()
            }
            .show()
    }

    private fun openPhoneVpnSettings() {
        prefs.setAdminPauseMinutes(5)
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun bindSwitches() {
        binding.switchMasterProtection.setOnCheckedChangeListener { _, isChecked ->
            prefs.masterProtectionEnabled = isChecked
            if (isChecked && prefs.vpnDesiredEnabled && !WebGuardVpnService.isRunning) {
                if (VpnService.prepare(requireContext()) == null) {
                    WebGuardVpnService.start(requireContext())
                }
            }
            refreshStatusBanner()
        }

        binding.switchBlockBrowsers.setOnCheckedChangeListener { _, isChecked ->
            prefs.blockStandaloneBrowsers = isChecked
            refreshStatusBanner()
        }

        binding.switchBlockEmbedded.setOnCheckedChangeListener { _, isChecked ->
            prefs.blockEmbeddedBrowsers = isChecked
            refreshStatusBanner()
        }

        binding.switchTamperGuard.setOnCheckedChangeListener { _, isChecked ->
            prefs.tamperProtectionEnabled = isChecked
            refreshStatusBanner()
        }
    }

    private fun startVpnWithPermission() {
        try {
            val prepareIntent = VpnService.prepare(requireContext())
            if (prepareIntent != null) {
                prefs.setAdminPauseMinutes(3)
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                localVpnBlockedMsg = null
                prefs.vpnDesiredEnabled = true
                prefs.masterProtectionEnabled = true
                WebGuardVpnService.start(requireContext())
                refreshUi()
            }
        } catch (t: Throwable) {
            Toast.makeText(requireContext(), "Could not start VPN: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshFailedLoginBanner() {
        val count = prefs.getUnseenFailedLogins()
        if (count > 0) {
            binding.cardFailedLoginAlert.visibility = View.VISIBLE
            binding.tvFailedLoginTitle.text = if (count == 1) {
                "⚠ 1 Failed Login Attempt Detected"
            } else {
                "⚠ $count Failed Login Attempts Detected"
            }
            val lastMs = prefs.getLastFailedLoginTimeMs()
            val timeStr = if (lastMs > 0L) {
                SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(lastMs))
            } else {
                "recently"
            }
            binding.tvFailedLoginDetail.text =
                "Someone entered the wrong Parent PIN (last attempt: $timeStr). Check the Activity tab for details."
        } else {
            binding.cardFailedLoginAlert.visibility = View.GONE
        }
    }

    private fun refreshUi() {
        refreshFailedLoginBanner()

        val vpnState = WebGuardVpnService.state
        val vpnOn = vpnState == VpnState.RUNNING
        val vpnStarting = vpnState == VpnState.STARTING
        val vpnError = WebGuardVpnService.lastError ?: localVpnBlockedMsg
        val a11yOn = BrowserGuardAccessibilityService.isServiceConnected

        binding.tvVpnStatus.text = when {
            vpnOn -> "ON — Zero-Trust website blocking is active across the whole phone"
            vpnStarting -> "Starting Website Blocker..."
            !vpnError.isNullOrBlank() -> vpnError
            else -> "OFF — tap Turn On to block all unapproved websites"
        }
        binding.tvVpnStatus.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                if (!vpnOn && !vpnError.isNullOrBlank()) R.color.wg_danger else R.color.wg_text_secondary
            )
        )
        binding.btnDashboardOpenVpnSettings.visibility =
            if (!vpnOn && !vpnError.isNullOrBlank()) View.VISIBLE else View.GONE

        binding.btnToggleVpn.text = when {
            vpnOn -> "Turn Off"
            vpnStarting -> "..."
            else -> "Turn On"
        }
        binding.btnToggleVpn.isEnabled = !vpnStarting

        binding.tvAccessibilityStatus.text = if (a11yOn) {
            "ON — closing browsers, hidden in-app web views & locking Settings"
        } else {
            "OFF — tap Turn On so hidden in-app browsers get closed"
        }
        binding.btnOpenAccessibility.text = if (a11yOn) "Settings" else "Turn On"
        binding.tvAndroid15Hint.visibility = if (a11yOn) View.GONE else View.VISIBLE

        binding.switchMasterProtection.isChecked = prefs.masterProtectionEnabled
        binding.switchBlockBrowsers.isChecked = prefs.blockStandaloneBrowsers
        binding.switchBlockEmbedded.isChecked = prefs.blockEmbeddedBrowsers
        binding.switchTamperGuard.isChecked = prefs.tamperProtectionEnabled

        refreshStatusBanner()
    }

    private fun refreshStatusBanner() {
        val vpnOn = WebGuardVpnService.isRunning
        val a11yOn = BrowserGuardAccessibilityService.isServiceConnected
        val masterOn = prefs.masterProtectionEnabled
        val paused = prefs.isAdminPaused()

        if (paused) {
            val mins = ((prefs.getAdminPauseRemainingMs() + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            binding.layoutAdminPauseBanner.visibility = View.VISIBLE
            binding.tvAdminPauseStatus.text = "Parent pause active (~${mins}m left)"
        } else {
            binding.layoutAdminPauseBanner.visibility = View.GONE
        }

        val ctx = requireContext()
        when {
            !masterOn || paused -> {
                binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.wg_warning_container))
                binding.cardStatus.strokeColor = ContextCompat.getColor(ctx, R.color.wg_warning)
                binding.tvStatusHeadline.setTextColor(ContextCompat.getColor(ctx, R.color.wg_warning))
                binding.tvStatusSummary.setTextColor(ContextCompat.getColor(ctx, R.color.wg_text_primary))
                binding.btnLaunchGuidedSetup.visibility = if (!vpnOn || !a11yOn) View.VISIBLE else View.GONE
                binding.tvStatusHeadline.text = if (paused) "Paused for Parent Use" else "Protection is Turned Off"
                binding.tvStatusSummary.text = if (paused) {
                    "Tap 'Turn Back ON' before handing the phone back to your child."
                } else {
                    "Turn 'All Protection ON' below or run Guided Setup to start blocking."
                }
            }
            vpnOn && a11yOn -> {
                binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.wg_primary_container))
                binding.cardStatus.strokeColor = ContextCompat.getColor(ctx, R.color.wg_outline_accent)
                binding.tvStatusHeadline.setTextColor(ContextCompat.getColor(ctx, R.color.wg_primary))
                binding.tvStatusSummary.setTextColor(ContextCompat.getColor(ctx, R.color.wg_on_primary_container))
                binding.btnLaunchGuidedSetup.visibility = View.GONE
                binding.tvStatusHeadline.text = "Child Protection is ON"
                val approvedCount = (prefs.allowedDomains - prefs.pausedAllowedDomains).size +
                    prefs.authorizedPopularSiteIds.size
                binding.tvStatusSummary.text = if (prefs.blockAllWebMode) {
                    "Zero-Trust Policy active: ALL websites blocked ($approvedCount approved). Safe to hand back to your child."
                } else {
                    "Blocking your selected websites, browsers, and hidden in-app browsers. Safe to hand back to your child."
                }
            }
            else -> {
                binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.wg_warning_container))
                binding.cardStatus.strokeColor = ContextCompat.getColor(ctx, R.color.wg_warning)
                binding.tvStatusHeadline.setTextColor(ContextCompat.getColor(ctx, R.color.wg_warning))
                binding.tvStatusSummary.setTextColor(ContextCompat.getColor(ctx, R.color.wg_text_primary))
                binding.btnLaunchGuidedSetup.visibility = View.VISIBLE
                val remaining = (if (!vpnOn) 1 else 0) + (if (!a11yOn) 1 else 0)
                binding.tvStatusHeadline.text = "Setup Almost Done ($remaining Step${if (remaining > 1) "s" else ""} Left)"
                binding.tvStatusSummary.text = "Tap the button below and WebGuard will walk you through the remaining setup."
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
