package com.example.benapp.ubx

import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import com.example.benapp.GnssSatelliteMeasurement
import java.nio.ByteBuffer
import java.nio.ByteOrder

object UbxEncoder {
    fun encode(event: GnssMeasurementsEvent, sats: List<GnssSatelliteMeasurement>): ByteArray {
        // Header
        val clock = event.clock
        val fullBias = clock.fullBiasNanos
        val bias = if (clock.hasBiasNanos()) clock.biasNanos else 0.0
        val rxGpsNanos =
            clock.timeNanos - fullBias - (if (clock.hasBiasNanos()) bias else 0.0).toLong()


        val rcvTow = (rxGpsNanos % 604800_000_000_000L) / 1e9
        val week = (rxGpsNanos / 604800_000_000_000L).toInt()
        val leapSec = 18
        val numMeas = sats.size

        val headerPayload = ByteBuffer.allocate(16)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putDouble(rcvTow)
            .putShort(week.toShort())
            .put(leapSec.toByte())
            .put(numMeas.toByte())
            .put(18)
            .put(byteArrayOf(0, 0, 0))
            .array()

        val measPayloads = java.io.ByteArrayOutputStream()
        sats.forEach { sat ->
            val gnssId = getGnssId(sat.constellationType)
            val sigId = getSigId(gnssId, sat.carrierFrequencyHz ?: 1575_420_000f)

            val SPEED_OF_LIGHT = 299_792_458.0

            val freqHz = sat.carrierFrequencyHz ?: 1_575_420_000f
            val wavelength = SPEED_OF_LIGHT / freqHz

            val prMes = sat.pseudorangeMeters
//            val cpMes = sat.accumulatedDeltaRangeMeters / wavelength
            val cpMes = 0.0
            val doMes = -(sat.pseudorangeRateMetersPerSecond / wavelength).toFloat()


            val bb = ByteBuffer.allocate(32)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putDouble(prMes)              // prMes (m)
                .putDouble(cpMes)              // cpMes (cycles)
//                .putFloat(doMes)               // doMes (Hz)
                .putFloat(0f)
                .put(gnssId.toByte())
                .put(sat.svid.toByte())
                .put(sigId.toByte())
                .put(0)                        // freqId
                .putShort(0)                // locktime
                .put(sat.cn0DbHz.coerceIn(0.0, 63.0).toInt().toByte())
                .put(1)                        // prStdev
                .put(1)                        // cpStdev
                .put(1)                        // doStdev
                .put(1)                        // trkStat
                .put(0)                        // reserved
                .array()

            measPayloads.write(bb)
        }

        return headerPayload + measPayloads.toByteArray()
    }

    private fun getGnssId(constellation: Int): Int = when (constellation) {
        GnssStatus.CONSTELLATION_GPS -> 0
        GnssStatus.CONSTELLATION_GLONASS -> 6
        GnssStatus.CONSTELLATION_GALILEO -> 2
        GnssStatus.CONSTELLATION_BEIDOU -> 3
        GnssStatus.CONSTELLATION_QZSS -> 5
        GnssStatus.CONSTELLATION_SBAS -> 1
        else -> 255
    }

    private fun getSigId(gnssId: Int, freqHz: Float): Int {
        val mhz = freqHz / 1e6
        return when (gnssId) {
            0 -> if (mhz in 1570.0..1580.0) 0 else 3 // GPS L1 / L5
            6 -> if (mhz in 1590.0..1615.0) 0 else 2 // GLO G1 / G2
            2 -> if (mhz in 1570.0..1580.0) 0 else 3 // GAL E1 / E5a
            3 -> if (mhz in 1555.0..1565.0) 0 else 3 // BDS B1 / B2a
            else -> 0
        }
    }
}
