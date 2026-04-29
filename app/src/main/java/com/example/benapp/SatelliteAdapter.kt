package com.example.benapp

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class SatelliteAdapter(private val satellites: List<Satellite>) :
    RecyclerView.Adapter<SatelliteAdapter.SatelliteViewHolder>() {

    class SatelliteViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNumber = view.findViewById<TextView>(R.id.satelliteNumber)
        val tvSatellite: TextView = view.findViewById(R.id.satelliteName)
        val tvSNR: TextView = view.findViewById(R.id.satelliteSnr)
        val tvIsUsed: TextView = view.findViewById(R.id.satelliteIsUsed)
        val tvElevation: TextView = view.findViewById(R.id.satelliteElevation)
        val tvAzimuth: TextView = view.findViewById(R.id.satelliteAzimuth)
    }

    override fun onCreateViewHolder(viewGroup: ViewGroup, viewType: Int): SatelliteViewHolder {
        val view = LayoutInflater.from(viewGroup.context)
            .inflate(R.layout.satellite_item, viewGroup, false)
        return SatelliteViewHolder(view)
    }

    @SuppressLint("SetTextI18n")
    override fun onBindViewHolder(viewHolder: SatelliteViewHolder, position: Int) {
        val sat = satellites[position]
        viewHolder.tvNumber.text = (position + 1).toString()
        viewHolder.tvSatellite.text = sat.name
        viewHolder.tvSNR.text = "%.1f".format(sat.snr)
        viewHolder.tvIsUsed.text = sat.isUsed
        viewHolder.tvElevation.text = "%.1f°".format(sat.elevation)
        viewHolder.tvAzimuth.text = "%.1f°".format(sat.azimuth)
    }

    override fun getItemCount(): Int = satellites.size
}
