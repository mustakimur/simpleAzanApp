package com.azan.app.storage

import android.content.Context
import android.content.SharedPreferences

data class SavedLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

class AzanPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isAzanEnabled: Boolean
        get() = prefs.getBoolean(KEY_AZAN_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AZAN_ENABLED, value).apply()
        }

    fun getSavedLocation(): SavedLocation? {
        if (!prefs.contains(KEY_LATITUDE) || !prefs.contains(KEY_LONGITUDE)) {
            return null
        }
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LATITUDE, 0L))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LONGITUDE, 0L))
        val label = prefs.getString(KEY_LOCATION_LABEL, null)
            ?: String.format("%.4f, %.4f", lat, lon)
        return SavedLocation(latitude = lat, longitude = lon, label = label)
    }

    fun saveLocation(latitude: Double, longitude: Double, label: String) {
        prefs.edit()
            .putLong(KEY_LATITUDE, java.lang.Double.doubleToRawLongBits(latitude))
            .putLong(KEY_LONGITUDE, java.lang.Double.doubleToRawLongBits(longitude))
            .putString(KEY_LOCATION_LABEL, label)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "azan_app_prefs"
        private const val KEY_AZAN_ENABLED = "azan_enabled"
        private const val KEY_LATITUDE = "location_lat_bits"
        private const val KEY_LONGITUDE = "location_lon_bits"
        private const val KEY_LOCATION_LABEL = "location_label"
    }
}
