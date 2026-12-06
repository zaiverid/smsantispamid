package com.smsantispamid.ai

import android.content.Context
import android.util.Log
import com.smsantispamid.model.ClassifierResult
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Calendar
import kotlin.math.exp

/**
 * On-device offline spam classifier powered by TensorFlow Lite (spam_classifier.tflite).
 *
 * CRITICAL DESIGN:
 * 1. Extracts 16 normalized behavioral + lexical features from the SMS (sender, URLs,
 *    multi-language spam keywords, urgency/OTP, time of day, burst frequency).
 * 2. Runs inference via TFLite Interpreter when the model asset and native runtime are available.
 * 3. Gracefully falls back to the identical calibrated logistic weights in pure Kotlin if the
 *    model file is missing/corrupted or running in a host JVM unit test without native JNI.
 */
class SpamClassifier(private val context: Context) {

    private var interpreter: Interpreter? = null

    init {
        loadModelSafely()
    }

    private fun loadModelSafely() {
        try {
            val afd = context.assets.openFd(MODEL_FILENAME)
            FileInputStream(afd.fileDescriptor).use { fis ->
                val buffer = fis.channel.map(
                    FileChannel.MapMode.READ_ONLY,
                    afd.startOffset,
                    afd.declaredLength
                )
                val options = Interpreter.Options().apply {
                    numThreads = 2
                }
                interpreter = Interpreter(buffer, options)
            }
        } catch (t: Throwable) {
            // Graceful fallback when model asset is absent or native TFLite JNI is unavailable
            Log.w(TAG, "TFLite interpreter unavailable, using calibrated Kotlin fallback: ${t.message}")
            interpreter = null
        }
    }

    fun classify(
        sender: String,
        body: String,
        timestampMs: Long,
        recentCountFromSender: Int,
        isKnownContact: Boolean,
        hasUrl: Boolean,
        hasShortenerUrl: Boolean,
        hasBankImpersonation: Boolean
    ): ClassifierResult {
        val features = extractFeatures(
            sender = sender,
            body = body,
            timestampMs = timestampMs,
            recentCountFromSender = recentCountFromSender,
            isKnownContact = isKnownContact,
            hasUrl = hasUrl,
            hasShortenerUrl = hasShortenerUrl,
            hasBankImpersonation = hasBankImpersonation
        )

        val signals = buildSignalsList(features)
        var usedTflite = false
        val logit: Float = interpreter?.let { tflite ->
            try {
                val input = arrayOf(features)
                val output = Array(1) { FloatArray(1) }
                tflite.run(input, output)
                usedTflite = true
                output[0][0]
            } catch (t: Throwable) {
                Log.w(TAG, "TFLite inference error, falling back: ${t.message}")
                computeFallbackLogit(features)
            }
        } ?: computeFallbackLogit(features)

        val probability = 1.0 / (1.0 + exp(-logit.toDouble()))
        val score = (probability * 100.0).toInt().coerceIn(0, 100)
        return ClassifierResult(
            score = score,
            usedTflite = usedTflite,
            signals = signals
        )
    }

