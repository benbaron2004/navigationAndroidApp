package com.example.benapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.*
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import android.widget.CheckBox
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.benapp.gnss.GnssRealtimeService
import android.os.Handler
import androidx.fragment.app.activityViewModels
import com.example.benapp.data.RecordingListBottomSheet
import com.example.benapp.mockLoc.LocationDecisionEngine

import com.example.benapp.mockLoc.LocationMockService

@Suppress("UNCHECKED_CAST", "DEPRECATION")
class MapFragment : Fragment() {
    private lateinit var map: MapView
    private lateinit var latLocation: TextView
    private lateinit var lonLocation: TextView
    private lateinit var androidMarker: Marker
    private lateinit var calcMarker: Marker

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationButton: ImageButton
    private var locationCallback: LocationCallback? = null
    private val LOCATION_PERMISSION_REQUEST_CODE = 100

    private lateinit var cbAndroidLocation: CheckBox
    private lateinit var cbCalcLocation: CheckBox

    private var lastGeoPoint: GeoPoint? = null
    private var lastGnssPoint: GeoPoint? = null

    private val settingsViewModel: GnssSettingsViewModel by activityViewModels()

    // ===== GNSS timeout handling =====
    private var lastGnssUpdateTime = 0L
    private val gnssTimeoutMillis = 5000L

    private val timeoutHandler = Handler(Looper.getMainLooper())

    private val timeoutRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()

            if (cbCalcLocation.isChecked &&
                lastGnssUpdateTime != 0L &&
                now - lastGnssUpdateTime > gnssTimeoutMillis
            ) {
                calcMarker.icon = ContextCompat.getDrawable(
                    requireContext(),
                    R.drawable.ic_location_dot_gray
                )
                map.invalidate()
            }
            timeoutHandler.postDelayed(this, 1000)
        }
    }

    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_map, container, false)

        map = view.findViewById(R.id.mapview)
        latLocation = view.findViewById(R.id.lat_loc)
        lonLocation = view.findViewById(R.id.lon_loc)
        locationButton = view.findViewById(R.id.imageButtonLoc)
        cbAndroidLocation = view.findViewById(R.id.cbAndroidLocation)
        cbCalcLocation = view.findViewById(R.id.cbCalcLocation)

        // Map setup
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.setTilesScaledToDpi(true)

        androidMarker = Marker(map)
        androidMarker.icon =
            ContextCompat.getDrawable(requireContext(), R.drawable.ic_location_dot)

        androidMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        androidMarker.title = null
        androidMarker.snippet = null
        androidMarker.infoWindow = null

        calcMarker = Marker(map)
        calcMarker.icon =
            ContextCompat.getDrawable(requireContext(), R.drawable.ic_location_dot_red)

        calcMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        calcMarker.title = null
        calcMarker.snippet = null
        calcMarker.infoWindow = null

        map.overlays.add(calcMarker)
        map.overlays.add(androidMarker)
        map.controller.setZoom(5.0)
        map.controller.setCenter(GeoPoint(32.0, 34.8))

        cbAndroidLocation.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                startRealtimeLocation()
                showLastKnownLocation()
                androidMarker.isEnabled = true
            } else {
                stopRealtimeLocation()
                androidMarker.isEnabled = false
                latLocation.text = "Lat:"
                lonLocation.text = "Lon:"
                map.invalidate()
            }
        }

        cbCalcLocation.setOnCheckedChangeListener { _, isChecked ->
            map.post {
                if (isChecked) {
                    lastGnssPoint?.let {
                        calcMarker.position = it
                        calcMarker.isEnabled = true
                        map.invalidate()
                    }
                } else {
                    calcMarker.isEnabled = false
                    map.invalidate()
                }
            }
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        locationButton.setOnClickListener { centerMapOnClick() }

        checkLocationPermission()

//////////////////////
        val btnConstellations = view.findViewById<ImageButton>(R.id.btnConstellations)
        btnConstellations.setOnClickListener {
            val bottomSheet = ConstellationBottomSheet(
                initialSelection = settingsViewModel.selectedConstellations,
                listener = { selected ->
                    settingsViewModel.selectedConstellations = selected

                    val intent = Intent("UPDATE_CONSTELLATIONS")
                    intent.putExtra("constellations", HashMap(selected))
                    LocalBroadcastManager.getInstance(requireContext()).sendBroadcast(intent)
                }
            )
            bottomSheet.show(parentFragmentManager, "ConstellationBottomSheet")
        }

//////////////////////
        val btnSatellites = view.findViewById<ImageButton>(R.id.btnSatellites)
        btnSatellites.setOnClickListener {
            val bottomSheet = SatelliteBottomSheet(
                initialSelection = settingsViewModel.selectedSatellites,
                listener = { selected ->
                    settingsViewModel.selectedSatellites = selected
                    Log.d(
                        "MAP_DEBUG",
                        "Updated satellite selection: ${selected.keys.filter { selected[it] == true }}"
                    )

                    val intent = Intent("UPDATE_SELECTED_SATELLITES")
                    intent.putExtra("selectedSatellites", HashMap(selected))
                    LocalBroadcastManager.getInstance(requireContext()).sendBroadcast(intent)
                }
            )
            bottomSheet.show(parentFragmentManager, "SatelliteSelectionBottomSheet")
        }

        val btnRecordings = view.findViewById<ImageButton>(R.id.btnRecordings)

        btnRecordings.setOnClickListener {
            val sheet = RecordingListBottomSheet()
            sheet.show(parentFragmentManager, "RecordingList")
        }

        return view
    }
