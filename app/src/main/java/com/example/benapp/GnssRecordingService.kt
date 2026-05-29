package com.example.benapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.*
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.room.Room
import com.example.benapp.data.AppDatabase
import com.example.benapp.data.Recording
import com.example.benapp.ubx.UbxEncoder
import com.example.benapp.ubx.UbxWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint
import java.io.BufferedWriter
import java.io.File

data class GnssSatelliteMeasurement(
    val satelliteId: String,
    val constellationType: Int,
    val svid: Int,
    val cn0DbHz: Double,
    val pseudorangeRateMetersPerSecond: Double,
    val accumulatedDeltaRangeMeters: Double,
    val accumulatedDeltaRangeState: Int,
    val receivedSvTimeNanos: Long,
    val pseudorangeMeters: Double,
    val carrierFrequencyHz: Float?,
    val frequencyBand: String,
    val usedInFix: Boolean
)

class GnssRecordingService : Service() {
    private lateinit var locationManager: LocationManager
    private var csvWriter: BufferedWriter? = null
    private var csvFile: File? = null
    private var lastLocation: Location? = null
    private var locationListener: LocationListener? = null
    private val TAG = "GnssRecordingService"

    private var ubxWriter: UbxWriter? = null
    private var ubxFile: File? = null

    private var csvRtkWriter: BufferedWriter? = null
    private var csvRtkFile: File? = null

    private val NOTIF_CHANNEL_ID = "GnssRecordingChannel"

    @Volatile
    private var lastGnssStatus: GnssStatus? = null

    private lateinit var db: AppDatabase

    companion object {
        var isRunning = false
        var recordingStartTime = 0L
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LocationManager::class.java)
        createNotificationChannel()

