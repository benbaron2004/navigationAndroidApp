package com.example.benapp.data

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import com.example.benapp.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecordingList : BottomSheetDialogFragment() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var db: AppDatabase
    private lateinit var adapter: RecordingAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.recording_list, container, false)

        recyclerView = view.findViewById(R.id.recyclerView)

        adapter = RecordingAdapter(emptyList()) { recording ->
            Log.d("RecordingList", "Clicked recording: ${recording.id}")
        }

        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = adapter

        db = Room.databaseBuilder(
            requireContext(),
            AppDatabase::class.java,
            "recordings.db"
        ).build()

        return view
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onResume() {
        super.onResume()

        CoroutineScope(Dispatchers.IO).launch {
            val data = db.recordingDao().getAll()

            withContext(Dispatchers.Main) {
                adapter.updateData(data)
            }
        }
    }

    override fun onPause() {
        super.onPause()
    }
}