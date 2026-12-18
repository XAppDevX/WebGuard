package com.webguard.parental.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.admin.DeviceOwnerManager
import com.webguard.parental.data.BrowserCatalog
import com.webguard.parental.databinding.FragmentAppsBinding

class AppsFragment : Fragment() {

    private var _binding: FragmentAppsBinding? = null
    private val binding get() = _binding!!
    private val prefs get() = WebGuardApp.instance.prefs
    private val doManager by lazy { DeviceOwnerManager(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val isDeviceOwner = doManager.isDeviceOwner()
        binding.layoutDeviceOwnerBrowserBtns.visibility = if (isDeviceOwner) View.VISIBLE else View.GONE

        binding.btnHideAllBrowsers.setOnClickListener {
            val count = doManager.hideAllBrowsers(true)
            prefs.unblockedBrowserPackages = emptySet()
            Toast.makeText(requireContext(), "OS-disabled $count browser apps", Toast.LENGTH_SHORT).show()
            renderLists()
        }

        binding.btnRestoreAllBrowsers.setOnClickListener {
            val count = doManager.hideAllBrowsers(false)
            Toast.makeText(requireContext(), "Restored $count browser apps", Toast.LENGTH_SHORT).show()
            renderLists()
        }

        renderLists()
    }

    private fun renderLists() {
        val inflater = LayoutInflater.from(requireContext())
        val isDeviceOwner = doManager.isDeviceOwner()

        // 1. Detected Browsers
        val browsers = BrowserCatalog.getInstalledBrowsers(requireContext())
        binding.containerBrowsers.removeAllViews()
        if (browsers.isEmpty()) {
            val tv = TextView(requireContext()).apply {
                text = "No standalone browsers detected."
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.wg_text_secondary))
                setPadding(8, 10, 8, 10)
            }
            binding.containerBrowsers.addView(tv)
        } else {
            for (app in browsers) {
                val row = inflater.inflate(R.layout.item_app_toggle, binding.containerBrowsers, false)
                val tvName = row.findViewById<TextView>(R.id.tvAppName)
                val tvPkg = row.findViewById<TextView>(R.id.tvAppPackage)
                val sw = row.findViewById<MaterialSwitch>(R.id.switchAppToggle)

                val osHidden = isDeviceOwner && doManager.isPackageHidden(app.packageName)
                val blocked = app.packageName !in prefs.unblockedBrowserPackages || osHidden

                tvName.text = if (osHidden) "${app.label} (OS Hidden)" else app.label
                tvPkg.text = app.packageName
                sw.isChecked = blocked

                sw.setOnCheckedChangeListener { _, isBlocked ->
                    val unblocked = prefs.unblockedBrowserPackages.toMutableSet()
                    if (isBlocked) {
                        unblocked.remove(app.packageName)
                    } else {
                        unblocked.add(app.packageName)
                    }
                    prefs.unblockedBrowserPackages = unblocked

                    if (isDeviceOwner) {
                        doManager.setPackageHidden(app.packageName, isBlocked)
                        tvName.text = if (isBlocked) "${app.label} (OS Hidden)" else app.label
                    }
                }
                binding.containerBrowsers.addView(row)
            }
        }

        // 2. Non-browser apps (Embedded WebView exception list)
        val otherApps = BrowserCatalog.getUserLaunchableNonBrowserApps(requireContext())
        binding.containerTrustedApps.removeAllViews()
        if (otherApps.isEmpty()) {
            val tv = TextView(requireContext()).apply {
                text = "No other launchable apps found."
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.wg_text_secondary))
                setPadding(8, 10, 8, 10)
            }
            binding.containerTrustedApps.addView(tv)
        } else {
            val trusted = prefs.trustedWebViewApps
            for (app in otherApps) {
                val row = inflater.inflate(R.layout.item_app_toggle, binding.containerTrustedApps, false)
                row.findViewById<TextView>(R.id.tvAppName).text = app.label
                row.findViewById<TextView>(R.id.tvAppPackage).text = app.packageName
                val sw = row.findViewById<MaterialSwitch>(R.id.switchAppToggle)
                sw.isChecked = app.packageName in trusted
                sw.setOnCheckedChangeListener { _, isExempt ->
                    val updated = prefs.trustedWebViewApps.toMutableSet()
                    if (isExempt) updated.add(app.packageName) else updated.remove(app.packageName)
                    prefs.trustedWebViewApps = updated
                }
                binding.containerTrustedApps.addView(row)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
