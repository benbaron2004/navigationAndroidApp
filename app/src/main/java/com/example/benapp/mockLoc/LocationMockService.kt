package com.example.benapp.mockLoc

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast

class LocationMockService(
    private val context: Context,
    private val locationManager: LocationManager
) {

    private val handler = Handler(Looper.getMainLooper())

    fun start() {
        try {
            ensureMockProvider()
            Toast.makeText(
                context, "Mock Location connected", Toast.LENGTH_SHORT
            ).show()
            handler.post(loop)
        } catch (e: SecurityException) {
            Toast.makeText(
                context, "Mock Location NOT enabled in Developer Options", Toast.LENGTH_LONG
            ).show()
            Log.e("MOCK", "Mock location permission missing", e)
        }
    }

    fun stop() {
        handler.removeCallbacks(loop)
    }

    private val loop = object : Runnable {
        override fun run() {

            // 1. calc spoof
            LocationDecisionEngine.updateSpoof()

            // 2. choose best location
            val loc = LocationDecisionEngine.getBest()

            // 3. push to system
            if (loc != null) push(loc)

            handler.postDelayed(this, 1000)
        }
    }

    private fun push(location: Location) {
        val fixed = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = location.latitude
            longitude = location.longitude
            accuracy = 1f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = System.nanoTime()
        }

        Log.d("MOCK", "Injecting ${location.latitude}, ${location.longitude}")

        locationManager.setTestProviderLocation(
            LocationManager.GPS_PROVIDER,
            fixed
        )
    }

    private fun ensureMockProvider() {
        try {
            locationManager.addTestProvider(
                LocationManager.GPS_PROVIDER,
                false, false, false, false,
                true, true, true,
                ProviderProperties.POWER_USAGE_LOW,
                ProviderProperties.ACCURACY_FINE
            )

        } catch (_: Exception) {
        }

        locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }
}