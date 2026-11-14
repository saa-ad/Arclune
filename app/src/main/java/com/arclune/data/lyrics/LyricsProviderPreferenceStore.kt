package com.arclune.data.lyrics

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the user's per-track preferred lyrics provider.
 *
 * What is stored is the PREFERENCE (track identity -> provider id), never a
 * stale raw candidate. On future resolution the preference is honored only
 * when that provider still returns a VALID candidate; otherwise automatic
 * ranking wins and the user is never stuck with dead lyrics.
 */
interface LyricsProviderPreferenceStore {
    /** Returns the preferred provider id for [cacheKey], or null. */
    fun getPreferredProvider(cacheKey: String): String?

    /** Persists [providerId] for [cacheKey]. Blank [providerId] clears. */
    fun setPreferredProvider(cacheKey: String, providerId: String)

    fun clearPreferredProvider(cacheKey: String)
}

/** Production SharedPreferences-backed store (no Room migration required). */
@Singleton
class SharedPrefsLyricsProviderPreferenceStore @Inject constructor(
    @ApplicationContext context: Context
) : LyricsProviderPreferenceStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getPreferredProvider(cacheKey: String): String? {
        if (cacheKey.isBlank()) return null
        return try {
            prefs.getString(keyFor(cacheKey), null)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    override fun setPreferredProvider(cacheKey: String, providerId: String) {
        if (cacheKey.isBlank()) return
        try {
            if (providerId.isBlank()) {
                prefs.edit().remove(keyFor(cacheKey)).apply()
            } else {
                prefs.edit().putString(keyFor(cacheKey), providerId.trim()).apply()
            }
        } catch (_: Exception) {
        }
    }

    override fun clearPreferredProvider(cacheKey: String) {
        if (cacheKey.isBlank()) return
        try {
            prefs.edit().remove(keyFor(cacheKey)).apply()
        } catch (_: Exception) {
        }
    }

    companion object {
        internal const val PREFS_NAME = "arclune_lyrics_prefs"
        internal const val KEY_PREFIX = "pref_provider_"

        fun keyFor(cacheKey: String): String {
            // Cache keys are MD5 hashes or provider ids; sanitize defensively.
            val safe = cacheKey.trim().take(128).replace(Regex("[^A-Za-z0-9_\\-.]"), "_")
            return "$KEY_PREFIX$safe"
        }
    }
}

/** In-memory store for JVM tests and preview/test constructors. */
class InMemoryLyricsProviderPreferenceStore : LyricsProviderPreferenceStore {
    private val map = mutableMapOf<String, String>()

    @Synchronized
    override fun getPreferredProvider(cacheKey: String): String? = map[cacheKey]

    @Synchronized
    override fun setPreferredProvider(cacheKey: String, providerId: String) {
        if (cacheKey.isBlank()) return
        if (providerId.isBlank()) map.remove(cacheKey) else map[cacheKey] = providerId.trim()
    }

    @Synchronized
    override fun clearPreferredProvider(cacheKey: String) {
        map.remove(cacheKey)
    }
}
