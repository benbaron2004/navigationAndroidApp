package com.example.benapp.rtk

import android.content.Context
import java.io.File
import java.io.FileOutputStream

class geoid_finder {

    fun getGeoidFilePath(context: Context): String {
        val geoidFileName = "WW15MGH.GRD"
        // This points to the app's private, persistent internal storage
        val geoidFile = File(context.filesDir, geoidFileName)

        // Check if we already extracted it in a previous app session
        if (!geoidFile.exists()) {
            try {
                // It doesn't exist, so copy it from the APK's assets folder
                context.assets.open(geoidFileName).use { inputStream ->
                    FileOutputStream(geoidFile).use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // If something goes wrong, return an empty string.
                // Our C++ code is designed to handle an empty string safely
                // (it will just fall back to ellipsoidal height).
                return ""
            }
        }

        // Return the absolute path so C++ knows where to find it
        return geoidFile.absolutePath
    }
}