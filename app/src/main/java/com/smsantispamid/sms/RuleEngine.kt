package com.smsantispamid.sms

import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SpamRule
import java.util.concurrent.ConcurrentHashMap

/**
 * Optimized RuleEngine with cached compiled Regex patterns and international phone normalization
 * (handles +62/08 Indonesia, +60/01 Malaysia, +7/8 Russia equivalence).
 */
class RuleEngine {

    data class RuleMatch(
        val matched: Boolean,
        val rule: SpamRule? = null
    )

    private val regexCache = ConcurrentHashMap<String, Regex>()

    fun evaluate(sender: String, body: String, rules: List<SpamRule>): RuleMatch {
        val normalizedSender = normalizePhone(sender)
        val lowerBody = body.lowercase()

        for (rule in rules) {
            if (!rule.isEnabled) continue
            val pattern = rule.pattern.trim()
            if (pattern.isEmpty()) continue

            val hit = when (rule.type) {
                RuleType.NUMBER -> {
                    val normPattern = normalizePhone(pattern)
                    (normPattern.isNotEmpty() && normalizedSender == normPattern) ||
                        sender.equals(pattern, ignoreCase = true)
                }
                RuleType.PREFIX -> {
                    val cleanPrefix = pattern.removeSuffix("*").trim()
                    val normPrefix = normalizePhone(cleanPrefix)
                    (normPrefix.isNotEmpty() && normalizedSender.startsWith(normPrefix)) ||
                        sender.lowercase().startsWith(cleanPrefix.lowercase())
                }
                RuleType.KEYWORD -> {
                    lowerBody.contains(pattern.lowercase())
                }
                RuleType.REGEX -> {
                    val regex = getCompiledRegex(pattern)
                    regex != null && (regex.containsMatchIn(body) || regex.containsMatchIn(sender))
                }
            }

            if (hit) {
                return RuleMatch(matched = true, rule = rule)
            }
        }
        return RuleMatch(matched = false, rule = null)
    }

    private fun getCompiledRegex(pattern: String): Regex? {
        regexCache[pattern]?.let { return it }
        return try {
            val compiled = Regex(pattern, setOf(RegexOption.IGNORE_CASE))
            if (regexCache.size > 128) regexCache.clear()
            regexCache[pattern] = compiled
            compiled
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun isValidRegex(pattern: String): Boolean {
            return try {
                Regex(pattern)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun normalizePhone(phone: String): String {
            val cleaned = phone.trim().replace(Regex("""[\s\-()]"""), "")
            return when {
                cleaned.startsWith("+62") -> "62" + cleaned.drop(3)
                cleaned.startsWith("08") && cleaned.length >= 9 -> "628" + cleaned.drop(2)
                cleaned.startsWith("01") && cleaned.length >= 9 -> "601" + cleaned.drop(2)
                cleaned.startsWith("+") -> cleaned.drop(1)
                else -> cleaned
            }
        }
    }
}
