package com.smsantispamid.masking

import android.content.Context
import android.util.Log
import com.smsantispamid.model.IpStatus
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin MaxMind DB v2.0 (.mmdb) offline binary reader.
 * Reads bundled assets/GeoLite2-City.mmdb (~offline GeoIP) without network calls or telemetry.
 *
 * Graceful degradation: if .mmdb is missing or IP is outside mapped CIDRs, returns UNKNOWN safely.
 */
class GeoIpLookup(private val context: Context) {

    data class GeoIpRecord(
        val country: String,
        val city: String,
        val isp: String,
        val asn: String,
        val status: IpStatus
    )

    private var dbBytes: ByteArray? = null
    private var nodeCount: Int = 0
    private var recordSizeBits: Int = 24
    private var nodeByteSize: Int = 6
    private var searchTreeSize: Int = 0
    private var dataSectionStart: Int = 0

    init {
        loadDatabase()
    }

    private fun loadDatabase() {
        try {
            val bytes = context.assets.open(MMDB_ASSET).use { it.readBytes() }
            val markerIdx = findMarker(bytes)
            if (markerIdx < 0) {
                Log.w(TAG, "MaxMind metadata marker not found")
                return
            }
            val metaStart = markerIdx + METADATA_MARKER.size
            val metaObj = decodeValue(bytes, metaStart, metaStart).first as? Map<*, *> ?: return

            nodeCount = (metaObj["node_count"] as? Number)?.toInt() ?: return
            recordSizeBits = (metaObj["record_size"] as? Number)?.toInt() ?: 24
            if (recordSizeBits != 24) {
                Log.w(TAG, "Unsupported MMDB record_size: $recordSizeBits")
                return
            }
            nodeByteSize = (recordSizeBits / 4) // 2 records * 3 bytes = 6 bytes
            searchTreeSize = nodeCount * nodeByteSize
            dataSectionStart = searchTreeSize + 16
            dbBytes = bytes
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load offline GeoIP .mmdb: ${t.message}")
            dbBytes = null
        }
    }

    fun lookup(ipAddress: String): GeoIpRecord {
        val bytes = dbBytes ?: return unknownRecord()
        val addrBytes = try {
            val inet = InetAddress.getByName(ipAddress)
            if (inet is Inet4Address) inet.address else return unknownRecord()
        } catch (_: Exception) {
            return unknownRecord()
        }

        if (nodeCount <= 0 || dataSectionStart >= bytes.size) return unknownRecord()

        var node = 0
        for (bitPos in 0 until 32) {
            val byteIndex = bitPos / 8
            val bitIndex = 7 - (bitPos % 8)
            val bit = (addrBytes[byteIndex].toInt() shr bitIndex) and 1
            val recordOffset = node * nodeByteSize + (bit * 3)
            if (recordOffset + 3 > searchTreeSize) return unknownRecord()

            val recordVal = ((bytes[recordOffset].toInt() and 0xFF) shl 16) or
                ((bytes[recordOffset + 1].toInt() and 0xFF) shl 8) or
                (bytes[recordOffset + 2].toInt() and 0xFF)

            if (recordVal == nodeCount) {
                return unknownRecord()
            } else if (recordVal > nodeCount) {
                val dataOffset = (recordVal - nodeCount - 16) + dataSectionStart
                if (dataOffset < dataSectionStart || dataOffset >= bytes.size) {
                    return unknownRecord()
                }
                return parseCityRecord(bytes, dataOffset)
            } else {
                node = recordVal
            }
        }
        return unknownRecord()
    }

    private fun parseCityRecord(bytes: ByteArray, offset: Int): GeoIpRecord {
        val decoded = decodeValue(bytes, offset, dataSectionStart).first as? Map<*, *>
            ?: return unknownRecord()

        val countryMap = decoded["country"] as? Map<*, *>
        val country = (countryMap?.get("iso_code") as? String) ?: "Unknown"

        val cityMap = decoded["city"] as? Map<*, *>
        val cityNames = cityMap?.get("names") as? Map<*, *>
        val city = (cityNames?.get("en") as? String) ?: ""

        val traits = decoded["traits"] as? Map<*, *>
        val isp = (traits?.get("isp") as? String) ?: "Unknown ISP"
        val asOrg = (traits?.get("autonomous_system_organization") as? String) ?: ""
        val asn = asOrg.substringBefore(' ').takeIf { it.startsWith("AS") } ?: "AS?"
        val riskStr = (traits?.get("risk_category") as? String)?.lowercase() ?: "unknown"

        val status = when (riskStr) {
            "official" -> IpStatus.OFFICIAL
            "suspicious" -> IpStatus.SUSPICIOUS
            else -> IpStatus.UNKNOWN
        }

        return GeoIpRecord(
            country = country,
            city = city,
            isp = isp,
            asn = asn,
            status = status
        )
    }

