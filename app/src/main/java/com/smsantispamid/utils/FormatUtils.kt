package com.smsantispamid.utils

import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/**
 * Locale-aware date and number formatting helpers.
 */
object FormatUtils {

    fun formatDateTime(timestampMs: Long, locale: Locale = Locale.getDefault()): String {
        val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
        return formatter.format(Date(timestampMs))
    }

    fun formatDate(timestampMs: Long, locale: Locale = Locale.getDefault()): String {
        val formatter = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
        return formatter.format(Date(timestampMs))
    }

    fun formatNumber(value: Int, locale: Locale = Locale.getDefault()): String {
        return NumberFormat.getInstance(locale).format(value)
    }
}
