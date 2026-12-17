package com.final.dynamicisland.data

import android.content.Context
import android.content.SharedPreferences

class IslandPrefs(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var offsetX: Int
        get() = prefs.getInt(KEY_OFFSET_X, DEFAULT_OFFSET_X)
        set(value) = prefs.edit().putInt(KEY_OFFSET_X, value.coerceIn(MIN_OFFSET_X, MAX_OFFSET_X)).apply()

    var offsetY: Int
        get() = prefs.getInt(KEY_OFFSET_Y, DEFAULT_OFFSET_Y)
        set(value) = prefs.edit().putInt(KEY_OFFSET_Y, value.coerceIn(MIN_OFFSET_Y, MAX_OFFSET_Y)).apply()

    var pillWidthDp: Int
        get() = prefs.getInt(KEY_WIDTH_DP, DEFAULT_WIDTH_DP)
        set(value) = prefs.edit().putInt(KEY_WIDTH_DP, value.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)).apply()

    var pillHeightDp: Int
        get() = prefs.getInt(KEY_HEIGHT_DP, DEFAULT_HEIGHT_DP)
        set(value) = prefs.edit().putInt(KEY_HEIGHT_DP, value.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)).apply()

    var durationSeconds: Int
        get() = prefs.getInt(KEY_DURATION_SEC, DEFAULT_DURATION_SEC)
        set(value) = prefs.edit().putInt(KEY_DURATION_SEC, value.coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC)).apply()

    var keepUntilSwiped: Boolean
        get() = prefs.getBoolean(KEY_KEEP_UNTIL_SWIPED, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_UNTIL_SWIPED, value).apply()

    fun resetLayoutDefaults() {
        prefs.edit()
            .putInt(KEY_OFFSET_X, DEFAULT_OFFSET_X)
            .putInt(KEY_OFFSET_Y, DEFAULT_OFFSET_Y)
            .putInt(KEY_WIDTH_DP, DEFAULT_WIDTH_DP)
            .putInt(KEY_HEIGHT_DP, DEFAULT_HEIGHT_DP)
            .apply()
    }

    fun isAppAllowed(packageName: String): Boolean {
        if (packageName == appContext.packageName) return false
        val disabled = prefs.getStringSet(KEY_DISABLED_PACKAGES, emptySet()) ?: emptySet()
        return !disabled.contains(packageName)
    }

    fun setAppAllowed(packageName: String, allowed: Boolean) {
        val current = HashSet(prefs.getStringSet(KEY_DISABLED_PACKAGES, emptySet()) ?: emptySet())
        if (allowed) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        prefs.edit().putStringSet(KEY_DISABLED_PACKAGES, current).apply()
    }

    fun setAllAppsAllowed(packageNames: Collection<String>, allowed: Boolean) {
        val updated = if (allowed) {
            emptySet()
        } else {
            HashSet(packageNames)
        }
        prefs.edit().putStringSet(KEY_DISABLED_PACKAGES, updated).apply()
    }

    fun getDisabledPackages(): Set<String> {
        return HashSet(prefs.getStringSet(KEY_DISABLED_PACKAGES, emptySet()) ?: emptySet())
    }

    companion object {
        private const val PREFS_NAME = "dynamic_island_prefs"

        private const val KEY_OFFSET_X = "offset_x"
        private const val KEY_OFFSET_Y = "offset_y"
        private const val KEY_WIDTH_DP = "width_dp"
        private const val KEY_HEIGHT_DP = "height_dp"
        private const val KEY_DURATION_SEC = "duration_sec"
        private const val KEY_KEEP_UNTIL_SWIPED = "keep_until_swiped"
        private const val KEY_DISABLED_PACKAGES = "disabled_packages"

        const val MIN_OFFSET_X = -200
        const val MAX_OFFSET_X = 200
        const val DEFAULT_OFFSET_X = 0

        const val MIN_OFFSET_Y = 0
        const val MAX_OFFSET_Y = 250
        const val DEFAULT_OFFSET_Y = 35

        const val MIN_WIDTH_DP = 160
        const val MAX_WIDTH_DP = 360
        const val DEFAULT_WIDTH_DP = 240

        const val MIN_HEIGHT_DP = 32
        const val MAX_HEIGHT_DP = 84
        const val DEFAULT_HEIGHT_DP = 44

        const val MIN_DURATION_SEC = 5
        const val MAX_DURATION_SEC = 60
        const val DEFAULT_DURATION_SEC = 15
    }
}
