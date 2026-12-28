package com.tubebox.tv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class WatchHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("tubebox_history", Context.MODE_PRIVATE)
    private val progressPrefs = context.getSharedPreferences("tubebox_progress", Context.MODE_PRIVATE)

    fun getAll(): List<VideoItem> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<VideoItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    VideoItem(
                        url = obj.getString("url"),
                        title = obj.getString("title"),
                        uploader = obj.optString("uploader", ""),
                        thumbnailUrl = obj.optString("thumbnailUrl", ""),
                        durationSeconds = obj.optLong("durationSeconds", 0L),
                        viewCount = obj.optLong("viewCount", -1L),
                        isLive = obj.optBoolean("isLive", false),
                        uploaderUrl = obj.optString("uploaderUrl", "")
                    )
                )
            }
            list
        }.getOrElse { emptyList() }
    }

    fun record(item: VideoItem) {
        val current = getAll().filterNot { it.url == item.url }.toMutableList()
        current.add(0, item)
        saveList(current.take(MAX_ITEMS))
    }

    fun remove(url: String) {
        val updated = getAll().filterNot { it.url == url }
        saveList(updated)
        clearPosition(url)
    }

    fun clear() {
        prefs.edit().remove(KEY_ITEMS).apply()
        progressPrefs.edit().clear().apply()
    }

    fun savePosition(url: String, positionMs: Long, durationMs: Long) {
        val key = positionKey(url)
        if (positionMs < MIN_RESUME_MS || (durationMs > 0L && positionMs > (durationMs * 0.94).toLong())) {
            progressPrefs.edit().remove(key).apply()
            return
        }
        // Keep progress store bounded
        if (progressPrefs.all.size >= MAX_PROGRESS_ENTRIES && !progressPrefs.contains(key)) {
            val firstKey = progressPrefs.all.keys.firstOrNull()
            if (firstKey != null) {
                progressPrefs.edit().remove(firstKey).apply()
            }
        }
        progressPrefs.edit().putLong(key, positionMs).apply()
    }

    fun getSavedPosition(url: String): Long {
        val pos = progressPrefs.getLong(positionKey(url), 0L)
        return if (pos >= MIN_RESUME_MS) pos else 0L
    }

    fun clearPosition(url: String) {
        progressPrefs.edit().remove(positionKey(url)).apply()
    }

    private fun positionKey(url: String): String {
        return InnerTubeFallbackExtractor.extractVideoId(url) ?: url
    }

    private fun saveList(items: List<VideoItem>) {
        val arr = JSONArray()
        for (v in items) {
            arr.put(
                JSONObject().apply {
                    put("url", v.url)
                    put("title", v.title)
                    put("uploader", v.uploader)
                    put("thumbnailUrl", v.thumbnailUrl)
                    put("durationSeconds", v.durationSeconds)
                    put("viewCount", v.viewCount)
                    put("isLive", v.isLive)
                    put("uploaderUrl", v.uploaderUrl)
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_ITEMS = "items_v1"
        private const val MAX_ITEMS = 40
        private const val MAX_PROGRESS_ENTRIES = 100
        private const val MIN_RESUME_MS = 10_000L
    }
}
