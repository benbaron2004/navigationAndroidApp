package com.example.benapp

import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import org.osmdroid.config.Configuration
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osm_prefs", MODE_PRIVATE)
        )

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
}
