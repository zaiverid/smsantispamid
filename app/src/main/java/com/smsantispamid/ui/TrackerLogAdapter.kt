package com.smsantispamid.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smsantispamid.R
import com.smsantispamid.databinding.ItemTrackerLogBinding
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.TrackerLog
import com.smsantispamid.utils.FormatUtils

class TrackerLogAdapter : ListAdapter<TrackerLog, TrackerLogAdapter.TrackerViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackerViewHolder {
        val binding = ItemTrackerLogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TrackerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TrackerViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class TrackerViewHolder(private val binding: ItemTrackerLogBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: TrackerLog) {
            val ctx = binding.root.context
            binding.tvTrackerDomain.text = item.domain
            binding.tvTrackerIpRegion.text = "${item.ipAddress} (${item.region})"
            binding.tvTrackerIsp.text = ctx.getString(R.string.sender_isp, item.isp)
            binding.tvTrackerMeta.text =
                "${item.sender} | ${item.lookupMode} | ${FormatUtils.formatDateTime(item.timestamp)}"

            when (item.status) {
                IpStatus.OFFICIAL -> {
                    binding.tvTrackerStatus.text = ctx.getString(R.string.status_official)
                    binding.tvTrackerStatus.setBackgroundColor(ContextCompat.getColor(ctx, R.color.safe_green))
                }
                IpStatus.SUSPICIOUS -> {
                    binding.tvTrackerStatus.text = ctx.getString(R.string.status_suspicious)
                    binding.tvTrackerStatus.setBackgroundColor(ContextCompat.getColor(ctx, R.color.masking_orange))
                }
                IpStatus.UNKNOWN -> {
                    binding.tvTrackerStatus.text = ctx.getString(R.string.status_unknown)
                    binding.tvTrackerStatus.setBackgroundColor(ContextCompat.getColor(ctx, R.color.text_muted))
                }
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TrackerLog>() {
        override fun areItemsTheSame(oldItem: TrackerLog, newItem: TrackerLog): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: TrackerLog, newItem: TrackerLog): Boolean =
            oldItem == newItem
    }
}
