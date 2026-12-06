package com.smsantispamid.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.smsantispamid.data.WhitelistDao
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType

/**
 * Checks whether a sender or domain is trusted (whitelist or device contacts),
 * and handles auto-whitelisting when the user replies to or sends an SMS.
 */
class WhitelistManager(
    private val context: Context,
    private val whitelistDao: WhitelistDao
) {

    suspend fun isSenderWhitelisted(sender: String): Boolean {
        val entries = whitelistDao.getByType(WhitelistType.NUMBER)
        val normSender = normalizeForMatch(sender)
        val hit = entries.any { entry ->
            val normEntry = normalizeForMatch(entry.value)
            entry.value.equals(sender, ignoreCase = true) ||
                (normSender.isNotEmpty() && normSender == normEntry)
        }
        return hit || isInDeviceContacts(sender)
    }

    suspend fun isDomainWhitelisted(domain: String): Boolean {
        val lower = domain.lowercase().removePrefix("www.")
        val entries = whitelistDao.getByType(WhitelistType.DOMAIN)
        return entries.any { entry ->
            val target = entry.value.lowercase().removePrefix("www.")
            lower == target || lower.endsWith(".$target")
        }
    }

    suspend fun autoWhitelistNumber(number: String, label: String = "Replied") {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return
        val existing = whitelistDao.getByType(WhitelistType.NUMBER)
        val alreadyExists = existing.any {
            normalizeForMatch(it.value) == normalizeForMatch(trimmed)
        }
        if (!alreadyExists) {
            whitelistDao.insert(
                WhitelistEntry(
                    value = trimmed,
                    type = WhitelistType.NUMBER,
                    label = label,
                    isAutoAdded = true
                )
            )
        }
    }

    fun isInDeviceContacts(phoneNumber: String): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (phoneNumber.isBlank() || phoneNumber.none { it.isDigit() }) {
            return false
        }
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun normalizeForMatch(phone: String): String {
            val digits = phone.filter { it.isDigit() }
            if (digits.isEmpty()) return phone.trim().lowercase()
            return if (digits.length > 9) digits.takeLast(9) else digits
        }
    }
}
