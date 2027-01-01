package com.example.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** What the phone's GPS can tell about where the user is. */
sealed interface GpsPlace {
    /** The app may not use the exact position. */
    data object NotAllowed : GpsPlace
    data object Off : GpsPlace
    data object Finding : GpsPlace

    /** Nothing after a while, as happens indoors. The GPS stays on and may still find it. */
    data object NotFound : GpsPlace
    data class Found(val latitude: Double, val longitude: Double) : GpsPlace
}

/** Follows the phone's own GPS. The position is only held in memory: it is never saved and never sent. */
class PhoneGps(context: Context) : LocationListenerCompat {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val main = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { if (place == GpsPlace.Finding) place = GpsPlace.NotFound }

    var place: GpsPlace by mutableStateOf(if (allowed()) GpsPlace.Finding else GpsPlace.NotAllowed)
        private set

    private fun allowed() =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // allowed() has just checked it.
    fun start() {
        stop()
        if (!allowed()) {
            place = GpsPlace.NotAllowed
            return
        }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 50f, this, Looper.getMainLooper())
        } catch (_: IllegalArgumentException) {
            place = GpsPlace.NotFound // This phone has no GPS.
            return
        }
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            place = GpsPlace.Off
            return
        }
        val last = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        if (last != null && SystemClock.elapsedRealtimeNanos() - last.elapsedRealtimeNanos < RECENT_NANOS) {
            onLocationChanged(last)
        } else {
            find()
        }
    }

    fun stop() {
        main.removeCallbacks(giveUp)
        manager.removeUpdates(this)
    }

    private fun find() {
        place = GpsPlace.Finding
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, GIVE_UP_MILLIS)
    }

    override fun onLocationChanged(location: Location) {
        main.removeCallbacks(giveUp)
        place = GpsPlace.Found(location.latitude, location.longitude)
    }

    override fun onProviderEnabled(provider: String) {
        if (place == GpsPlace.Off) find()
    }

    override fun onProviderDisabled(provider: String) {
        main.removeCallbacks(giveUp)
        place = GpsPlace.Off
    }

    private companion object {
        const val RECENT_NANOS = 120_000_000_000L
        const val GIVE_UP_MILLIS = 40_000L
    }
}

/** The GPS is on only while the page that uses it is on the screen. */
@Composable
fun rememberPhoneGps(): PhoneGps {
    val context = LocalContext.current
    val gps = remember { PhoneGps(context) }
    LifecycleResumeEffect(gps) {
        gps.start()
        onPauseOrDispose { gps.stop() }
    }
    return gps
}
