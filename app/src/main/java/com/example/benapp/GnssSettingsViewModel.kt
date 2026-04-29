package com.example.benapp

import androidx.lifecycle.ViewModel

class GnssSettingsViewModel : ViewModel() {

    var selectedSatellites: Map<String, Boolean> = emptyMap()
    var selectedConstellations: Map<String, Boolean> = mapOf(
        "GPS" to true,
        "GLONASS" to true,
        "GALILEO" to true,
        "BEIDOU" to true
    )
}