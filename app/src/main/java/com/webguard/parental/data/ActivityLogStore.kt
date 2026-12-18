package com.webguard.parental.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class LogEntry(
    val timestampMs: Long,
    val type: String, // "DOMAIN", "BROWSER", "WEBVIEW", "TAMPER"
    val target: String,
    val reason: String
)

object ActivityLogStore {

    private const val PREFS_NAME = "webguard_activity_logs"
    private const val KEY_LOGS = "logs_json"
    private const val MAX_ENTRIES = 200

    private val lock = Any()
    private var lastKey: String = ""
    private var lastTimeMs: Long = 0L

    fun record(context: Context, type: String, target: String, reason: String) {
        val now = System.currentTimeMillis()
        val dedupeKey = "$type|$target"
        synchronized(lock) {
            // Avoid spamming identical consecutive entries within 2 seconds
            if (dedupeKey == lastKey && now - lastTimeMs < 2000L) {
                return
            }
            lastKey = dedupeKey
            lastTimeMs = now

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = loadInternal(prefs)
            val updated = mutableListOf<LogEntry>()
            updated.add(LogEntry(now, type, target, reason))
            updated.addAll(existing.take(MAX_ENTRIES - 1))

            val arr = JSONArray()
            for (e in updated) {
                val obj = JSONObject()
                obj.put("t", e.timestampMs)
                obj.put("k", e.type)
                obj.put("g", e.target)
                obj.put("r", e.reason)
                arr.put(obj)
            }
            prefs.edit().putString(KEY_LOGS, arr.toString()).apply()
        }
    }

    fun getEntries(context: Context): List<LogEntry> {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return loadInternal(prefs)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LOGS)
                .apply()
        }
    }

    private fun loadInternal(prefs: android.content.SharedPreferences): List<LogEntry> {
        val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<LogEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    LogEntry(
                        timestampMs = o.optLong("t", 0L),
                        type = o.optString("k", "DOMAIN"),
                        target = o.optString("g", ""),
                        reason = o.optString("r", "")
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }
}
