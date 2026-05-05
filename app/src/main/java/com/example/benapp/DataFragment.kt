package com.example.benapp

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.location.GnssStatus
import android.location.LocationManager
import androidx.core.app.ActivityCompat
import android.content.pm.PackageManager
import android.os.Build
import android.widget.TextView
import androidx.annotation.RequiresApi


class DataFragment : Fragment() {
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: SatelliteAdapter
    private val satellites = mutableListOf<Satellite>()
    private lateinit var locationManager: LocationManager

    private lateinit var inUseText: TextView
    private lateinit var visibleText: TextView

    private val locationListener = android.location.LocationListener { }
    
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?

    ): View? {
        val view = inflater.inflate(R.layout.fragment_data, container, false)

        recyclerView = view.findViewById(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())

        adapter = SatelliteAdapter(satellites)
        recyclerView.adapter = adapter

        locationManager =
            requireContext().getSystemService(LocationManager::class.java)

        inUseText = view.findViewById(R.id.inUseText)
        visibleText = view.findViewById(R.id.visibleText)

        return view
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        @SuppressLint("NotifyDataSetChanged", "SetTextI18n")
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val inUseCount = (0 until status.satelliteCount).count { status.usedInFix(it) }
            val visibleCount = status.satelliteCount

            inUseText.text = "In Use: $inUseCount"
            visibleText.text = "Visible: $visibleCount"

            val newList = mutableListOf<Satellite>()

            for (i in 0 until status.satelliteCount) {
                val isUsed = if (status.usedInFix(i)) "YES" else "NO"
                val svid = status.getSvid(i)
                val cn0 = status.getCn0DbHz(i)
                val elevation = status.getElevationDegrees(i)
                val azimuth = status.getAzimuthDegrees(i)
                val constellation = status.getConstellationType(i)

                val system = when (constellation) {
                    GnssStatus.CONSTELLATION_GPS -> "GPS"
                    GnssStatus.CONSTELLATION_GLONASS -> "GLO"
                    GnssStatus.CONSTELLATION_GALILEO -> "GAL"
                    GnssStatus.CONSTELLATION_BEIDOU -> "BDS"
                    GnssStatus.CONSTELLATION_QZSS -> "QZSS"
                    else -> "UNK"
                }

                newList.add(
                    Satellite(
                        name = "$system-$svid", snr = cn0,
                        isUsed = isUsed, elevation = elevation, azimuth = azimuth
                    )
                )
            }
            satellites.clear()
            satellites.addAll(newList)
            adapter.notifyDataSetChanged()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onResume() {
        super.onResume()

        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                0f,
                locationListener,
                requireActivity().mainLooper
            )

            locationManager.registerGnssStatusCallback(
                requireActivity().mainExecutor,
                gnssCallback
            )
        }
    }

    override fun onPause() {
        super.onPause()
        locationManager.removeUpdates(locationListener)
        locationManager.unregisterGnssStatusCallback(gnssCallback)
    }
}
