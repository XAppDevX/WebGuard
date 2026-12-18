package com.webguard.parental.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.webguard.parental.R
import com.webguard.parental.data.ActivityLogStore
import com.webguard.parental.data.LogEntry
import com.webguard.parental.databinding.FragmentLogsBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogsFragment : Fragment() {

    private var _binding: FragmentLogsBinding? = null
    private val binding get() = _binding!!
    private val adapter = LogAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLogsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.rvLogs.layoutManager = LinearLayoutManager(requireContext())
        binding.rvLogs.adapter = adapter

        binding.btnRefreshLogs.setOnClickListener { loadLogs() }
        binding.btnClearLogs.setOnClickListener {
            ActivityLogStore.clear(requireContext())
            loadLogs()
        }
        loadLogs()
    }

    override fun onResume() {
        super.onResume()
        loadLogs()
    }

    private fun loadLogs() {
        com.webguard.parental.WebGuardApp.instance.prefs.clearUnseenFailedLogins()
        val entries = ActivityLogStore.getEntries(requireContext())
        adapter.submit(entries)
        binding.tvLogsEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.rvLogs.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class LogAdapter : RecyclerView.Adapter<LogAdapter.Holder>() {
        private val items = mutableListOf<LogEntry>()
        private val fmt = SimpleDateFormat("MMM d, h:mm:ss a", Locale.getDefault())

        fun submit(newItems: List<LogEntry>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_log_entry, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.tvType.text = when (item.type) {
                "AUTH_FAIL" -> "FAILED LOGIN"
                "DOMAIN" -> "WEBSITE BLOCKED"
                "BROWSER" -> "BROWSER CLOSED"
                "WEBVIEW" -> "HIDDEN BROWSER CLOSED"
                "TAMPER" -> "SETTINGS BLOCKED"
                else -> item.type
            }
            holder.tvTime.text = fmt.format(Date(item.timestampMs))
            holder.tvTarget.text = item.target
            holder.tvReason.text = item.reason
        }

        override fun getItemCount(): Int = items.size

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val tvType: TextView = view.findViewById(R.id.tvLogType)
            val tvTime: TextView = view.findViewById(R.id.tvLogTime)
            val tvTarget: TextView = view.findViewById(R.id.tvLogTarget)
            val tvReason: TextView = view.findViewById(R.id.tvLogReason)
        }
    }
}
