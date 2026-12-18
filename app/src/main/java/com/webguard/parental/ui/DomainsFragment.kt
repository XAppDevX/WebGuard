package com.webguard.parental.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.webguard.parental.R
import com.webguard.parental.WebGuardApp
import com.webguard.parental.data.DomainFilterEngine
import com.webguard.parental.databinding.FragmentDomainsBinding

class DomainsFragment : Fragment() {

    private var _binding: FragmentDomainsBinding? = null
    private val binding get() = _binding!!
    private val prefs get() = WebGuardApp.instance.prefs

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDomainsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.switchBlockAllWeb.isChecked = prefs.blockAllWebMode
        binding.switchEssentialAndroid.isChecked = prefs.allowEssentialAndroid

        binding.switchBlockAllWeb.setOnCheckedChangeListener { _, checked ->
            prefs.blockAllWebMode = checked
            updateModeUi()
        }
        binding.switchEssentialAndroid.setOnCheckedChangeListener { _, checked ->
            prefs.allowEssentialAndroid = checked
            if (com.webguard.parental.vpn.WebGuardVpnService.isRunning) {
                com.webguard.parental.vpn.WebGuardVpnService.restart(requireContext())
            }
        }

        binding.btnBlockAllPopular.setOnClickListener {
            if (prefs.blockAllWebMode) {
                prefs.authorizedPopularSiteIds = emptySet()
                Toast.makeText(requireContext(), "All popular sites are now blocked", Toast.LENGTH_SHORT).show()
            } else {
                prefs.blockedPopularSiteIds = DomainFilterEngine.POPULAR_SITES.map { it.id }.toSet()
                Toast.makeText(requireContext(), "All popular sites are now blocked", Toast.LENGTH_SHORT).show()
            }
            renderPopularSites()
        }

        binding.btnAddAllowedDomain.setOnClickListener {
            val raw = binding.etAddAllowedDomain.text?.toString().orEmpty()
            val added = prefs.addAllowedDomain(raw)
            if (added != null) {
                binding.etAddAllowedDomain.setText("")
                renderAllowedList()
                Toast.makeText(requireContext(), "Approved $added", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), "Enter a website like school.edu", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnAddBlockedDomain.setOnClickListener {
            val raw = binding.etAddBlockedDomain.text?.toString().orEmpty()
            val added = prefs.addCustomBlockedDomain(raw)
            if (added != null) {
                binding.etAddBlockedDomain.setText("")
                renderCustomBlockedList()
                Toast.makeText(requireContext(), "Blocked $added", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), "Enter a website like netflix.com", Toast.LENGTH_SHORT).show()
            }
        }

        updateModeUi()
        renderAllowedList()
        renderCustomBlockedList()
    }

    private fun updateModeUi() {
        val zeroTrust = prefs.blockAllWebMode
        binding.tvZeroTrustExplain.text = if (zeroTrust) {
            "Every website on the internet (Google, YouTube, X/Twitter, TikTok, and all other sites) is BLOCKED unless you approve it below."
        } else {
            "Zero-Trust is OFF. Websites load normally except the ones you choose to block below."
        }
        binding.tvPopularHint.text = if (zeroTrust) {
            "Zero-Trust is ON: all sites below are BLOCKED. Turn a switch ON only if you want to ALLOW that site."
        } else {
            "Zero-Trust is OFF: green switch = Blocked, gray switch = Allowed."
        }
        binding.sectionCustomBlocklist.visibility = if (zeroTrust) View.GONE else View.VISIBLE
        renderPopularSites()
    }

