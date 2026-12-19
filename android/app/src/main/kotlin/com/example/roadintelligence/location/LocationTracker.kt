package com.example.roadintelligence.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.example.roadintelligence.sync.ClockSynchronizer
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LocationTracker(
    private val context: Context,
    private val clockSynchronizer: ClockSynchronizer = ClockSynchronizer(),
    private val fusedClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(context),
    val motionFilter: GpsMotionFilter = GpsMotionFilter()
) {
    companion object {
        private const val TAG = "LocationTracker"
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val FASTEST_INTERVAL_MS = 500L
    }

    private val _locationData = MutableStateFlow<GpsLocationData?>(null)
    val locationData: StateFlow<GpsLocationData?> = _locationData.asStateFlow()

    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private var locationCallback: LocationCallback? = null

    @SuppressLint("MissingPermission")
    fun startTracking(onLocationReceived: (GpsLocationData) -> Unit = {}) {
        if (_isTracking.value) return

        motionFilter.reset()

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
            .setMinUpdateIntervalMillis(FASTEST_INTERVAL_MS)
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                processAndroidLocation(location, onLocationReceived)
            }
        }

        try {
            // Immediate last known location fix via FusedClient
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    Log.i(TAG, "Fused location immediate fix: ${loc.latitude}, ${loc.longitude}")
                    processAndroidLocation(loc, onLocationReceived)
                }
            }

            // System LocationManager fallback for immediate fix (GPS/Network/Passive)
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
            val providers = listOf(
                android.location.LocationManager.GPS_PROVIDER,
                android.location.LocationManager.NETWORK_PROVIDER,
                android.location.LocationManager.PASSIVE_PROVIDER
            )
            for (p in providers) {
                if (locationManager?.isProviderEnabled(p) == true) {
                    val last = locationManager.getLastKnownLocation(p)
                    if (last != null) {
                        Log.i(TAG, "LocationManager lastKnownLocation ($p): ${last.latitude}, ${last.longitude}")
                        processAndroidLocation(last, onLocationReceived)
                        break
                    }
                }
            }

            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            locationCallback = callback
            _isTracking.value = true
            Log.i(TAG, "Location tracking started with High Accuracy (1 Hz).")
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing location permissions to start tracking", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request location updates", e)
        }
    }

    fun stopTracking() {
        locationCallback?.let {
            fusedClient.removeLocationUpdates(it)
            locationCallback = null
        }
        motionFilter.reset()
        _isTracking.value = false
        Log.i(TAG, "Location tracking stopped.")
    }

    internal fun processAndroidLocation(
        location: Location,
        onLocationReceived: (GpsLocationData) -> Unit = {}
    ) {
        val currentMonotonicNs = SystemClock.elapsedRealtimeNanos()
        val locElapsedNs = location.elapsedRealtimeNanos

        val validation = LocationQualityValidator.validate(
            latitude = location.latitude,
            longitude = location.longitude,
            horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            elapsedRealtimeNs = locElapsedNs,
            currentElapsedRealtimeNs = currentMonotonicNs
        )

        val (isQualityAcceptable, isStale) = when (validation) {
            LocationQualityValidator.ValidationResult.Valid -> true to false
            is LocationQualityValidator.ValidationResult.Degraded -> true to true
            is LocationQualityValidator.ValidationResult.Rejected -> {
                Log.w(TAG, "Rejected invalid GPS location: ${validation.reason}")
                return
            }
        }

        // Align timestamp to synchronized UTC epoch
        val timestampUtcMs = clockSynchronizer.monotonicNanosToUtcMs(locElapsedNs)

        val rawFix = RawGpsFix(
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude else null,
            speedMps = if (location.hasSpeed()) location.speed else null,
            hasSpeed = location.hasSpeed(),
            speedAccuracyMps = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond else null,
            hasSpeedAccuracy = location.hasSpeedAccuracy(),
            bearingDegrees = if (location.hasBearing()) location.bearing else null,
            hasBearing = location.hasBearing(),
            bearingAccuracyDegrees = if (location.hasBearingAccuracy()) location.bearingAccuracyDegrees else null,
            hasBearingAccuracy = location.hasBearingAccuracy(),
            horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            elapsedRealtimeNs = locElapsedNs,
            timestampUtcMs = timestampUtcMs,
            isQualityAcceptable = isQualityAcceptable,
            isStale = isStale,
            provider = location.provider ?: "fused"
        )

        val filtered = motionFilter.update(rawFix, currentMonotonicNs)

        val data = GpsLocationData(
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = rawFix.altitudeMeters,
            horizontalAccuracyMeters = rawFix.horizontalAccuracyMeters,
            verticalAccuracyMeters = if (location.hasVerticalAccuracy()) location.verticalAccuracyMeters else null,
            speedKmh = filtered.displayedSpeedKmh,
            speedAccuracyMps = rawFix.speedAccuracyMps,
            bearingDegrees = filtered.courseOverGroundDegrees,
            bearingAccuracyDegrees = rawFix.bearingAccuracyDegrees,
            elapsedRealtimeNs = locElapsedNs,
            timestampUtcMs = timestampUtcMs,
            isQualityAcceptable = isQualityAcceptable,
            isStale = isStale,
            provider = rawFix.provider,
            motionState = filtered.motionState,
            rawSpeedMps = filtered.rawSpeedMps,
            rawBearingDegrees = filtered.rawBearingDegrees,
            courseOverGroundDegrees = filtered.courseOverGroundDegrees,
            lastTrustedCourseDegrees = filtered.lastTrustedCourseDegrees,
            lastTrustedCourseTimestampUtcMs = filtered.lastTrustedCourseTimestampUtcMs,
            hasSpeed = rawFix.hasSpeed,
            hasBearing = rawFix.hasBearing,
            isSpeedTrusted = filtered.isSpeedTrusted,
            isCourseTrusted = filtered.isCourseTrusted,
            locationAgeMs = filtered.locationAgeMs
        )

        _locationData.value = data
        onLocationReceived(data)
    }
}
