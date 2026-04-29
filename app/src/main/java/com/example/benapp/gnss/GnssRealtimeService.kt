package com.example.benapp.gnss

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.benapp.ubx.UbxFrameBuilder
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.collections.emptyMap

@Suppress("DEPRECATION")
class GnssRealtimeService : Service() {
    var selectedConstellations: Map<String, Boolean> = emptyMap()
    var selectedSatellites: Map<String, Boolean> = emptyMap()

    private lateinit var locationManager: LocationManager
    private val ubxProcessor = GnssEpochProcessor()

    // TCP Clients
    private lateinit var tcpSend: TcpClient
    private lateinit var tcpRecv: TcpClient

    private val serverHost = "129.159.152.84"
    private val sendPort = 2101
    private val recvPort = 2102

    private lateinit var csvFile: File
    private var csvWriter: BufferedWriter? = null
    private var csvCounter = 0

    private val measCallback = object : GnssMeasurementsEvent.Callback() {
        override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {

            broadcastSatellites(event.measurements)

            val epoch = ubxProcessor.processEpoch(event, selectedConstellations, selectedSatellites)
            Log.d("GNSS", "GNSS epoch received, satellites=${event.measurements.size}")

            val payload = epoch.ubxPayload
            val ubxFrame = UbxFrameBuilder().buildRawx(payload)
            tcpSend.send(ubxFrame)
        }
    }

    private val satelliteMap = mutableMapOf<String, Boolean>()
    private fun broadcastSatellites(satellites: Collection<GnssMeasurement>) {
        satellites.forEach { sat ->
            val name = "%s-%02d".format(
                getConstellationName(sat.constellationType),
                sat.svid
            )
            if (!satelliteMap.containsKey(name)) {
                satelliteMap[name] = true
            }
        }

        val intent = Intent("SATELLITE_UPDATE")
        intent.putExtra("satelliteMap", HashMap(satelliteMap))
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
    }

    private val constellationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.getSerializableExtra("constellations")?.let {
                @Suppress("UNCHECKED_CAST")
                selectedConstellations = it as HashMap<String, Boolean>
                Log.d(
                    "GNSS_DEBUG",
                    "Updated selectedConstellations via broadcast: $selectedConstellations"
                )
            }
        }
    }

    private val satelliteSelectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.getSerializableExtra("selectedSatellites")?.let {
                @Suppress("UNCHECKED_CAST")
                selectedSatellites = it as HashMap<String, Boolean>
                Log.d(
                    "GNSS_DEBUG",
                    "Updated selected satellites via broadcast: $selectedSatellites"
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LocationManager::class.java)

        tcpSend = TcpClient(serverHost, sendPort)
        tcpSend.start()

        tcpRecv = TcpClient(serverHost, recvPort)
        tcpRecv.start()
        tcpRecv.onServerDataReceived = { data ->
            handleServerUbx(data)
        }

        // ==== CSV INIT ====
        val dir = getExternalFilesDir(null)

        if (dir != null) {
            val sdf = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
            val fileName = "gnss_log_${sdf.format(Date())}.csv"
            csvFile = File(dir, fileName)
            csvWriter = csvFile.bufferedWriter()

            csvWriter?.apply {
                append("timestamp,latitude,longitude,altitude\n")
                flush()
            }

            Log.d("GNSS", "CSV file created at: ${csvFile.absolutePath}")
        } else {
            Log.e("GNSS", "External files dir is null!")
        }

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(constellationReceiver, IntentFilter("UPDATE_CONSTELLATIONS"))

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(
                satelliteSelectionReceiver,
                IntentFilter("UPDATE_SELECTED_SATELLITES")
            )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        startGnss()
        return START_NOT_STICKY
    }

    private fun startForegroundInternal() {
        val channelId = "gnss_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "GNSS Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("GNSS running")
            .setContentText("Listening to GNSS raw measurements")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startForeground(
                1,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(1, notification)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGnss() {
        val handler = Handler(Looper.getMainLooper())
        locationManager.registerGnssMeasurementsCallback(measCallback, handler)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("GNSS", "Service destroyed")

        LocalBroadcastManager.getInstance(this).unregisterReceiver(constellationReceiver)
        locationManager.unregisterGnssMeasurementsCallback(measCallback)

        csvWriter?.close()
        csvWriter = null

        tcpSend.stopClient()
        tcpRecv.stopClient()
    }

    private fun handleServerUbx(data: ByteArray) {
        val text = data.toString(Charsets.US_ASCII).trim()

        val parts = text.split("\\s+".toRegex())
        if (parts.size >= 5) {
            val lat = parts[2].toDoubleOrNull()
            val lon = parts[3].toDoubleOrNull()
            val alt = parts[4].toDoubleOrNull()

            if (lat != null && lon != null) {
                // ===== SAVE TO CSV =====
                val timestamp = System.currentTimeMillis()
                csvWriter?.apply {
                    append("$timestamp,$lat,$lon,${alt ?: ""}\n")
                    csvCounter++

                    if (csvCounter >= 50) {
                        flush()
                        csvCounter = 0
                    }
                }

                val intent = Intent("GNSS_POSITION_UPDATE")
                intent.putExtra("lat", lat)
                intent.putExtra("lon", lon)
                LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
                Log.d("GNSS_DEBUG", "Broadcast sent")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        locationManager.unregisterGnssMeasurementsCallback(measCallback)

        csvWriter?.close()
        csvWriter = null

        tcpSend.stopClient()
        tcpRecv.stopClient()

        stopForeground(true)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun getConstellationName(type: Int) = when (type) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
        GnssStatus.CONSTELLATION_GALILEO -> "GALILEO"
        GnssStatus.CONSTELLATION_BEIDOU -> "BEIDOU"
        else -> "UNK"
    }
}