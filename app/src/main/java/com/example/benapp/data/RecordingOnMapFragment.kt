package com.example.benapp.data

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.annotation.RequiresApi
import androidx.fragment.app.Fragment
import com.example.benapp.R
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.io.File
import org.osmdroid.views.overlay.Marker

class RecordingOnMapFragment : Fragment() {
    private lateinit var map: MapView
    private lateinit var returnBtn: ImageButton
    private val points = mutableListOf<GeoPoint>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_recording_on_map, container, false)

        map = view.findViewById(R.id.mapview)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.setTilesScaledToDpi(true)
        map.controller.setZoom(12.0)
        map.controller.setCenter(GeoPoint(32.0853, 34.7818))


        val csvPath = arguments?.getString("csvPath")
        if (csvPath != null) {
            map.post {
                readCsv(csvPath)
            }
        }

        map.invalidate()
        returnBtn = view.findViewById(R.id.returnBackBtn)
        returnBtn.setOnClickListener { returnBack() }


        return view
    }

    private fun readCsv(csvPath: String) {
        val file = File(csvPath)
        val lines = file.readLines()

        for (line in lines) {
            val parts = line.split(",")

            if (parts.size < 12) continue

            val lat = parts[10].toDoubleOrNull()
            val lon = parts[11].toDoubleOrNull()

            if (lat == null || lon == null) continue
            if (lat == 0.0 && lon == 0.0) continue

            Log.d("RecordingOnMapFragment", "Point added: ($lat, $lon)")
            points.add(GeoPoint(lat, lon))
        }

        displayCsvOnMap()
    }

    private fun displayCsvOnMap() {
        map.overlays.clear()

        for (point in points) {
            val marker = Marker(map)
            marker.position = point
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            marker.icon =
                resources.getDrawable(org.osmdroid.library.R.drawable.marker_default, null)
            marker.icon.setTint(android.graphics.Color.BLUE)

            marker.title = "${point.latitude}, ${point.longitude}"

            map.overlays.add(marker)
        }

        map.invalidate()
    }

    private fun returnBack() {
        parentFragmentManager.popBackStack()
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onStart() {
        super.onStart()

    }
}