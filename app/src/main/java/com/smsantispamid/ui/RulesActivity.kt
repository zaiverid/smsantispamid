package com.smsantispamid.ui

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.tabs.TabLayout
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityRulesBinding
import com.smsantispamid.databinding.DialogAddRuleBinding
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SpamRule
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType
import com.smsantispamid.sms.RuleEngine
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class RulesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRulesBinding
    private lateinit var adapter: RuleAdapter

    private var currentTab = 0 // 0 = Blocking Rules, 1 = Whitelist
    private var rulesList: List<SpamRule> = emptyList()
    private var whitelistEntries: List<WhitelistEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRulesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val app = application as SmsAntiSpamApp

        adapter = RuleAdapter(
            onToggleRule = { rule, enabled ->
                lifecycleScope.launch {
                    app.database.ruleDao().update(rule.copy(isEnabled = enabled))
                }
            },
            onDeleteItem = { item ->
                lifecycleScope.launch {
                    when (item) {
                        is RuleListItem.RuleItem -> app.database.ruleDao().deleteById(item.rule.id)
                        is RuleListItem.WhitelistItem -> app.database.whitelistDao().deleteById(item.entry.id)
                    }
                }
            }
        )

        binding.recyclerRules.layoutManager = LinearLayoutManager(this)
        binding.recyclerRules.adapter = adapter

        binding.tabRules.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                currentTab = tab.position
                binding.layoutBlockUnknown.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
                renderList()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        lifecycleScope.launch {
            val settings = app.settingsPreferences.getSnapshot()
            binding.switchBlockUnknown.isChecked = settings.blockAllUnknown
            binding.switchBlockUnknown.setOnCheckedChangeListener { _, isChecked ->
                lifecycleScope.launch {
                    app.settingsPreferences.setBlockAllUnknown(isChecked)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    app.database.ruleDao().observeAll(),
                    app.database.whitelistDao().observeAll()
                ) { rules, whitelist ->
                    Pair(rules, whitelist)
                }.collect { (rules, whitelist) ->
                    rulesList = rules
                    whitelistEntries = whitelist
                    renderList()
                }
            }
        }

        binding.fabAddRule.setOnClickListener {
            if (currentTab == 0) showAddRuleDialog() else showAddWhitelistDialog()
        }
    }

    private fun renderList() {
        val items: List<RuleListItem> = if (currentTab == 0) {
            rulesList.map { RuleListItem.RuleItem(it) }
        } else {
            whitelistEntries.map { RuleListItem.WhitelistItem(it) }
        }
        adapter.submitList(items)

        if (items.isEmpty()) {
            binding.tvEmptyRules.visibility = View.VISIBLE
            binding.tvEmptyRules.text = if (currentTab == 0) {
                getString(R.string.empty_rules)
            } else {
                getString(R.string.empty_whitelist)
            }
        } else {
            binding.tvEmptyRules.visibility = View.GONE
        }
    }

    private fun showAddRuleDialog() {
        val dialogBinding = DialogAddRuleBinding.inflate(layoutInflater)
        val types = listOf(
            getString(R.string.block_number),
            getString(R.string.block_prefix),
            getString(R.string.block_keyword),
            getString(R.string.block_regex)
        )
        dialogBinding.spinnerRuleType.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, types)

        AlertDialog.Builder(this)
            .setTitle(R.string.add_rule)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val pattern = dialogBinding.etRulePattern.text?.toString()?.trim().orEmpty()
                val note = dialogBinding.etRuleNote.text?.toString()?.trim().orEmpty()
                if (pattern.isEmpty()) return@setPositiveButton

                val type = when (dialogBinding.spinnerRuleType.selectedItemPosition) {
                    0 -> RuleType.NUMBER
                    1 -> RuleType.PREFIX
                    2 -> RuleType.KEYWORD
                    else -> RuleType.REGEX
                }

                if (type == RuleType.REGEX && !RuleEngine.isValidRegex(pattern)) {
                    Toast.makeText(this, R.string.rule_invalid_regex, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val app = application as SmsAntiSpamApp
                lifecycleScope.launch {
                    app.database.ruleDao().insert(
                        SpamRule(type = type, pattern = pattern, note = note)
                    )
                    Toast.makeText(this@RulesActivity, R.string.rule_added, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddWhitelistDialog() {
        val dialogBinding = DialogAddRuleBinding.inflate(layoutInflater)
        val types = listOf(
            getString(R.string.whitelist_number),
            getString(R.string.whitelist_domain)
        )
        dialogBinding.spinnerRuleType.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, types)

        AlertDialog.Builder(this)
            .setTitle(R.string.whitelist)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val value = dialogBinding.etRulePattern.text?.toString()?.trim().orEmpty()
                val label = dialogBinding.etRuleNote.text?.toString()?.trim().orEmpty()
                if (value.isEmpty()) return@setPositiveButton

                val type = if (dialogBinding.spinnerRuleType.selectedItemPosition == 0) {
                    WhitelistType.NUMBER
                } else {
                    WhitelistType.DOMAIN
                }
                val app = application as SmsAntiSpamApp
                lifecycleScope.launch {
                    app.database.whitelistDao().insert(
                        WhitelistEntry(value = value, type = type, label = label)
                    )
                    Toast.makeText(this@RulesActivity, R.string.whitelist_added, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
