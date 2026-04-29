package com.example.benapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class ConstellationBottomSheet(
    private val initialSelection: Map<String, Boolean>,
    private val listener: (Map<String, Boolean>) -> Unit
) : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.bottom_sheet_constellations, container, false)

        val switches = listOf(
            view.findViewById<SwitchCompat>(R.id.switchGPS),
            view.findViewById<SwitchCompat>(R.id.switchGLONASS),
            view.findViewById<SwitchCompat>(R.id.switchGALILEO),
            view.findViewById<SwitchCompat>(R.id.switchBEIDOU),
        )

        val keys = listOf("GPS", "GLONASS", "GALILEO", "BEIDOU")

        switches.forEachIndexed { index, sw ->
            sw.isChecked = initialSelection[keys[index]] ?: sw.isChecked
        }

        switches.forEach { sw ->
            sw.setOnCheckedChangeListener { _, _ ->
                val selected = switches.associate { it.text.toString() to it.isChecked }
                listener(selected)
            }
        }

        return view
    }
}
