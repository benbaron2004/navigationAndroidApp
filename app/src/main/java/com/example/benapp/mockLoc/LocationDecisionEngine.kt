package com.example.benapp.mockLoc

import android.location.Location
import android.util.Log

object LocationDecisionEngine {
    var fused: Location? = null
    var rtk: Location? = null
    var spoofDetected = false

    fun updateSpoof() {
        val fusedLoc = fused ?: return

        val rtkLoc = rtk
        if (rtkLoc == null) {
            spoofDetected = false
            return
        }

        val dist = FloatArray(1)

        Location.distanceBetween(
            fusedLoc.latitude, fusedLoc.longitude,
            rtkLoc.latitude, rtkLoc.longitude, dist
        )

        spoofDetected = dist[0] > 50

        Log.d("MOCK", "distance=${dist[0]} spoof=$spoofDetected")
    }

    fun getBest(): Location? {
        return if (spoofDetected && rtk != null) rtk else fused
    }
}