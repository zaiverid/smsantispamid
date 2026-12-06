package com.smsantispamid.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.smsantispamid.R
import com.smsantispamid.databinding.ItemSmsBinding
import com.smsantispamid.model.SmsMessage
import com.smsantispamid.sms.SmsRepository
import com.smsantispamid.utils.FormatUtils

class SmsAdapter(
    private val onPrimaryAction: (SmsMessage) -> Unit,
    private val onSecondaryAction: (SmsMessage) -> Unit,
    private val onViewMaskingDetails: (SmsMessage) -> Unit,
    private val onCopyOtp: (String) -> Unit,
    private val onItemClick: (SmsMessage) -> Unit
) : ListAdapter<SmsMessage, SmsAdapter.SmsViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SmsViewHolder {
        val binding = ItemSmsBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return SmsViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SmsViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SmsViewHolder(private val binding: ItemSmsBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SmsMessage) {
            val ctx = binding.root.context
            binding.tvSender.text = item.sender
            binding.tvTimestamp.text = FormatUtils.formatDateTime(item.timestamp)
            binding.tvBody.text = item.body

            binding.root.setOnClickListener { onItemClick(item) }

            when {
                item.hasMaskingRisk -> {
                    binding.tvStatusBadge.text = ctx.getString(R.string.status_masking)
                    binding.tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.masking_orange))
                }
                item.isSpam -> {
                    binding.tvStatusBadge.text = ctx.getString(R.string.status_spam)
                    binding.tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.spam_red))
                }
                else -> {
                    binding.tvStatusBadge.text = ctx.getString(R.string.status_safe)
                    binding.tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.safe_green))
                }
            }

            if (item.filterReason.isNotBlank()) {
                binding.tvFilterMeta.visibility = View.VISIBLE
                val scoreText = if (item.hasMaskingRisk) {
                    ctx.getString(R.string.masking_score_format, item.maskingScore)
                } else {
                    ctx.getString(R.string.spam_score_format, item.spamScore)
                }
                binding.tvFilterMeta.text = "${item.filterReason} ($scoreText)"
            } else {
                binding.tvFilterMeta.visibility = View.GONE
            }

            if (item.hasMaskingRisk) {
                binding.layoutMaskingBanner.visibility = View.VISIBLE
                binding.btnViewMaskingDetails.setOnClickListener { onViewMaskingDetails(item) }
            } else {
                binding.layoutMaskingBanner.visibility = View.GONE
            }

            // Quick Copy OTP button for safe incoming messages containing an OTP
            val otpCode = if (!item.isSpam && !item.hasMaskingRisk) {
                SmsRepository.extractSafeOtpCode(item.body)
            } else null

            if (otpCode != null) {
                binding.btnCopyOtp.visibility = View.VISIBLE
                binding.btnCopyOtp.text = ctx.getString(R.string.copy_otp_format, otpCode)
                binding.btnCopyOtp.setOnClickListener { onCopyOtp(otpCode) }
            } else {
                binding.btnCopyOtp.visibility = View.GONE
            }

            if (item.isSpam) {
                binding.btnPrimaryAction.text = ctx.getString(R.string.not_spam)
                binding.btnPrimaryAction.setTextColor(ContextCompat.getColor(ctx, R.color.safe_green))
                binding.btnSecondaryAction.text = ctx.getString(R.string.delete_permanently)
            } else {
                binding.btnPrimaryAction.text = ctx.getString(R.string.whitelist)
                binding.btnPrimaryAction.setTextColor(ContextCompat.getColor(ctx, R.color.accent_blue))
                binding.btnSecondaryAction.text = ctx.getString(R.string.report_spam)
            }

            binding.btnPrimaryAction.setOnClickListener { onPrimaryAction(item) }
            binding.btnSecondaryAction.setOnClickListener { onSecondaryAction(item) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SmsMessage>() {
        override fun areItemsTheSame(oldItem: SmsMessage, newItem: SmsMessage): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: SmsMessage, newItem: SmsMessage): Boolean =
            oldItem == newItem
    }
}