        db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java, "recordings.db"

        )
            .build()

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(
                rtkReceiver, IntentFilter("GNSS_POSITION_UPDATE")
            )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        recordingStartTime = System.currentTimeMillis()
        Toast.makeText(this, "GNSS recording started", Toast.LENGTH_SHORT).show()
        startForeground(1, buildNotification("GNSS recording started"))
        startRecording()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        Toast.makeText(
            this,
            "GNSS recording stopped, files saved in recording list in map page",
            Toast.LENGTH_LONG
        ).show()
        stopRecording()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                    NOTIF_CHANNEL_ID,
                    "GNSS Recording",
                    NotificationManager.IMPORTANCE_LOW
                )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(content: String): Notification {
        return NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setContentTitle("GNSS Recorder")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    private val statusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            lastGnssStatus = status
        }
    }

    private val gnssCallback =
        object : GnssMeasurementsEvent.Callback() {
            override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
                val timestampMillis = System.currentTimeMillis()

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

                val satelliteData =
                    event.measurements.mapNotNull { m ->
                        if (m.cn0DbHz < 10.0) return@mapNotNull null
                        if ((m.state and GnssMeasurement.STATE_CODE_LOCK) == 0)
                            return@mapNotNull null

                        val constellationType = m.constellationType
                        val tTxNanos = m.receivedSvTimeNanos
                        val tRxNanos = timeNanos - fullBiasNanos - biasNanos.toLong()

                        val (epochPeriod, offset) =
                            when (constellationType) {
                                GnssStatus.CONSTELLATION_GPS,
                                GnssStatus.CONSTELLATION_GALILEO,
                                GnssStatus.CONSTELLATION_QZSS -> ONE_WEEK_IN_NANOS to 0L

                                GnssStatus.CONSTELLATION_BEIDOU ->
                                    ONE_WEEK_IN_NANOS to BEIDOU_OFFSET_NANOS

                                GnssStatus.CONSTELLATION_GLONASS ->
                                    ONE_DAY_IN_NANOS to GLONASS_LEAP_SECONDS_NANOS

                                else -> ONE_WEEK_IN_NANOS to 0L
                            }

                        var tRxNanosOfEpoch = (tRxNanos - offset) % epochPeriod
                        var tofNanos = tRxNanosOfEpoch - tTxNanos

                        if (tofNanos < -epochPeriod / 2) tofNanos += epochPeriod
                        else if (tofNanos > epochPeriod / 2) tofNanos -= epochPeriod

                        if (constellationType == GnssStatus.CONSTELLATION_GLONASS) {
                            if (tofNanos < -10_000_000_000_000L)
                                tofNanos += THREE_HOURS_IN_NANOS
                            else if (tofNanos > 10_000_000_000_000L)
                                tofNanos -= THREE_HOURS_IN_NANOS
                        }

                        val tofSeconds = tofNanos / 1_000_000_000.0
                        val pseudorangeMeters = tofSeconds * SPEED_OF_LIGHT

                        if (pseudorangeMeters !in 1e6..1e8) {
                            return@mapNotNull null
                        }

                        val carrierFreq =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                m.hasCarrierFrequencyHz()
                            ) {
                                m.carrierFrequencyHz
                            } else {
                                null
                            }

                        val band = getFrequencyBand(carrierFreq, m.constellationType)

                        val statusSnapshot = lastGnssStatus
                        val usedInFix = if (statusSnapshot != null) {
                            var found = false
                            for (i in 0 until statusSnapshot.satelliteCount) {
                                if (statusSnapshot.getSvid(i) == m.svid &&
                                    statusSnapshot.getConstellationType(i) == m.constellationType
                                ) {
                                    found = statusSnapshot.usedInFix(i)
                                    break
                                }
                            }
                            found
                        } else false

                        GnssSatelliteMeasurement(
                            satelliteId = formatSvName(m.constellationType, m.svid),
                            constellationType = m.constellationType,
                            svid = m.svid,
                            cn0DbHz = m.cn0DbHz,
                            pseudorangeRateMetersPerSecond = m.pseudorangeRateMetersPerSecond,
                            accumulatedDeltaRangeMeters = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) m.accumulatedDeltaRangeMeters else 0.0,
                            accumulatedDeltaRangeState = m.accumulatedDeltaRangeState,
                            receivedSvTimeNanos = m.receivedSvTimeNanos,
                            pseudorangeMeters = pseudorangeMeters,
                            carrierFrequencyHz = carrierFreq,
                            frequencyBand = band,
                            usedInFix = usedInFix
                        )
                    }

                satelliteData.forEach { sat ->
                    val line = buildString {
                        append(timestampMillis); append(",")
                        append(sat.satelliteId); append(",")
                        append(sat.constellationType); append(",")
                        append(sat.svid); append(",")
                        append("%.1f".format(sat.cn0DbHz)); append(",")
                        append("%.3f".format(sat.pseudorangeRateMetersPerSecond)); append(",")
                        append("%.3f".format(sat.accumulatedDeltaRangeMeters)); append(",")
                        append(sat.accumulatedDeltaRangeState); append(",")
                        append(sat.receivedSvTimeNanos); append(",")
                        append("%.3f".format(sat.pseudorangeMeters)); append(",")
                        append(lastLocation?.latitude ?: 0.0); append(",")
                        append(lastLocation?.longitude ?: 0.0); append(",")
                        append(lastLocation?.altitude ?: 0.0); append(",")
                        append(fullBiasNanos); append(",")
                        append(biasNanos); append(",")
                        append(timeNanos); append(",")
                        append(hwDiscontinuityCount); append(",")
                        append(sat.carrierFrequencyHz ?: 0.0); append(",")
                        append(sat.frequencyBand); append(",")
                        append(sat.usedInFix)
                        append("\n")
                    }
                    csvWriter?.write(line)
                }

                val ubxPayload = UbxEncoder.encode(event, satelliteData)
                ubxWriter?.writeRawx(ubxPayload)
            }
        }

    private fun formatSvName(type: Int, svid: Int): String {
        return "%s-%02d".format(getConstellationName(type), svid)
    }

    private fun getConstellationName(type: Int): String =
        when (type) {
            GnssStatus.CONSTELLATION_GPS -> "GPS"
            GnssStatus.CONSTELLATION_GLONASS -> "GLO"
            GnssStatus.CONSTELLATION_GALILEO -> "GAL"
            GnssStatus.CONSTELLATION_BEIDOU -> "BDS"
            else -> "UNK"
        }

    private fun getFrequencyBand(freqHz: Float?, constellation: Int): String {
        if (freqHz == null) return "UNKNOWN"

        return when (constellation) {
            GnssStatus.CONSTELLATION_GPS, GnssStatus.CONSTELLATION_QZSS ->
                when (freqHz) {
                    in 1.575e9..1.576e9 -> "L1"
                    in 1.176e9..1.177e9 -> "L5"
                    in 1.227e9..1.228e9 -> "L2"
                    else -> "UNKNOWN"
                }

            GnssStatus.CONSTELLATION_GALILEO ->
                when (freqHz) {
                    in 1.575e9..1.576e9 -> "E1"
                    in 1.176e9..1.177e9 -> "E5a"
                    in 1.207e9..1.208e9 -> "E5b"
                    else -> "UNKNOWN"
                }

            GnssStatus.CONSTELLATION_BEIDOU ->
                when (freqHz) {
                    in 1.561e9..1.562e9 -> "B1"
                    in 1.176e9..1.177e9 -> "B2a"
                    else -> "UNKNOWN"
                }

            else -> "UNKNOWN"
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "Storage permission not granted", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        val sessionId = System.currentTimeMillis().toString()

        val baseDir = File(applicationContext.filesDir, "recordings")
        val sessionDir = File(baseDir, sessionId)
        sessionDir.mkdirs()

        csvFile = File(sessionDir, "${sessionId}.csv")
        ubxFile = File(sessionDir, "${sessionId}.ubx")
        csvRtkFile = File(sessionDir, "${sessionId}_rtk.csv")


        csvWriter = csvFile!!.bufferedWriter()
        csvWriter?.write(
            "timestampMillis,satelliteId,constellationType,svid,cn0DbHz," +
                    "pseudorangeRateMetersPerSecond,accumulatedDeltaRangeMeters,accumulatedDeltaRangeState," +
                    "receivedSvTimeNanos,pseudorangeMeters,latitude,longitude,altitude," +
                    "fullBiasNanos,biasNanos,timeNanos,hwDiscontinuityCount,carrierFrequencyHz,frequencyBand,isUsedInFix\n"
        )

        csvRtkWriter = csvRtkFile!!.bufferedWriter()
        csvRtkWriter?.write("timestamp,lat,lon\n")

        val handler = Handler(Looper.getMainLooper())
        locationManager.registerGnssMeasurementsCallback(gnssCallback, handler)

        ubxWriter = UbxWriter(ubxFile!!)

        val recording = Recording(
            id = sessionId,
            startTime = System.currentTimeMillis(),
            csvPath = csvFile!!.absolutePath,
            ubxPath = ubxFile!!.absolutePath,
            rtkCsvPath = csvRtkFile!!.absolutePath
        )

        CoroutineScope(Dispatchers.IO).launch {
            db.recordingDao().insert(recording)
        }

        locationListener =
            object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    lastLocation = location
                }

                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }

        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            1000L,
            0f,
            locationListener!!
        )

        locationManager.registerGnssStatusCallback(
            statusCallback,
            Handler(Looper.getMainLooper())
        )
    }

    private fun stopRecording() {
        locationManager.unregisterGnssMeasurementsCallback(gnssCallback)
        locationManager.unregisterGnssStatusCallback(statusCallback)

        locationListener?.let { locationManager.removeUpdates(it) }
        lastLocation = null
        csvWriter?.flush()
        csvWriter?.close()
        csvWriter = null

        ubxWriter?.flush()
        ubxWriter?.close()
        ubxWriter = null

        LocalBroadcastManager.getInstance(this).unregisterReceiver(rtkReceiver)
        csvRtkWriter?.flush()
        csvRtkWriter?.close()
        csvRtkWriter = null

        Log.d(TAG, "GNSS recording stopped")
    }

    private val rtkReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val lat = intent?.getDoubleExtra("lat", 0.0)
            val lon = intent?.getDoubleExtra("lon", 0.0)

            val timestamp = System.currentTimeMillis()

            csvRtkWriter?.write(
                "$timestamp,$lat,$lon\n"
            )
        }
    }
}
