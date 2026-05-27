package com.example.benapp.data

import androidx.room.*

@Dao
interface RecordingDao {
    @Insert
    fun insert(recording: Recording)

    @Query("SELECT * FROM Recording ORDER BY startTime DESC")
    suspend fun getAll(): List<Recording>

    @Query("DELETE FROM Recording WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM Recording WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): Recording?
}