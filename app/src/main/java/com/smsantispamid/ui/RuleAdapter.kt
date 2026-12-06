package com.smsantispamid.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.smsantispamid.R
import com.smsantispamid.databinding.ItemRuleBinding
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SpamRule
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType

sealed class RuleListItem {
    data class RuleItem(val rule: SpamRule) : RuleListItem()
    data class WhitelistItem(val entry: WhitelistEntry) : RuleListItem()
}

class RuleAdapter(
    private val onToggleRule: (SpamRule, Boolean) -> Unit,
    private val onDeleteItem: (RuleListItem) -> Unit
) : RecyclerView.Adapter<RuleAdapter.RuleViewHolder>() {

    private var items: List<RuleListItem> = emptyList()

    fun submitList(newItems: List<RuleListItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RuleViewHolder {
        val binding = ItemRuleBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return RuleViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RuleViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class RuleViewHolder(private val binding: ItemRuleBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: RuleListItem) {
            val ctx = binding.root.context
            when (item) {
                is RuleListItem.RuleItem -> {
                    val rule = item.rule
                    binding.tvRuleType.text = when (rule.type) {
                        RuleType.NUMBER -> ctx.getString(R.string.block_number)
                        RuleType.PREFIX -> ctx.getString(R.string.block_prefix)
                        RuleType.KEYWORD -> ctx.getString(R.string.block_keyword)
                        RuleType.REGEX -> ctx.getString(R.string.block_regex)
                    }
                    binding.tvRuleType.setTextColor(ContextCompat.getColor(ctx, R.color.accent_blue))
                    binding.tvRulePattern.text = rule.pattern
                    if (rule.note.isNotBlank()) {
                        binding.tvRuleNote.visibility = View.VISIBLE
                        binding.tvRuleNote.text = rule.note
                    } else {
                        binding.tvRuleNote.visibility = View.GONE
                    }
                    binding.switchRuleEnabled.visibility = View.VISIBLE
                    binding.switchRuleEnabled.setOnCheckedChangeListener(null)
                    binding.switchRuleEnabled.isChecked = rule.isEnabled
                    binding.switchRuleEnabled.setOnCheckedChangeListener { _, isChecked ->
                        onToggleRule(rule, isChecked)
                    }
                    binding.btnDeleteRule.setOnClickListener { onDeleteItem(item) }
                }

                is RuleListItem.WhitelistItem -> {
                    val entry = item.entry
                    binding.tvRuleType.text = when (entry.type) {
                        WhitelistType.NUMBER -> ctx.getString(R.string.whitelist_number)
                        WhitelistType.DOMAIN -> ctx.getString(R.string.whitelist_domain)
                    }
                    binding.tvRuleType.setTextColor(ContextCompat.getColor(ctx, R.color.safe_green))
                    binding.tvRulePattern.text = entry.value
                    if (entry.label.isNotBlank()) {
                        binding.tvRuleNote.visibility = View.VISIBLE
                        binding.tvRuleNote.text = entry.label
                    } else {
                        binding.tvRuleNote.visibility = View.GONE
                    }
                    binding.switchRuleEnabled.visibility = View.GONE
                    binding.btnDeleteRule.setOnClickListener { onDeleteItem(item) }
                }
            }
        }
    }
}
