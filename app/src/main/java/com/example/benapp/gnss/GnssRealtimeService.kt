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
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.benapp.mockLoc.LocationDecisionEngine
import com.example.benapp.rtk.NtripClient
import com.example.benapp.rtk.RtkEngine
import com.example.benapp.rtk.GeoidFinder
import com.example.benapp.ubx.UbxFrameBuilder
import java.io.File
import java.io.FileOutputStream
import kotlin.collections.emptyMap

@Suppress("DEPRECATION")
class GnssRealtimeService : Service() {
    var selectedConstellations: Map<String, Boolean> = emptyMap()
    var selectedSatellites: Map<String, Boolean> = emptyMap()

    private lateinit var locationManager: LocationManager
    private val ubxProcessor = GnssEpochProcessor()

    private lateinit var rtkEngine: RtkEngine
    private lateinit var ntripClient: NtripClient

    private var ubxFile: FileOutputStream? = null

    private val handler = Handler(Looper.getMainLooper())

    private val rtkRunnable = object : Runnable {
        override fun run() {
            try {
                val sol = rtkEngine.getSolution()

                val lat = sol[0]
                val lon = sol[1]
                val fix = sol[3]

                val isValid = fix > 0.0 && lat != 0.0 && lon != 0.0

                if (isValid) {
                    val location = Location("rtk").apply {
                        latitude = lat
                        longitude = lon
                    }
                    LocationDecisionEngine.rtk = location

                    Log.d("RTK", "LAT=$lat LON=$lon FIX=$fix")

                    val intent = Intent("GNSS_POSITION_UPDATE")
                    intent.putExtra("lat", lat)
                    intent.putExtra("lon", lon)
                    intent.putExtra("fix", fix)

                    LocalBroadcastManager.getInstance(this@GnssRealtimeService)
                        .sendBroadcast(intent)
                } else {
                    LocationDecisionEngine.rtk = null
                    Log.d("RTK", "Invalid solution -> ignored")
                }

            } catch (e: Exception) {
                Log.e("RTK", "Solution error", e)
            }

            handler.postDelayed(this, 1000)
        }
    }

    private val measCallback = object : GnssMeasurementsEvent.Callback() {
        override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {

            broadcastSatellites(event.measurements)

            val epoch = ubxProcessor.processEpoch(event, selectedConstellations, selectedSatellites)
            Log.d("GNSS", "GNSS epoch received, satellites=${event.measurements.size}")

            val payload = epoch.ubxPayload
            val ubxFrame = UbxFrameBuilder().buildRawx(payload)

            try {
                ubxFile?.write(ubxFrame)
            } catch (e: Exception) {
                Log.e("GNSS", "UBX write error", e)
            }

            rtkEngine.feedRoverData(ubxFrame)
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

        rtkEngine = RtkEngine()

        val ubxFilePath = File(getExternalFilesDir(null), "rover_log.ubx")
        ubxFile = FileOutputStream(ubxFilePath, true)
        Log.d("GNSS", "UBX LOG FILE: ${ubxFilePath.absolutePath}")

        val geoidPath = GeoidFinder().getGeoidFilePath(this)
        val tracePath = File(getExternalFilesDir(null), "rtk_trace.txt").absolutePath

        val started = rtkEngine.startRtkServer(geoidPath, tracePath)
        Log.d("RTK", "RTK STARTED = $started")

        ntripClient = NtripClient(
            host = "products.igs-ip.net",
            port = 2101,
            mountPoint = "RTCM3EPH",
            username = "data_search",
            password = "QWERty!12345"
        )

        ntripClient.onRtcmDataReceived = { data ->
            rtkEngine.feedBaseData(data)
        }
        ntripClient.startStream()

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(constellationReceiver, IntentFilter("UPDATE_CONSTELLATIONS"))

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(
                satelliteSelectionReceiver, IntentFilter("UPDATE_SELECTED_SATELLITES")
            )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        startGnss()

        handler.removeCallbacks(rtkRunnable)
        handler.post(rtkRunnable)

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
        val gnssHandler = Handler(Looper.getMainLooper())
        locationManager.registerGnssMeasurementsCallback(measCallback, gnssHandler)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("GNSS", "Service destroyed")

        LocalBroadcastManager.getInstance(this).unregisterReceiver(constellationReceiver)
        LocalBroadcastManager.getInstance(this).unregisterReceiver(satelliteSelectionReceiver)
        locationManager.unregisterGnssMeasurementsCallback(measCallback)

        rtkEngine.stopRtkServer()
        ntripClient.stop()

        ubxFile?.flush()
        ubxFile?.close()

        handler.removeCallbacks(rtkRunnable)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        locationManager.unregisterGnssMeasurementsCallback(measCallback)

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