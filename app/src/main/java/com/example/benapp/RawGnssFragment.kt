package com.example.benapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment

class RawGnssFragment : Fragment() {

    private var isRecording = false
    private val PERMISSION_REQUEST_CODE = 1001

    private var startTime = 0L
    private val handler = android.os.Handler()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_raw_gnss, container, false)
        val recordButton = view.findViewById<Button>(R.id.recordButton)

        isRecording = GnssRecordingService.isRunning
        updateButton(recordButton)

        if (isRecording) {
            startTime = GnssRecordingService.recordingStartTime
            handler.post(timerRunnable)
        }

        recordButton.setOnClickListener {
            if (!hasLocationPermissions()) {
                requestPermissions()
            } else {
                toggleRecording()
            }
        }
        return view
    }

    private fun updateButton(button: Button) {
        if (isRecording) {
            button.text = "Stop Recording"
            button.setBackgroundColor(0xFFD32F2F.toInt())
        } else {
            button.text = "Start Recording"
            button.setBackgroundColor(0xFF388E3C.toInt())
        }
    }

    private fun toggleRecording() {
        val recordButton = view?.findViewById<Button>(R.id.recordButton) ?: return
        val intent = Intent(requireContext(), GnssRecordingService::class.java)

        if (!isRecording) {
            startTime = System.currentTimeMillis()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                requireContext().startForegroundService(intent)
            } else {
                requireContext().startService(intent)
            }
            isRecording = true
            handler.post(timerRunnable)

        } else {
            requireContext().stopService(intent)
            isRecording = false
            handler.removeCallbacks(timerRunnable)

            startTime = 0L
            val timerText = view?.findViewById<TextView>(R.id.recordTimer)
            timerText?.text = "00:00"
        }
        updateButton(recordButton)
    }

    private val timerRunnable = object : Runnable {
        @SuppressLint("DefaultLocale")
        override fun run() {
            val timerText = view?.findViewById<TextView>(R.id.recordTimer) ?: return

            val elapsed = System.currentTimeMillis() - startTime
            val hours = elapsed / 3600000
            val minutes = (elapsed / 60000) % 60
            val seconds = (elapsed / 1000) % 60

            timerText.text = String.format("%02d:%02d:%02d", hours, minutes, seconds)
            handler.postDelayed(this, 1000)
        }
    }

    private fun hasLocationPermissions(): Boolean {
        val fine = ActivityCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ActivityCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fgLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.FOREGROUND_SERVICE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else true
        return fine && coarse && fgLocation
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacks(timerRunnable)
    }

    private fun requestPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
        }
        ActivityCompat.requestPermissions(
            requireActivity(),
            perms.toTypedArray(),
            PERMISSION_REQUEST_CODE
        )
    }
}