    private fun decodeValue(bytes: ByteArray, pos: Int, baseDataOffset: Int): Pair<Any?, Int> {
        if (pos >= bytes.size) return Pair(null, pos)
        val ctrl = bytes[pos].toInt() and 0xFF
        var type = ctrl shr 5
        var size = ctrl and 0x1F
        var cursor = pos + 1

        if (type == 0) {
            if (cursor >= bytes.size) return Pair(null, cursor)
            type = (bytes[cursor].toInt() and 0xFF) + 7
            cursor++
        }

        if (type != 1) { // Pointer does not use extended size
            when (size) {
                29 -> {
                    size = 29 + (bytes[cursor].toInt() and 0xFF)
                    cursor++
                }
                30 -> {
                    size = 285 + (((bytes[cursor].toInt() and 0xFF) shl 8) or (bytes[cursor + 1].toInt() and 0xFF))
                    cursor += 2
                }
                31 -> {
                    size = 65821 + (((bytes[cursor].toInt() and 0xFF) shl 16) or
                        ((bytes[cursor + 1].toInt() and 0xFF) shl 8) or
                        (bytes[cursor + 2].toInt() and 0xFF))
                    cursor += 3
                }
            }
        }

        return when (type) {
            1 -> { // Pointer
                val ptrSize = (ctrl shr 3) and 0x3
                val valBits = ctrl and 0x7
                var ptrOffset = 0
                when (ptrSize) {
                    0 -> {
                        ptrOffset = (valBits shl 8) or (bytes[cursor].toInt() and 0xFF)
                        cursor++
                    }
                    1 -> {
                        ptrOffset = ((valBits shl 16) or
                            ((bytes[cursor].toInt() and 0xFF) shl 8) or
                            (bytes[cursor + 1].toInt() and 0xFF)) + 2048
                        cursor += 2
                    }
                    2 -> {
                        ptrOffset = ((valBits shl 24) or
                            ((bytes[cursor].toInt() and 0xFF) shl 16) or
                            ((bytes[cursor + 1].toInt() and 0xFF) shl 8) or
                            (bytes[cursor + 2].toInt() and 0xFF)) + 526336
                        cursor += 3
                    }
                    else -> {
                        ptrOffset = ((bytes[cursor].toInt() and 0xFF) shl 24) or
                            ((bytes[cursor + 1].toInt() and 0xFF) shl 16) or
                            ((bytes[cursor + 2].toInt() and 0xFF) shl 8) or
                            (bytes[cursor + 3].toInt() and 0xFF)
                        cursor += 4
                    }
                }
                val target = decodeValue(bytes, baseDataOffset + ptrOffset, baseDataOffset).first
                Pair(target, cursor)
            }
            2 -> { // UTF-8 String
                val end = (cursor + size).coerceAtMost(bytes.size)
                val str = String(bytes, cursor, end - cursor, StandardCharsets.UTF_8)
                Pair(str, end)
            }
            5, 6 -> { // uint16 / uint32
                var value = 0L
                for (i in 0 until size) {
                    if (cursor + i < bytes.size) {
                        value = (value shl 8) or (bytes[cursor + i].toInt() and 0xFF).toLong()
                    }
                }
                Pair(value, cursor + size)
            }
            7 -> { // Map
                val map = LinkedHashMap<String, Any?>(size)
                for (i in 0 until size) {
                    val (k, nextCursor) = decodeValue(bytes, cursor, baseDataOffset)
                    val (v, afterVal) = decodeValue(bytes, nextCursor, baseDataOffset)
                    cursor = afterVal
                    if (k is String) map[k] = v
                }
                Pair(map, cursor)
            }
            11 -> { // Array
                val list = ArrayList<Any?>(size)
                for (i in 0 until size) {
                    val (item, nextCursor) = decodeValue(bytes, cursor, baseDataOffset)
                    cursor = nextCursor
                    list.add(item)
                }
                Pair(list, cursor)
            }
            else -> Pair(null, cursor + size)
        }
    }

    private fun findMarker(bytes: ByteArray): Int {
        val start = (bytes.size - 128 * 1024).coerceAtLeast(0)
        for (i in bytes.size - METADATA_MARKER.size downTo start) {
            var match = true
            for (j in METADATA_MARKER.indices) {
                if (bytes[i + j] != METADATA_MARKER[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
        }
        return -1
    }

    private fun unknownRecord() = GeoIpRecord(
        country = "Unknown",
        city = "",
        isp = "Unknown",
        asn = "AS?",
        status = IpStatus.UNKNOWN
    )

    companion object {
        private const val TAG = "GeoIpLookup"
        private const val MMDB_ASSET = "GeoLite2-City.mmdb"
        private val METADATA_MARKER = byteArrayOf(
            0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte(),
            'M'.code.toByte(), 'a'.code.toByte(), 'x'.code.toByte(),
            'M'.code.toByte(), 'i'.code.toByte(), 'n'.code.toByte(),
            'd'.code.toByte(), '.'.code.toByte(), 'c'.code.toByte(),
            'o'.code.toByte(), 'm'.code.toByte()
        )
    }
}
