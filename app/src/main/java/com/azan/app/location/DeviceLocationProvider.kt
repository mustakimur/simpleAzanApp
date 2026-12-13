package com.azan.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors

data class ResolvedDeviceLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

class DeviceLocationProvider(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val geocodeExecutor = Executors.newSingleThreadExecutor()

    private var activeCancellation: CancellationSignal? = null
    private var legacyListener: LocationListener? = null

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation(
        onResult: (ResolvedDeviceLocation) -> Unit,
        onError: () -> Unit
    ) {
        cancelPending()

        val lastKnown = bestLastKnownLocation()
        if (lastKnown != null) {
            resolveLabelAndDeliver(lastKnown, onResult)
        }

        val providers = availableProviders()
        if (providers.isEmpty()) {
            if (lastKnown == null) onError()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancellation = CancellationSignal()
            activeCancellation = cancellation
            val provider = providers.first()
            var delivered = false

            val timeoutRunnable = Runnable {
                if (!delivered && lastKnown == null) {
                    cancellation.cancel()
                    onError()
                }
            }
            mainHandler.postDelayed(timeoutRunnable, 12_000L)

            try {
                locationManager.getCurrentLocation(
                    provider,
                    cancellation,
                    ContextCompat.getMainExecutor(appContext)
                ) { fresh ->
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (fresh != null) {
                        delivered = true
                        resolveLabelAndDeliver(fresh, onResult)
                    } else if (lastKnown == null) {
                        onError()
                    }
                }
            } catch (_: SecurityException) {
                mainHandler.removeCallbacks(timeoutRunnable)
                if (lastKnown == null) onError()
            }
        } else {
            requestSingleLegacyUpdate(providers.first(), lastKnown, onResult, onError)
        }
    }

    fun cancelPending() {
        activeCancellation?.cancel()
        activeCancellation = null
        legacyListener?.let {
            try {
                locationManager.removeUpdates(it)
            } catch (_: SecurityException) {
                // Ignore if permission was revoked.
            }
        }
        legacyListener = null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun requestSingleLegacyUpdate(
        provider: String,
        lastKnown: Location?,
        onResult: (ResolvedDeviceLocation) -> Unit,
        onError: () -> Unit
    ) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                legacyListener = null
                resolveLabelAndDeliver(location, onResult)
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        legacyListener = listener
        try {
            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (_: SecurityException) {
            legacyListener = null
            if (lastKnown == null) onError()
        }
    }

    @SuppressLint("MissingPermission")
    private fun bestLastKnownLocation(): Location? {
        var best: Location? = null
        for (provider in availableProviders()) {
            val candidate = try {
                locationManager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } ?: continue
            if (best == null || candidate.time > best.time) {
                best = candidate
            }
        }
        return best
    }

    private fun availableProviders(): List<String> {
        val candidates = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            candidates.add(LocationManager.FUSED_PROVIDER)
        }
        candidates.add(LocationManager.NETWORK_PROVIDER)
        candidates.add(LocationManager.GPS_PROVIDER)
        return candidates.filter { provider ->
            try {
                locationManager.isProviderEnabled(provider)
            } catch (_: IllegalArgumentException) {
                false
            }
        }
    }

    private fun resolveLabelAndDeliver(
        location: Location,
        onResult: (ResolvedDeviceLocation) -> Unit
    ) {
        val fallbackLabel = String.format(Locale.US, "%.4f, %.4f", location.latitude, location.longitude)
        if (!Geocoder.isPresent()) {
            onResult(ResolvedDeviceLocation(location.latitude, location.longitude, fallbackLabel))
            return
        }

        val geocoder = Geocoder(appContext, Locale.getDefault())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(
                location.latitude,
                location.longitude,
                1,
                object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        val label = formatAddress(addresses.firstOrNull()) ?: fallbackLabel
                        mainHandler.post {
                            onResult(ResolvedDeviceLocation(location.latitude, location.longitude, label))
                        }
                    }

                    override fun onError(errorMessage: String?) {
                        mainHandler.post {
                            onResult(ResolvedDeviceLocation(location.latitude, location.longitude, fallbackLabel))
                        }
                    }
                }
            )
        } else {
            geocodeExecutor.execute {
                @Suppress("DEPRECATION")
                val label = try {
                    val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                    formatAddress(addresses?.firstOrNull()) ?: fallbackLabel
                } catch (_: Exception) {
                    fallbackLabel
                }
                mainHandler.post {
                    onResult(ResolvedDeviceLocation(location.latitude, location.longitude, label))
                }
            }
        }
    }

    private fun formatAddress(address: Address?): String? {
        if (address == null) return null
        val city = address.locality ?: address.subAdminArea
        val admin = address.adminArea
        return when {
            !city.isNullOrBlank() && !admin.isNullOrBlank() -> "$city, $admin"
            !city.isNullOrBlank() -> city
            !admin.isNullOrBlank() -> admin
            else -> null
        }
    }
}
