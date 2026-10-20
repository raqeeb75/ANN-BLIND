package com.programminghut.ann.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.programminghut.ann.databinding.ItemCallHistoryBinding
import com.programminghut.ann.models.CallHistoryItem
import java.text.SimpleDateFormat
import java.util.*

class CallHistoryAdapter(private var items: List<CallHistoryItem>) :
    RecyclerView.Adapter<CallHistoryAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemCallHistoryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCallHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.binding.tvHistoryName.text = item.otherPartyName
        holder.binding.tvHistoryStatus.text = item.status

        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        holder.binding.tvHistoryTime.text = sdf.format(Date(item.timestamp))
    }

    override fun getItemCount() = items.size

    fun updateData(newItems: List<CallHistoryItem>) {
        items = newItems
        notifyDataSetChanged()
    }
}
