package com.example.benapp.gnss

import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import android.os.Build
import com.example.benapp.GnssSatelliteMeasurement
import com.example.benapp.ubx.UbxEncoder

class GnssEpochProcessor {

    fun processEpoch(
        event: GnssMeasurementsEvent,
        selectedConstellations: Map<String, Boolean>,
        selectedSatellites: Map<String, Boolean> = emptyMap()
    ): EpochResult {
        val clock = event.clock
        val fullBiasNanos = clock.fullBiasNanos
        val biasNanos = if (clock.hasBiasNanos()) clock.biasNanos else 0.0
        val timeNanos = clock.timeNanos
        val hwDiscontinuityCount = clock.hardwareClockDiscontinuityCount

        val ONE_WEEK_IN_NANOS = 604800_000_000_000L
        val ONE_DAY_IN_NANOS = 86400_000_000_000L
        val BEIDOU_OFFSET_NANOS = 14_000_000_000L
        val GLONASS_LEAP_SECONDS_NANOS = 18_000_000_000L
        val THREE_HOURS_IN_NANOS = 10800_000_000_000L
        val SPEED_OF_LIGHT = 299_792_458.0

        val satellites = event.measurements.mapNotNull { m ->

            // filtering by constellation
            if (selectedConstellations.isNotEmpty() &&
                selectedConstellations[getConstellationName(m.constellationType)] != true
            ) return@mapNotNull null

            // filtering by satellite
            val satName = formatSvName(m.constellationType, m.svid)
            if (selectedSatellites.isNotEmpty() && selectedSatellites[satName] != true) return@mapNotNull null

            if (m.cn0DbHz < 10.0) return@mapNotNull null
            if ((m.state and GnssMeasurement.STATE_CODE_LOCK) == 0) return@mapNotNull null

            val constellationType = m.constellationType
            val tTxNanos = m.receivedSvTimeNanos
            val tRxNanos = timeNanos - fullBiasNanos - biasNanos.toLong()

            val (epochPeriod, offset) = when (constellationType) {
                GnssStatus.CONSTELLATION_GPS,
                GnssStatus.CONSTELLATION_GALILEO,
                GnssStatus.CONSTELLATION_QZSS -> ONE_WEEK_IN_NANOS to 0L

                GnssStatus.CONSTELLATION_BEIDOU -> ONE_WEEK_IN_NANOS to BEIDOU_OFFSET_NANOS
                GnssStatus.CONSTELLATION_GLONASS -> ONE_DAY_IN_NANOS to GLONASS_LEAP_SECONDS_NANOS
                else -> ONE_WEEK_IN_NANOS to 0L
            }

            val tRxNanosOfEpoch = (tRxNanos - offset) % epochPeriod
            var tofNanos = tRxNanosOfEpoch - tTxNanos

            if (tofNanos < -epochPeriod / 2) tofNanos += epochPeriod
            else if (tofNanos > epochPeriod / 2) tofNanos -= epochPeriod

            if (constellationType == GnssStatus.CONSTELLATION_GLONASS) {
                if (tofNanos < -10_000_000_000_000L) tofNanos += THREE_HOURS_IN_NANOS
                else if (tofNanos > 10_000_000_000_000L) tofNanos -= THREE_HOURS_IN_NANOS
            }

            val tofSeconds = tofNanos / 1_000_000_000.0
            val pseudorangeMeters = tofSeconds * SPEED_OF_LIGHT
            if (pseudorangeMeters !in 1e6..1e8) return@mapNotNull null

            val carrierFreq = if (m.hasCarrierFrequencyHz()) m.carrierFrequencyHz else null
            val band = getFrequencyBand(carrierFreq, constellationType)

            GnssSatelliteMeasurement(
                satelliteId = formatSvName(constellationType, m.svid),
                constellationType = constellationType,
                svid = m.svid,
                cn0DbHz = m.cn0DbHz,
                pseudorangeRateMetersPerSecond = m.pseudorangeRateMetersPerSecond,
                accumulatedDeltaRangeMeters = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) m.accumulatedDeltaRangeMeters else 0.0,
                accumulatedDeltaRangeState = m.accumulatedDeltaRangeState,
                receivedSvTimeNanos = m.receivedSvTimeNanos,
                pseudorangeMeters = pseudorangeMeters,
                carrierFrequencyHz = carrierFreq,
                frequencyBand = band,
                usedInFix = false
            )
        }

        // UBX payload
        val ubxPayload = UbxEncoder.encode(event, satellites)

        return EpochResult(
            satellites = satellites,
            ubxPayload = ubxPayload,
            timestampMillis = System.currentTimeMillis(),
            fullBiasNanos = fullBiasNanos,
            biasNanos = biasNanos,
            timeNanos = timeNanos,
            hwDiscontinuityCount = hwDiscontinuityCount
        )
    }

    private fun formatSvName(type: Int, svid: Int): String =
        "%s-%02d".format(getConstellationName(type), svid)

    private fun getConstellationName(type: Int) = when (type) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
        GnssStatus.CONSTELLATION_GALILEO -> "GALILEO"
        GnssStatus.CONSTELLATION_BEIDOU -> "BEIDOU"
        else -> "UNK"
    }


    private fun getFrequencyBand(freqHz: Float?, constellation: Int): String {
        if (freqHz == null) return "UNKNOWN"
        return when (constellation) {
            GnssStatus.CONSTELLATION_GPS, GnssStatus.CONSTELLATION_QZSS -> when (freqHz) {
                in 1.575e9..1.576e9 -> "L1"
                in 1.227e9..1.228e9 -> "L2"
                in 1.176e9..1.177e9 -> "L5"
                else -> "UNKNOWN"
            }

            GnssStatus.CONSTELLATION_GALILEO -> when (freqHz) {
                in 1.575e9..1.576e9 -> "E1"
                in 1.176e9..1.177e9 -> "E5a"
                in 1.207e9..1.208e9 -> "E5b"
                else -> "UNKNOWN"
            }

            GnssStatus.CONSTELLATION_BEIDOU -> when (freqHz) {
                in 1.561e9..1.562e9 -> "B1"
                in 1.176e9..1.177e9 -> "B2a"
                else -> "UNKNOWN"
            }

            else -> "UNKNOWN"
        }
    }
}

data class EpochResult(
    val satellites: List<GnssSatelliteMeasurement>,
    val ubxPayload: ByteArray,
    val timestampMillis: Long,
    val fullBiasNanos: Long,
    val biasNanos: Double,
    val timeNanos: Long,
    val hwDiscontinuityCount: Int
)
