package com.example.benapp

import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import org.osmdroid.config.Configuration
import com.google.android.material.bottomnavigation.BottomNavigationView

import com.example.benapp.mockLoc.LocationMockService
import android.location.LocationManager
import android.util.Log

class MainActivity : AppCompatActivity() {

    private lateinit var mockService: LocationMockService

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osm_prefs", MODE_PRIVATE)
        )

        val locationManager = getSystemService(LocationManager::class.java)
        mockService = LocationMockService(this, locationManager)
        mockService.start()

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, MapFragment())
                .commit()
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.button_nav)

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_map -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, MapFragment())
                        .commit()
                    true
                }

                R.id.nav_data -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, DataFragment())
                        .commit()
                    true
                }

                R.id.raw_gnss -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, RawGnssFragment())
                        .commit()
                    true
                }

                else -> false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mockService.stop()
    }
}