//////////////////////

    @Suppress("DEPRECATION")
    private fun checkLocationPermission() {
        val granted = ActivityCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            startRealtimeLocation()
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                LOCATION_PERMISSION_REQUEST_CODE
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startRealtimeLocation()
        } else {
            Toast.makeText(requireContext(), "Location permission denied.", Toast.LENGTH_SHORT)
                .show()
        }
    }

    @SuppressLint("MissingPermission", "SetTextI18n")
    private fun startRealtimeLocation() {
        stopRealtimeLocation()

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000L
        ).setMinUpdateDistanceMeters(2f).build()

        var firstUpdate = true

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location: Location = result.lastLocation ?: return
                val point = GeoPoint(location.latitude, location.longitude)

                LocationDecisionEngine.fused = location
                lastGeoPoint = point

                if (cbAndroidLocation.isChecked) {
                    androidMarker.position = point
                    androidMarker.isEnabled = true
                    map.invalidate()
                }

                if (firstUpdate) {
                    map.controller.setZoom(15.0)
                    map.controller.setCenter(point)
                    firstUpdate = false
                }
                latLocation.text = "Lat: %.6f".format(point.latitude)
                lonLocation.text = "Lon: %.6f".format(point.longitude)
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback!!,
            Looper.getMainLooper()
        )
    }

    @SuppressLint("MissingPermission", "SetTextI18n")
    private fun showLastKnownLocation() {
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let {
                val point = GeoPoint(it.latitude, it.longitude)
                androidMarker.position = point
                androidMarker.isEnabled = true
                map.controller.setZoom(15.0)
                map.controller.setCenter(point)
                map.invalidate()

                latLocation.text = "Lat: %.6f".format(point.latitude)
                lonLocation.text = "Lon: %.6f".format(point.longitude)
            }
        }
    }


    private fun centerMapOnClick() {
        if (!cbAndroidLocation.isChecked) return

        if (::androidMarker.isInitialized && androidMarker.isEnabled) {
            map.controller.setCenter(androidMarker.position)
            map.controller.setZoom(map.zoomLevelDouble)
        }
    }

    private fun stopRealtimeLocation() {
        locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
    }

    private val gnssReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "GNSS_POSITION_UPDATE") {
                val lat = intent.getDoubleExtra("lat", 0.0)
                val lon = intent.getDoubleExtra("lon", 0.0)
                Log.d("MAP_DEBUG", "GNSS position received: $lat , $lon")
                val point = GeoPoint(lat, lon)

                map.post {
                    lastGnssUpdateTime = System.currentTimeMillis()

                    lastGnssPoint = point
                    calcMarker.position = point
                    calcMarker.isEnabled = cbCalcLocation.isChecked

                    // back to red when there's a new update
                    calcMarker.icon = ContextCompat.getDrawable(
                        requireContext(),
                        R.drawable.ic_location_dot_red
                    )
                    map.invalidate()
                }
            }
        }
    }

    private val satelliteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "SATELLITE_UPDATE") {
                val map = intent.getSerializableExtra("satelliteMap") as? HashMap<String, Boolean>

                map?.keys?.forEach { satName ->
                    if (settingsViewModel.selectedSatellites[satName] == null) {
                        settingsViewModel.selectedSatellites += (satName to true)
                    }

                    // if bottom sheet is open, add new satellites to it
                    val bottomSheet =
                        parentFragmentManager.findFragmentByTag("SatelliteSelectionBottomSheet")
                                as? SatelliteBottomSheet
                    bottomSheet?.addSatelliteIfNew(satName)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        map.onResume()

        val filter = IntentFilter("GNSS_POSITION_UPDATE")
        LocalBroadcastManager.getInstance(requireContext())
            .registerReceiver(gnssReceiver, filter)

        val filter2 = IntentFilter("SATELLITE_UPDATE")
        LocalBroadcastManager.getInstance(requireContext())
            .registerReceiver(satelliteReceiver, filter2)


        if (cbAndroidLocation.isChecked) {
            lastGeoPoint?.let { point ->
                androidMarker.position = point
                androidMarker.isEnabled = true
                map.controller.setCenter(point)
                map.controller.setZoom(15.0)
                map.invalidate()
            } ?: showLastKnownLocation()
            startRealtimeLocation()
        }
        timeoutHandler.post(timeoutRunnable)
    }

    override fun onPause() {
        super.onPause()
        stopRealtimeLocation()
        map.onPause()
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(gnssReceiver)
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(satelliteReceiver)

        timeoutHandler.removeCallbacks(timeoutRunnable)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onStart() {
        super.onStart()

        requireContext().startForegroundService(
            Intent(requireContext(), GnssRealtimeService::class.java)
        )
    }
}
