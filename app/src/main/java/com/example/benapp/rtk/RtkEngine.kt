package com.example.benapp.rtk

class RtkEngine {
    init {
        System.loadLibrary("rtklib_bridge")
    }

    external fun startRtkServer(geoIdPath: String, tracePath: String): Boolean
    external fun feedRoverData(data: ByteArray)
    external fun feedBaseData(data: ByteArray)
    external fun getSolution(): DoubleArray
    external fun stopRtkServer()

    external fun resetKalmanFilter()

    external fun setKalmanReferenceEcef(
        x: Double,
        y: Double,
        z: Double,
        radiusM: Double
    )

    external fun setKalmanReferenceLocation(
        latitudeDeg: Double,
        longitudeDeg: Double,
        altitudeM: Double,
        radiusM: Double
    )

    external fun disableKalmanReferencePoint()

    fun setKalmanReferenceFromNetworkLocation(
        location: android.location.Location,
        minimumRadiusM: Double = 1000.0
    ) {
        val altitudeM = if (location.hasAltitude()) location.altitude else 0.0
        val accuracyM = if (location.hasAccuracy()) location.accuracy.toDouble() else minimumRadiusM
        val radiusM = kotlin.math.max(minimumRadiusM, accuracyM)

        setKalmanReferenceLocation(
            latitudeDeg = location.latitude,
            longitudeDeg = location.longitude,
            altitudeM = altitudeM,
            radiusM = radiusM
        )
    }
}