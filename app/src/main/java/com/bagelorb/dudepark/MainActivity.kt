package com.bagelorb.dudepark

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Single screen: asks for location permission and shows the current GPS position. */
class MainActivity : Activity() {

    private lateinit var locationManager: LocationManager
    private lateinit var status: TextView
    private lateinit var latitude: TextView
    private lateinit var longitude: TextView
    private lateinit var details: TextView
    private lateinit var refresh: Button

    private val handler = Handler(Looper.getMainLooper())
    private var cancel: CancellationSignal? = null
    private var legacyListener: LocationListener? = null
    private val timeout = Runnable { stopRequest(); status.text = "No GPS fix after 60 s. Go outdoors and tap Refresh." }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager

        status = label(16f)
        latitude = label(28f)
        longitude = label(28f)
        details = label(14f)
        refresh = Button(this).apply { text = "Refresh"; setOnClickListener { refreshLocation() } }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            listOf(status, latitude, longitude, details, refresh).forEach { addView(it) }
        })
        latitude.text = "Latitude: –"
        longitude.text = "Longitude: –"

        if (savedInstanceState == null) refreshLocation(showLastKnown = true)
    }

    override fun onDestroy() {
        stopRequest()
        super.onDestroy()
    }

    private fun hasFine() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun hasCoarse() = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun refreshLocation(showLastKnown: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !hasFine()) {
            if (hasCoarse()) {
                status.text = "Only approximate location was allowed. GPS needs precise location: allow it in Settings › Apps › Dude Park › Permissions."
            } else {
                status.text = "Waiting for location permission…"
            }
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQUEST_LOCATION,
            )
            return
        }
        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            status.text = "GPS is switched off. Turn on Location in quick settings, then tap Refresh."
            return
        }
        if (showLastKnown) {
            try { locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { show(it) } } catch (_: SecurityException) {}
        }
        requestFix()
    }

    private fun requestFix() {
        stopRequest()
        status.text = "Searching for GPS fix…"
        refresh.isEnabled = false
        handler.postDelayed(timeout, 60_000)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal().also { cancel = it }
                locationManager.getCurrentLocation(LocationManager.GPS_PROVIDER, signal, mainExecutor) { loc ->
                    stopRequest()
                    if (loc != null) onFix(loc) else status.text = "GPS returned no fix. Go outdoors and tap Refresh."
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) { stopRequest(); onFix(location) }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                legacyListener = listener
                @Suppress("DEPRECATION")
                locationManager.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper())
            }
        } catch (e: SecurityException) {
            stopRequest()
            status.text = "Location permission missing."
        }
    }

    private fun stopRequest() {
        handler.removeCallbacks(timeout)
        cancel?.cancel(); cancel = null
        legacyListener?.let { locationManager.removeUpdates(it) }; legacyListener = null
        if (::refresh.isInitialized) refresh.isEnabled = true
    }

    private fun onFix(loc: Location) {
        show(loc)
        status.text = "GPS fix received ✔"
    }

    private fun show(loc: Location) {
        latitude.text = String.format(Locale.US, "Latitude: %.6f", loc.latitude)
        longitude.text = String.format(Locale.US, "Longitude: %.6f", loc.longitude)
        val ageS = (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000_000L
        val acc = if (loc.hasAccuracy()) String.format(Locale.US, "±%.0f m", loc.accuracy) else "unknown accuracy"
        details.text = "$acc · ${ageS}s old · provider: ${loc.provider}"
        status.text = "Last known GPS position"
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_LOCATION) return
        when {
            hasFine() -> refreshLocation(showLastKnown = true)
            hasCoarse() -> status.text = "Only approximate location was allowed. GPS needs precise location: allow it in Settings › Apps › Dude Park › Permissions."
            else -> status.text = "Location permission denied. Tap Refresh to ask again, or allow it in Settings."
        }
    }

    private fun label(sp: Float) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        gravity = Gravity.CENTER
        val m = (8 * resources.displayMetrics.density).toInt()
        setPadding(0, m, 0, m)
    }

    companion object { private const val REQUEST_LOCATION = 1 }
}