    private fun renderPopularSites() {
        val inflater = LayoutInflater.from(requireContext())
        val zeroTrust = prefs.blockAllWebMode
        binding.containerPopularSites.removeAllViews()

        for (site in DomainFilterEngine.POPULAR_SITES) {
            // In Zero-Trust mode, hide the anti-bypass proxy toggle (always blocked automatically)
            if (zeroTrust && site.id == DomainFilterEngine.SITE_DOH_PROXIES) continue

            val row = inflater.inflate(R.layout.item_app_toggle, binding.containerPopularSites, false)
            val tvName = row.findViewById<TextView>(R.id.tvAppName)
            val tvSub = row.findViewById<TextView>(R.id.tvAppPackage)
            val sw = row.findViewById<MaterialSwitch>(R.id.switchAppToggle)

            if (zeroTrust) {
                val allowed = prefs.isPopularSiteAuthorized(site.id)
                tvName.text = site.displayName
                tvSub.text = if (allowed) "Allowed — ${site.subtitle}" else "Blocked — ${site.subtitle}"
                sw.isChecked = allowed
                sw.setOnCheckedChangeListener { _, isAllowed ->
                    prefs.setPopularSiteAuthorized(site.id, isAllowed)
                    tvSub.text = if (isAllowed) "Allowed — ${site.subtitle}" else "Blocked — ${site.subtitle}"
                }
            } else {
                val blocked = prefs.isPopularSiteBlocked(site.id)
                tvName.text = site.displayName
                tvSub.text = if (blocked) "Blocked — ${site.subtitle}" else "Allowed — ${site.subtitle}"
                sw.isChecked = blocked
                sw.setOnCheckedChangeListener { _, isBlocked ->
                    prefs.setPopularSiteBlocked(site.id, isBlocked)
                    tvSub.text = if (isBlocked) "Blocked — ${site.subtitle}" else "Allowed — ${site.subtitle}"
                }
            }
            binding.containerPopularSites.addView(row)
        }
    }

    private fun renderAllowedList() {
        val domains = prefs.allowedDomains.sorted()
        binding.containerAllowedDomains.removeAllViews()
        if (domains.isEmpty()) {
            val tv = TextView(requireContext()).apply {
                text = "No approved websites yet — everything on the web is currently blocked."
                textSize = 13f
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.wg_text_secondary))
                setPadding(4, 6, 4, 6)
            }
            binding.containerAllowedDomains.addView(tv)
            return
        }
        val inflater = LayoutInflater.from(requireContext())
        for (domain in domains) {
            val row = inflater.inflate(R.layout.item_domain, binding.containerAllowedDomains, false)
            val tvName = row.findViewById<TextView>(R.id.tvDomainName)
            val tvSub = row.findViewById<TextView>(R.id.tvDomainSub)
            val sw = row.findViewById<MaterialSwitch>(R.id.switchDomainEnabled)
            val btnDel = row.findViewById<ImageButton>(R.id.btnRemoveDomain)

            val enabled = prefs.isAllowedDomainEnabled(domain)
            tvName.text = domain
            tvSub.text = if (enabled) "Approved (allowed)" else "Paused (currently blocked)"
            sw.visibility = View.VISIBLE
            sw.isChecked = enabled
            sw.setOnCheckedChangeListener { _, isChecked ->
                prefs.setAllowedDomainEnabled(domain, isChecked)
                tvSub.text = if (isChecked) "Approved (allowed)" else "Paused (currently blocked)"
            }
            btnDel.setOnClickListener {
                prefs.removeAllowedDomain(domain)
                renderAllowedList()
            }
            binding.containerAllowedDomains.addView(row)
        }
    }

    private fun renderCustomBlockedList() {
        val domains = prefs.customBlockedDomains.sorted()
        binding.containerCustomBlocked.removeAllViews()
        if (domains.isEmpty()) {
            val tv = TextView(requireContext()).apply {
                text = "No custom blocked websites added yet."
                textSize = 13f
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.wg_text_secondary))
                setPadding(4, 6, 4, 6)
            }
            binding.containerCustomBlocked.addView(tv)
            return
        }
        val inflater = LayoutInflater.from(requireContext())
        for (domain in domains) {
            val row = inflater.inflate(R.layout.item_domain, binding.containerCustomBlocked, false)
            val tvName = row.findViewById<TextView>(R.id.tvDomainName)
            val tvSub = row.findViewById<TextView>(R.id.tvDomainSub)
            val sw = row.findViewById<MaterialSwitch>(R.id.switchDomainEnabled)
            val btnDel = row.findViewById<ImageButton>(R.id.btnRemoveDomain)

            val enabled = prefs.isCustomDomainEnabled(domain)
            tvName.text = domain
            tvSub.text = if (enabled) "Blocked" else "Allowed (paused)"
            sw.visibility = View.VISIBLE
            sw.isChecked = enabled
            sw.setOnCheckedChangeListener { _, isChecked ->
                prefs.setCustomDomainEnabled(domain, isChecked)
                tvSub.text = if (isChecked) "Blocked" else "Allowed (paused)"
            }
            btnDel.setOnClickListener {
                prefs.removeCustomBlockedDomain(domain)
                renderCustomBlockedList()
            }
            binding.containerCustomBlocked.addView(row)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
