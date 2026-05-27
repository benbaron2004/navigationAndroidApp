package com.example.benapp.data

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.example.benapp.R

class RecordingAdapter(
    private var recordings: List<Recording>,
    private val onClick: (Recording, View) -> Unit
) :
    RecyclerView.Adapter<RecordingAdapter.RecordingViewHolder>() {

    fun updateData(newList: List<Recording>) {
        recordings = newList
        notifyDataSetChanged()
    }

    class RecordingViewHolder(view: android.view.View) :
        RecyclerView.ViewHolder(view) {
        val tvId = view.findViewById<android.widget.TextView>(R.id.RecordingId)
        val tvTime = view.findViewById<android.widget.TextView>(R.id.RecordingTime)
    }

    override fun onCreateViewHolder(
        viewGroup: android.view.ViewGroup,
        viewType: Int
    ): RecordingViewHolder {
        val view = android.view.LayoutInflater.from(viewGroup.context)
            .inflate(R.layout.recording_item, viewGroup, false)
        return RecordingViewHolder(view)
    }

    @android.annotation.SuppressLint("SetTextI18n")
    override fun onBindViewHolder(viewHolder: RecordingViewHolder, position: Int) {
        val rec = recordings[position]

        viewHolder.tvId.text = rec.id
        viewHolder.tvTime.text =
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date(rec.startTime))

        viewHolder.itemView.setOnClickListener {
            onClick(rec, viewHolder.itemView)
        }
    }

    override fun getItemCount(): Int = recordings.size
}