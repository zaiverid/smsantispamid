package com.smsantispamid.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityLanguageBinding
import com.smsantispamid.utils.LocaleHelper
import kotlinx.coroutines.launch

/**
 * In-app language switcher powered by AppCompatDelegate.setApplicationLocales().
 */
class LanguageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLanguageBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLanguageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val currentTag = LocaleHelper.getCurrentLanguageTag()
        val checkedId = when (currentTag) {
            "in" -> R.id.rbIndonesian
            "ru" -> R.id.rbRussian
            "ms" -> R.id.rbMalay
            "ar" -> R.id.rbArabic
            else -> R.id.rbEnglish
        }
        binding.radioGroupLanguages.check(checkedId)

        binding.radioGroupLanguages.setOnCheckedChangeListener { _, id ->
            val selectedTag = when (id) {
                R.id.rbIndonesian -> "in"
                R.id.rbRussian -> "ru"
                R.id.rbMalay -> "ms"
                R.id.rbArabic -> "ar"
                else -> "en"
            }
            val app = application as SmsAntiSpamApp
            lifecycleScope.launch {
                app.settingsPreferences.setLanguageTag(selectedTag)
            }
            LocaleHelper.applyLocale(selectedTag)
            finish()
        }
    }
}
