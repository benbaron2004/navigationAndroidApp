package com.example.benapp

import android.os.Bundle
import android.text.Editable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SwitchCompat
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.view.children
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import android.text.TextWatcher

class SatelliteBottomSheet(
    private val initialSelection: Map<String, Boolean>,
    private val listener: (Map<String, Boolean>) -> Unit
) : BottomSheetDialogFragment() {

    lateinit var containerLayout: LinearLayout
    lateinit var searchBox: EditText

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.bottom_sheet_satellites, container, false)
        containerLayout = view.findViewById(R.id.containerSatellites)
        searchBox = view.findViewById(R.id.searchSatellite)

        initialSelection.toSortedMap().forEach { (satName, isChecked) ->
            addSatelliteIfNew(satName, isChecked)
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                filterSatellites(s.toString())
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        return view
    }

    fun addSatelliteIfNew(satName: String, checked: Boolean = true) {
        if (!::containerLayout.isInitialized) return

        if (containerLayout.children
                .filterIsInstance<SwitchCompat>()
                .any { it.text.toString() == satName }
        ) return

        val checkBox = SwitchCompat(requireContext()).apply {
            text = satName
            isChecked = checked
            textSize = 16f
            layoutDirection = View.LAYOUT_DIRECTION_LTR

            setOnCheckedChangeListener { _, _ ->
                val updated = containerLayout.children
                    .filterIsInstance<SwitchCompat>()
                    .associate { it.text.toString() to it.isChecked }
                listener(updated)
            }
        }
        containerLayout.addView(checkBox)
    }

    fun filterSatellites(query: String) {
        val q = query.lowercase()

        containerLayout.children
            .filterIsInstance<SwitchCompat>()
            .forEach { cb ->
                val name = cb.text.toString().lowercase()
                cb.visibility = if (name.contains(q)) View.VISIBLE else View.GONE
            }
    }

}