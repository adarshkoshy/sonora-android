package org.sonora.android

import android.content.Context

/**
 * Local playlist metadata store. Uses the existing SharedPreferences keys so
 * the current Compose UI can adopt this repository without migrating user data.
 */
class PlaylistStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun names(): Set<String> =
        preferences.getStringSet(PLAYLIST_NAMES_KEY, emptySet())?.toSet().orEmpty()

    @Synchronized
    fun trackIds(name: String): Set<Long> =
        preferences.getStringSet(trackKey(name), emptySet())
            ?.mapNotNull(String::toLongOrNull)?.toSet().orEmpty()

    @Synchronized
    fun create(name: String): Boolean {
        val normalized = normalizeName(name) ?: return false
        val current = names()
        if (normalized in current) return false
        preferences.edit()
            .putStringSet(PLAYLIST_NAMES_KEY, current + normalized)
            .putStringSet(trackKey(normalized), emptySet())
            .apply()
        return true
    }

    @Synchronized
    fun rename(oldName: String, newName: String): Boolean {
        val old = normalizeName(oldName) ?: return false
        val new = normalizeName(newName) ?: return false
        val current = names()
        if (old !in current || (new != old && new in current)) return false
        if (old == new) return true
        val ids = preferences.getStringSet(trackKey(old), emptySet())?.toSet().orEmpty()
        preferences.edit()
            .remove(trackKey(old))
            .putStringSet(trackKey(new), ids)
            .putStringSet(PLAYLIST_NAMES_KEY, (current - old) + new)
            .apply()
        return true
    }

    @Synchronized
    fun delete(name: String): Boolean {
        val normalized = normalizeName(name) ?: return false
        val current = names()
        if (normalized !in current) return false
        preferences.edit()
            .remove(trackKey(normalized))
            .putStringSet(PLAYLIST_NAMES_KEY, current - normalized)
            .apply()
        return true
    }

    @Synchronized
    fun merge(name: String, matched: List<Long>): Int {
        if (name !in names()) return 0
        val current = trackIds(name)
        val merged = current + matched.filter { it >= 0 }
        if (merged.size != current.size) {
            preferences.edit().putStringSet(trackKey(name), merged.map { it.toString() }.toSet()).apply()
        }
        return merged.size - current.size
    }

    @Synchronized
    fun addTrack(name: String, trackId: Long): Boolean {
        val normalized = normalizeName(name) ?: return false
        if (trackId < 0L || normalized !in names()) return false
        val key = trackKey(normalized)
        val ids = preferences.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        val changed = ids.add(trackId.toString())
        if (changed) preferences.edit().putStringSet(key, ids).apply()
        return changed
    }

    @Synchronized
    fun removeTrack(name: String, trackId: Long): Boolean {
        val normalized = normalizeName(name) ?: return false
        if (normalized !in names()) return false
        val key = trackKey(normalized)
        val ids = preferences.getStringSet(key, emptySet())?.toMutableSet() ?: return false
        val changed = ids.remove(trackId.toString())
        if (changed) preferences.edit().putStringSet(key, ids).apply()
        return changed
    }

    private fun normalizeName(name: String): String? =
        name.trim().takeIf {
            it.isNotEmpty() && it.length <= MAX_NAME_LENGTH && it.none(Char::isISOControl)
        }

    private fun trackKey(name: String) = "playlist_$name"

    private companion object {
        const val PREFERENCES_NAME = "sonora_library"
        const val PLAYLIST_NAMES_KEY = "playlist_names"
        const val MAX_NAME_LENGTH = 80
    }
}
