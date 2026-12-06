package com.smsantispamid.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smsantispamid.R
import com.smsantispamid.databinding.ItemSpamLogBinding
import com.smsantispamid.model.SpamLog
import com.smsantispamid.utils.FormatUtils

class SpamLogAdapter(
    private val onRestore: (SpamLog) -> Unit,
    private val onDeletePermanently: (SpamLog) -> Unit
) : ListAdapter<SpamLog, SpamLogAdapter.LogViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LogViewHolder {
        val binding = ItemSpamLogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return LogViewHolder(binding)
    }

    override fun onBindViewHolder(holder: LogViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class LogViewHolder(private val binding: ItemSpamLogBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SpamLog) {
            val ctx = binding.root.context
            binding.tvLogSender.text = item.sender
            binding.tvLogScore.text = ctx.getString(R.string.spam_score_format, item.spamScore)
            binding.tvLogTimestamp.text = FormatUtils.formatDateTime(item.blockedAt)
            binding.tvLogReason.text = item.reason
            binding.tvLogBody.text = item.body

            binding.btnRestoreLog.setOnClickListener { onRestore(item) }
            binding.btnDeleteLog.setOnClickListener { onDeletePermanently(item) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SpamLog>() {
        override fun areItemsTheSame(oldItem: SpamLog, newItem: SpamLog): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: SpamLog, newItem: SpamLog): Boolean =
            oldItem == newItem
    }
}
