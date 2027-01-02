package com.tubebox.tv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class UserPreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences("tubebox_prefs", Context.MODE_PRIVATE)

    fun isAutoplayEnabled(): Boolean = prefs.getBoolean(KEY_AUTOPLAY, true)

    fun setAutoplayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOPLAY, enabled).apply()
    }

    fun isKidsModeEnabled(): Boolean = prefs.getBoolean(KEY_KIDS_MODE, false)

    fun setKidsModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KIDS_MODE, enabled).apply()
    }

    fun getKidsPin(): String = prefs.getString(KEY_KIDS_PIN, "1234") ?: "1234"

    fun setKidsPin(pin: String) {
        val clean = pin.filter { it.isDigit() }.take(4).ifBlank { "1234" }
        prefs.edit().putString(KEY_KIDS_PIN, clean).apply()
    }

    fun getSearchHistory(): List<String> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getString(i) }.filter { it.isNotBlank() }
        }.getOrElse { emptyList() }
    }

    fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        val list = getSearchHistory().filterNot { it.equals(clean, ignoreCase = true) }.toMutableList()
        list.add(0, clean)
        val arr = JSONArray()
        list.take(MAX_SEARCH_HISTORY).forEach { arr.put(it) }
        prefs.edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
    }

    fun clearSearchHistory() {
        prefs.edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    fun getFavoriteChannels(): List<FavoriteChannel> {
        val raw = prefs.getString(KEY_FAVORITE_CHANNELS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<FavoriteChannel>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name")
                val url = obj.optString("url")
                if (name.isNotBlank()) {
                    list.add(
                        FavoriteChannel(
                            id = obj.optString("id", channelKey(url, name)),
                            name = name,
                            url = url
                        )
                    )
                }
            }
            list
        }.getOrElse { emptyList() }
    }

    fun isFavoriteChannel(url: String, name: String): Boolean {
        val key = channelKey(url, name)
        return getFavoriteChannels().any { it.id == key || (name.isNotBlank() && it.name.equals(name, ignoreCase = true)) }
    }

    /** Toggles favorite status and returns true if channel is now followed. */
    fun toggleFavoriteChannel(url: String, name: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return false
        val key = channelKey(url, cleanName)
        val current = getFavoriteChannels().toMutableList()
        val existingIdx = current.indexOfFirst {
            it.id == key || it.name.equals(cleanName, ignoreCase = true)
        }
        return if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            saveFavorites(current)
            false
        } else {
            current.add(0, FavoriteChannel(id = key, name = cleanName, url = url))
            saveFavorites(current.take(MAX_FAVORITE_CHANNELS))
            true
        }
    }

    private fun saveFavorites(list: List<FavoriteChannel>) {
        val arr = JSONArray()
        for (ch in list) {
            arr.put(
                JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("url", ch.url)
                }
            )
        }
        prefs.edit().putString(KEY_FAVORITE_CHANNELS, arr.toString()).apply()
    }

    private fun channelKey(url: String, name: String): String {
        val trimmedUrl = url.trim().removeSuffix("/")
        if (trimmedUrl.isNotBlank()) {
            return trimmedUrl.substringAfterLast("/").ifBlank { trimmedUrl }
        }
        return name.lowercase()
    }

    companion object {
        private const val KEY_AUTOPLAY = "autoplay_enabled"
        private const val KEY_KIDS_MODE = "kids_mode_enabled"
        private const val KEY_KIDS_PIN = "kids_mode_pin"
        private const val KEY_SEARCH_HISTORY = "search_history_v1"
        private const val KEY_FAVORITE_CHANNELS = "favorite_channels_v1"
        private const val MAX_SEARCH_HISTORY = 12
        private const val MAX_FAVORITE_CHANNELS = 30
    }
}