    /**
     * Builds the exact 16-element feature vector expected by spam_classifier.tflite.
     */
    fun extractFeatures(
        sender: String,
        body: String,
        timestampMs: Long,
        recentCountFromSender: Int,
        isKnownContact: Boolean,
        hasUrl: Boolean,
        hasShortenerUrl: Boolean,
        hasBankImpersonation: Boolean
    ): FloatArray {
        val lower = body.lowercase()
        val f = FloatArray(16)

        // [0] unknown_sender
        f[0] = if (!isKnownContact) 1f else 0f
        // [1] has_url
        f[1] = if (hasUrl) 1f else 0f
        // [2] url_shortener
        f[2] = if (hasShortenerUrl) 1f else 0f

        // [3] promo / prize keywords (EN, ID, RU, MS, AR)
        val promoMatches = PROMO_KEYWORDS.count { lower.contains(it) }
        f[3] = (promoMatches / 2f).coerceAtMost(1f)

        // [4] urgency / OTP / PIN keywords
        val urgencyMatches = URGENCY_OTP_KEYWORDS.count { lower.contains(it) }
        f[4] = (urgencyMatches / 2f).coerceAtMost(1f)

        // [5] gambling / illegal loan ("pinjol", "slot", "gacor", "casino")
        val gamblingMatches = GAMBLING_LOAN_KEYWORDS.count { lower.contains(it) }
        f[5] = (gamblingMatches / 2f).coerceAtMost(1f)

        // [6] bank impersonation signal
        f[6] = if (hasBankImpersonation) 1f else 0f

        // [7] uppercase ratio
        val letters = body.count { it.isLetter() }
        val upper = body.count { it.isUpperCase() }
        f[7] = if (letters > 0) (upper.toFloat() / letters).coerceIn(0f, 1f) else 0f

        // [8] digit ratio
        f[8] = if (body.isNotEmpty()) (body.count { it.isDigit() }.toFloat() / body.length).coerceIn(0f, 1f) else 0f

        // [9] exclamation marks normalized
        f[9] = (body.count { it == '!' } / 3f).coerceAtMost(1f)

        // [10] message length normalized (up to 320 chars)
        f[10] = (body.length / 320f).coerceAtMost(1f)

        // [11] midnight hour (00:00 - 04:59)
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        f[11] = if (hour in 0..4) 1f else 0f

        // [12] burst frequency (>= 3 messages in recent window)
        f[12] = ((recentCountFromSender - 1).coerceAtLeast(0) / 4f).coerceAtMost(1f)

        // [13] suspicious prefix (e.g. non-standard long sender or premium 08xx/8xxx)
        val normalizedSender = sender.trim()
        f[13] = if (normalizedSender.startsWith("+628") || normalizedSender.length > 13 ||
            normalizedSender.startsWith("0809") || normalizedSender.startsWith("+79")
        ) 1f else 0f

        // [14] currency / prize amount mention
        f[14] = if (CURRENCY_REGEX.containsMatchIn(lower)) 1f else 0f

        // [15] known contact inverse protective signal
        f[15] = if (isKnownContact) 1f else 0f

        return f
    }

    private fun computeFallbackLogit(features: FloatArray): Float {
        var sum = FALLBACK_BIAS
        for (i in features.indices) {
            sum += features[i] * FALLBACK_WEIGHTS[i]
        }
        return sum
    }

    private fun buildSignalsList(f: FloatArray): List<String> {
        val signals = mutableListOf<String>()
        if (f[1] > 0f) signals.add("url")
        if (f[2] > 0f) signals.add("url_shortener")
        if (f[3] > 0f) signals.add("promo_keyword")
        if (f[4] > 0f) signals.add("otp_urgency")
        if (f[5] > 0f) signals.add("gambling_loan")
        if (f[6] > 0f) signals.add("bank_impersonation")
        if (f[11] > 0f) signals.add("midnight_hour")
        if (f[12] > 0.25f) signals.add("burst_frequency")
        return signals
    }

    fun close() {
        try {
            interpreter?.close()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "SpamClassifier"
        private const val MODEL_FILENAME = "spam_classifier.tflite"

        private val FALLBACK_WEIGHTS = floatArrayOf(
            0.65f, 1.15f, 1.35f, 1.85f, 1.75f, 2.10f, 1.45f, 0.70f,
            0.35f, 0.65f, 0.25f, 0.85f, 1.25f, 0.90f, 0.95f, -2.20f
        )
        private const val FALLBACK_BIAS = -1.85f

        private val PROMO_KEYWORDS = listOf(
            "promo", "menang", "undian", "hadiah", "selamat", "klaim", "gratis", "diskon",
            "winner", "lottery", "congratulations", "claim", "free", "prize", "bonus",
            "акция", "выигрыш", "розыгрыш", "приз", "бесплатно",
            "promosi", "cabutan", "percuma",
            "عرض", "فائز", "جائزة", "مجانا", "سحب"
        )

        private val URGENCY_OTP_KEYWORDS = listOf(
            "otp", "pin", "verifikasi", "blokir", "terblokir", "segera", "kedaluwarsa",
            "verify", "suspended", "urgent", "expire", "password", "cvv",
            "подтвердите", "заблокирован", "срочно", "пин",
            "sahkan", "disekat",
            "تأكيد", "عاجل", "محظور", "الرمز"
        )

        private val GAMBLING_LOAN_KEYWORDS = listOf(
            "slot", "gacor", "maxwin", "judol", "togel", "casino", "pinjol", "dana cepat",
            "tanpa jaminan", "jackpot", "betting", "loan approved",
            "казино", "ставки", "займ", "кредит без",
            "pinjaman"
        )

        private val CURRENCY_REGEX = Regex("""(rp\.?\s?\d+|\$\s?\d+|usd\s?\d+|juta|million|руб)""")
    }
}
