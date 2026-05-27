package com.example.benapp.data

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import com.example.benapp.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RecordingListBottomSheet : BottomSheetDialogFragment() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var db: AppDatabase
    private lateinit var adapter: RecordingAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.recording_list, container, false)

        recyclerView = view.findViewById(R.id.recyclerView)

        adapter = RecordingAdapter(emptyList()) { recording, view ->
            val popup = PopupMenu(requireContext(), view)
            popup.menu.add("Export")
            popup.menu.add("Delete")
            popup.menu.add("See recording on map")

            popup.setOnMenuItemClickListener { item ->
                when (item.title) {

                    "Delete" -> {
                        CoroutineScope(Dispatchers.IO).launch {
                            db.recordingDao().delete(recording.id)

                            val data = db.recordingDao().getAll()

                            withContext(Dispatchers.Main) {
                                adapter.updateData(data)
                            }
                        }
                        true
                    }

                    "Export" -> {
                        val csvFile = File(recording.csvPath)
                        val ubxFile = File(recording.ubxPath)
                        val uri = FileProvider.getUriForFile(
                            requireContext(),
                            "${requireContext().packageName}.provider", csvFile
                        )
                        val uri2 = FileProvider.getUriForFile(
                            requireContext(),
                            "${requireContext().packageName}.provider", ubxFile
                        )
                        val uris = arrayListOf(uri, uri2)
                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
                        intent.type = "*/*"
                        intent.putParcelableArrayListExtra(
                            Intent.EXTRA_STREAM,
                            uris
                        )

                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        startActivity(Intent.createChooser(intent, "Export Files"))

                        true
                    }

                    "See recording on map" -> {
                        val bundle = Bundle()
                        bundle.putString("csvPath", recording.csvPath)

                        val fragment = RecordingOnMapFragment()
                        fragment.arguments = bundle

                        parentFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, fragment)
                            .addToBackStack(null)
                            .commit()

                        true
                    }

                    else -> false
                }
            }

            popup.show()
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