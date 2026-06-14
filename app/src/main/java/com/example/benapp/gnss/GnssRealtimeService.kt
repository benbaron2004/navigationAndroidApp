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
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.benapp.rtk.NtripClient
import com.example.benapp.rtk.RtkEngine
import com.example.benapp.rtk.GeoidFinder
import com.example.benapp.ubx.UbxFrameBuilder
import java.io.File
import java.io.FileOutputStream
import kotlin.collections.emptyMap
import kotlin.math.abs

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

    private var kalmanReferenceWasSet = false
    private val networkLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            maybeSetKalmanReference(location, source = "network update")
        }
    }

    private val rtkRunnable = object : Runnable {
        override fun run() {
            try {
                val sol = rtkEngine.getSolution()

                val lat = sol[0]
                val lon = sol[1]
                val fix = sol[3]

                Log.d("RTK", "LAT=$lat LON=$lon FIX=$fix")

                val intent = Intent("GNSS_POSITION_UPDATE")
                intent.putExtra("lat", lat)
                intent.putExtra("lon", lon)
                intent.putExtra("fix", fix)

                LocalBroadcastManager.getInstance(this@GnssRealtimeService)
                    .sendBroadcast(intent)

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

        // Try to set a real Android Network Provider reference.
        // Never use fake (0,0) as a reference, because it makes the first RTK point fail the reference gate.
        if (!trySetInitialKalmanReference()) {
            rtkEngine.disableKalmanReferencePoint()
            Log.w(
                "RTK",
                "No usable network reference yet; Kalman reference disabled until a network update arrives"
            )
        }

        val geoidPath = GeoidFinder().getGeoidFilePath(this)
        val tracePath = File(getExternalFilesDir(null), "rtk_trace.txt").absolutePath

        val started = rtkEngine.startRtkServer(geoidPath, tracePath)
        Log.d("RTK", "RTK STARTED = $started")

        startNetworkReferenceUpdates()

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

    @SuppressLint("MissingPermission")
    private fun trySetInitialKalmanReference(): Boolean {
        val networkLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        if (maybeSetKalmanReference(networkLocation, source = "lastKnown NETWORK_PROVIDER")) {
            return true
        }

        // Fallback to the best last-known location only if it is real and usable.
        val gpsLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        return maybeSetKalmanReference(gpsLocation, source = "lastKnown GPS_PROVIDER")
    }

    @SuppressLint("MissingPermission")
    private fun startNetworkReferenceUpdates() {
        if (kalmanReferenceWasSet) return
        if (!locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            Log.w("RTK", "NETWORK_PROVIDER disabled; cannot get Kalman reference update")
            return
        }

        locationManager.requestLocationUpdates(
            LocationManager.NETWORK_PROVIDER,
            5000L,
            0f,
            networkLocationListener,
            Looper.getMainLooper()
        )
    }

    private fun maybeSetKalmanReference(location: Location?, source: String): Boolean {
        if (kalmanReferenceWasSet) return true
        if (!isUsableReferenceLocation(location)) {
            Log.w("RTK", "Ignoring unusable Kalman reference from $source: $location")
            return false
        }

        rtkEngine.setKalmanReferenceFromNetworkLocation(
            location = location!!,
            minimumRadiusM = 1000.0
        )
        kalmanReferenceWasSet = true
        Log.d(
            "RTK",
            "Kalman reference set from $source: lat=${location.latitude}, lon=${location.longitude}, acc=${location.accuracy}"
        )

        try {
            locationManager.removeUpdates(networkLocationListener)
        } catch (_: Exception) {
        }
        return true
    }

    private fun isUsableReferenceLocation(location: Location?): Boolean {
        if (location == null) return false
        if (!isUsableCoordinate(location.latitude, location.longitude)) return false

        // Fake fallback locations commonly appear as exactly 0,0.
        if (location.latitude < 1e-9 && location.longitude < 1e-9) return false

        // Very inaccurate network fixes should not gate the Kalman startup.
        if (location.hasAccuracy() && location.accuracy > 5000f) return false

        // Avoid very stale last-known locations.
        val ageMillis = System.currentTimeMillis() - location.time
        if (location.time > 0 && ageMillis > 10 * 60 * 1000L) return false

        return true
    }

    private fun isUsableCoordinate(lat: Double, lon: Double): Boolean {
        return java.lang.Double.isFinite(lat) &&
                java.lang.Double.isFinite(lon) &&
                lat in -90.0..90.0 &&
                lon in -180.0..180.0 &&
                !(abs(lat) < 1e-9 && abs(lon) < 1e-9)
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