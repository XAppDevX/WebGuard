package com.webguard.parental.ui

import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.admin.DeviceOwnerManager
import com.webguard.parental.admin.WebGuardDeviceAdminReceiver
import com.webguard.parental.databinding.FragmentSecurityBinding
import com.webguard.parental.update.GitHubUpdater
import com.webguard.parental.update.ReleaseInfo
import com.webguard.parental.update.UpdateCheckResult
import java.io.File

class SecurityFragment : Fragment() {

    private var _binding: FragmentSecurityBinding? = null
    private val binding get() = _binding!!
    private val prefs get() = WebGuardApp.instance.prefs
    private val doManager by lazy { DeviceOwnerManager(requireContext()) }
    private var advancedExpanded = false
    private var checkingForUpdate = false
    private var pendingInstallApk: File? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSecurityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val versionName = GitHubUpdater.getInstalledVersionName(requireContext())
        binding.tvAppVersion.text = "Version v$versionName"

        binding.btnCheckUpdates.setOnClickListener {
            if (!checkingForUpdate) {
                startUpdateCheck()
            }
        }

        binding.cardIconDragon.setOnClickListener {
            if (AppIconManager.setAppIcon(requireContext(), AppIconManager.ICON_DRAGON)) {
                updateIconPickerUi()
                Toast.makeText(
                    requireContext(),
                    "App icon set to Dragon (home screen updates shortly)",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.cardIconAxolotl.setOnClickListener {
            if (AppIconManager.setAppIcon(requireContext(), AppIconManager.ICON_AXOLOTL)) {
                updateIconPickerUi()
                Toast.makeText(
                    requireContext(),
                    "App icon set to Axolotl (home screen updates shortly)",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.btnRunGuidedSetup.setOnClickListener {
            startActivity(Intent(requireContext(), SetupWizardActivity::class.java))
        }

        binding.btnWatchSetupVideoSettings.setOnClickListener {
            startActivity(Intent(requireContext(), VideoGuideActivity::class.java))
        }

        binding.btnChangePin.setOnClickListener {
            val intent = Intent(requireContext(), PinActivity::class.java).apply {
                putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_CHANGE_PIN)
            }
            startActivity(intent)
        }

        binding.btnOpenVpnSettings.setOnClickListener {
            prefs.setAdminPauseMinutes(3)
            Toast.makeText(
                requireContext(),
                "Tap the gear next to WebGuard → turn ON 'Always-on VPN'",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }

        binding.btnEnableDeviceAdmin.setOnClickListener {
            if (doManager.isDeviceAdmin()) {
                Toast.makeText(requireContext(), "Uninstall protection is already ON", Toast.LENGTH_SHORT).show()
            } else {
                prefs.setAdminPauseMinutes(3)
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(
                        DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                        WebGuardDeviceAdminReceiver.getComponentName(requireContext())
                    )
                    putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Stops your child from uninstalling WebGuard without your Parent PIN."
                    )
                }
                startActivity(intent)
            }
        }

        binding.btnToggleAdvanced.setOnClickListener {
            advancedExpanded = !advancedExpanded
            updateAdvancedVisibility()
        }

        binding.btnRevertAllChanges.setOnClickListener {
            RevertHelper.confirmAndRevertAll(requireContext()) {
                Toast.makeText(
                    requireContext(),
                    "All WebGuard changes have been reverted.",
                    Toast.LENGTH_LONG
                ).show()
                refreshUi()
            }
        }

        binding.tvAdbCommand.text = doManager.getAdbCommand()
        binding.btnCopyAdb.setOnClickListener {
            val cb = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("WebGuard ADB", doManager.getAdbCommand()))
            Toast.makeText(requireContext(), "Command copied", Toast.LENGTH_SHORT).show()
        }

        binding.btnReleaseDeviceOwner.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Remove Extra Computer Lock?")
                .setMessage("This will restore any hidden browsers and remove the extra system lock from WebGuard.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove") { _, _ ->
                    val ok = doManager.clearDeviceOwner()
                    Toast.makeText(
                        requireContext(),
                        if (ok) "Extra lock removed cleanly" else "Could not remove extra lock",
                        Toast.LENGTH_LONG
                    ).show()
                    refreshUi()
                }
                .show()
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        // If parent just granted "Install unknown apps" permission, resume installing pending APK
        val pending = pendingInstallApk
        if (pending != null && pending.exists() && GitHubUpdater.canInstallPackages(requireContext())) {
            pendingInstallApk = null
            GitHubUpdater.launchApkInstaller(requireContext(), pending)
        }
    }

    private fun startUpdateCheck() {
        checkingForUpdate = true
        binding.tvUpdateBtnLabel.text = "Checking..."
        binding.btnCheckUpdates.isEnabled = false

        GitHubUpdater.checkForUpdate(requireContext()) { result ->
            if (_binding == null || !isAdded) return@checkForUpdate
            checkingForUpdate = false
            binding.tvUpdateBtnLabel.text = "Update"
            binding.btnCheckUpdates.isEnabled = true

            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val notes = if (result.release.releaseNotes.isNotBlank()) {
                        "\n\nWhat's new:\n${result.release.releaseNotes.take(400)}"
                    } else {
                        ""
                    }
                    AlertDialog.Builder(requireContext())
                        .setTitle("Update Available (${result.release.displayVersion})")
                        .setMessage(
                            "A newer version of WebGuard is ready on GitHub.\n" +
                                "Installed: v${result.currentVersion}\n" +
                                "Latest: ${result.release.displayVersion}$notes"
                        )
                        .setNegativeButton("Later", null)
                        .setPositiveButton("Download & Install") { _, _ ->
                            downloadAndInstall(result.release)
                        }
                        .show()
                }
                is UpdateCheckResult.UpToDate -> {
                    val builder = AlertDialog.Builder(requireContext())
                        .setTitle("You're Up to Date!")
                        .setMessage("WebGuard v${result.currentVersion} is already the latest version.")
                        .setPositiveButton("OK", null)
                    val latest = result.latestRelease
                    if (latest != null) {
                        builder.setNeutralButton("Reinstall ${latest.displayVersion}") { _, _ ->
                            downloadAndInstall(latest)
                        }
                    }
                    builder.show()
                }
                is UpdateCheckResult.Error -> {
                    AlertDialog.Builder(requireContext())
                        .setTitle("Update Check Failed")
                        .setMessage(result.message)
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun downloadAndInstall(release: ReleaseInfo) {
        val progressDialog = AlertDialog.Builder(requireContext())
            .setTitle("Downloading ${release.displayVersion}")
            .setMessage("Starting download from GitHub...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        GitHubUpdater.downloadApk(
            context = requireContext(),
            release = release,
            onProgress = { pct ->
                if (progressDialog.isShowing) {
                    progressDialog.setMessage("Downloading update... $pct%")
                }
            },
            onComplete = { apkFile, error ->
                if (progressDialog.isShowing) progressDialog.dismiss()
                if (!isAdded) return@downloadApk

                if (error != null || apkFile == null) {
                    AlertDialog.Builder(requireContext())
                        .setTitle("Download Failed")
                        .setMessage(error ?: "Could not download the update APK.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@downloadApk
                }

                if (!GitHubUpdater.canInstallPackages(requireContext())) {
                    pendingInstallApk = apkFile
                    AlertDialog.Builder(requireContext())
                        .setTitle("Allow App Updates")
                        .setMessage(
                            "Android needs one quick permission so WebGuard can install updates for itself.\n\n" +
                                "Tap 'Open Settings' → turn ON 'Allow from this source' → press Back, and the update will install automatically."
                        )
                        .setNegativeButton("Cancel") { _, _ -> pendingInstallApk = null }
                        .setPositiveButton("Open Settings") { _, _ ->
                            GitHubUpdater.openInstallUnknownAppsSettings(requireContext())
                        }
                        .show()
                } else {
                    GitHubUpdater.launchApkInstaller(requireContext(), apkFile)
                }
            }
        )
    }

    private fun updateAdvancedVisibility() {
        binding.cardAdvancedDeviceOwner.visibility = if (advancedExpanded) View.VISIBLE else View.GONE
        binding.btnToggleAdvanced.text = if (advancedExpanded) {
            "Hide Advanced Computer Lock ▴"
        } else {
            "Show Advanced Computer Lock (Optional) ▾"
        }
    }

    private fun updateIconPickerUi() {
        val ctx = requireContext()
        val isAxolotl = AppIconManager.getSelectedIcon() == AppIconManager.ICON_AXOLOTL
        val density = resources.displayMetrics.density
        val activeStroke = (2 * density).toInt()
        val inactiveStroke = (1 * density).toInt()

        val activeColor = ContextCompat.getColor(ctx, R.color.wg_primary)
        val inactiveBorder = ContextCompat.getColor(ctx, R.color.wg_outline)
        val inactiveText = ContextCompat.getColor(ctx, R.color.wg_text_secondary)

        binding.cardIconDragon.strokeColor = if (!isAxolotl) activeColor else inactiveBorder
        binding.cardIconDragon.strokeWidth = if (!isAxolotl) activeStroke else inactiveStroke
        binding.tvIconDragonLabel.text = if (!isAxolotl) "✓ Dragon" else "Dragon"
        binding.tvIconDragonLabel.setTextColor(if (!isAxolotl) activeColor else inactiveText)

        binding.cardIconAxolotl.strokeColor = if (isAxolotl) activeColor else inactiveBorder
        binding.cardIconAxolotl.strokeWidth = if (isAxolotl) activeStroke else inactiveStroke
        binding.tvIconAxolotlLabel.text = if (isAxolotl) "✓ Axolotl" else "Axolotl"
        binding.tvIconAxolotlLabel.setTextColor(if (isAxolotl) activeColor else inactiveText)
    }

    private fun refreshUi() {
        updateIconPickerUi()
        val isAdmin = doManager.isDeviceAdmin()
        val isOwner = doManager.isDeviceOwner()

        if (isOwner) {
            advancedExpanded = true
        }
        updateAdvancedVisibility()

        binding.tvDeviceAdminStatus.text = if (isAdmin) {
            "✓ Uninstall protection is ON"
        } else {
            "Not turned on yet (recommended so your child cannot delete WebGuard)"
        }
        binding.btnEnableDeviceAdmin.isEnabled = !isAdmin

        if (isOwner) {
            binding.tvDeviceOwnerStatus.text = "Extra System Lock: ACTIVE"
            binding.tvDeviceOwnerStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.wg_primary))
            binding.layoutDeviceOwnerSetup.visibility = View.GONE
            binding.layoutDeviceOwnerControls.visibility = View.VISIBLE

            binding.switchDoLockVpn.setOnCheckedChangeListener(null)
            binding.switchDoBlockUninstall.setOnCheckedChangeListener(null)
            binding.switchDoHardLocks.setOnCheckedChangeListener(null)

            binding.switchDoLockVpn.isChecked = doManager.isAlwaysOnVpnLocked()
            binding.switchDoBlockUninstall.isChecked = doManager.isUninstallBlocked()
            binding.switchDoHardLocks.isChecked = doManager.areHardLockRestrictionsActive()

            binding.switchDoLockVpn.setOnCheckedChangeListener { _, checked ->
                val ok = doManager.setAlwaysOnVpnLocked(checked)
                if (!ok) {
                    Toast.makeText(requireContext(), "Turn on the Website Blocker on the Home tab first", Toast.LENGTH_SHORT).show()
                    binding.switchDoLockVpn.isChecked = doManager.isAlwaysOnVpnLocked()
                }
            }

            binding.switchDoBlockUninstall.setOnCheckedChangeListener { _, checked ->
                doManager.setUninstallBlocked(checked)
            }

            binding.switchDoHardLocks.setOnCheckedChangeListener { _, checked ->
                doManager.setHardLockRestrictions(checked)
            }
        } else {
            binding.tvDeviceOwnerStatus.text = "Extra System Lock: Off (Standard Protection Active)"
            binding.tvDeviceOwnerStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.wg_text_secondary))
            binding.layoutDeviceOwnerSetup.visibility = View.VISIBLE
            binding.layoutDeviceOwnerControls.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
