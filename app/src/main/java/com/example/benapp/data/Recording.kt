package com.example.benapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity
data class Recording(
    @PrimaryKey val id: String,
    val startTime: Long,
    val csvPath: String,
    val ubxPath: String,
    val rtkCsvPath: String
)