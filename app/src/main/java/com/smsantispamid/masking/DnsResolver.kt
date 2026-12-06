package com.smsantispamid.masking

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.smsantispamid.data.DnsResolverMode
import com.smsantispamid.data.IpLookupDao
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Privacy-preserving DNS-over-HTTPS (DoH) resolver with:
 * - Direct offline GeoIP lookup for raw IPv4 URLs (zero network call)
 * - 24h Room cache + automatic offline fallback
 * - Secondary DoH failover (Cloudflare <-> Google) if primary fails
 */
class DnsResolver(
    private val context: Context,
    private val ipLookupDao: IpLookupDao,
    private val geoIpLookup: GeoIpLookup
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun resolveDomain(
        domain: String,
        mode: DnsResolverMode,
        forceRefresh: Boolean = false
    ): IpLookupResult? = withContext(Dispatchers.IO) {
        val cleanDomain = domain.trim().lowercase().removePrefix("www.")
        if (cleanDomain.isBlank()) return@withContext null

        // Direct offline GeoIP shortcut when URL host is already a raw IPv4 address
        if (UrlExtractor.isValidIpv4(cleanDomain)) {
            val geo = geoIpLookup.lookup(cleanDomain)
            val result = IpLookupResult(
                domain = cleanDomain,
                ipAddress = cleanDomain,
                country = geo.country,
                city = geo.city,
                isp = geo.isp,
                asn = geo.asn,
                status = if (geo.status == IpStatus.OFFICIAL) IpStatus.OFFICIAL else IpStatus.SUSPICIOUS,
                source = "Direct IP + GeoLite2 (Offline)",
                lookedUpAt = System.currentTimeMillis()
            )
            ipLookupDao.insert(result)
            return@withContext result
        }

        val cached = ipLookupDao.getByDomain(cleanDomain)
        val cacheFresh = cached != null &&
            (System.currentTimeMillis() - cached.lookedUpAt) < CACHE_TTL_MS

        if (cached != null && !forceRefresh && cacheFresh) {
            return@withContext cached
        }

        if (mode == DnsResolverMode.OFFLINE || !isNetworkAvailable()) {
            return@withContext cached
        }

        // Try primary DoH, then failover to secondary DoH if needed
        var resolvedSource = mode
        var resolvedIp = queryDohA(cleanDomain, mode)
        if (resolvedIp.isNullOrBlank()) {
            val fallbackMode = if (mode == DnsResolverMode.CLOUDFLARE) {
                DnsResolverMode.GOOGLE
            } else {
                DnsResolverMode.CLOUDFLARE
            }
            resolvedIp = queryDohA(cleanDomain, fallbackMode)
            if (!resolvedIp.isNullOrBlank()) {
                resolvedSource = fallbackMode
            }
        }

        if (resolvedIp.isNullOrBlank()) {
            return@withContext cached
        }

        val geo = geoIpLookup.lookup(resolvedIp)
        val status = refineIpStatus(cleanDomain, geo.status, geo.isp)

        val result = IpLookupResult(
            domain = cleanDomain,
            ipAddress = resolvedIp,
            country = geo.country,
            city = geo.city,
            isp = geo.isp,
            asn = geo.asn,
            status = status,
            source = when (resolvedSource) {
                DnsResolverMode.CLOUDFLARE -> "Cloudflare DoH + GeoLite2"
                DnsResolverMode.GOOGLE -> "Google DoH + GeoLite2"
                DnsResolverMode.OFFLINE -> "GeoLite2 Offline Cache"
            },
            lookedUpAt = System.currentTimeMillis()
        )
        ipLookupDao.insert(result)
        result
    }

    private fun queryDohA(domain: String, mode: DnsResolverMode): String? {
        val endpoint = when (mode) {
            DnsResolverMode.CLOUDFLARE -> "https://cloudflare-dns.com/dns-query"
            DnsResolverMode.GOOGLE -> "https://dns.google/resolve"
            DnsResolverMode.OFFLINE -> return null
        }

        return try {
            val url = endpoint.toHttpUrl().newBuilder()
                .addQueryParameter("name", domain)
                .addQueryParameter("type", "A")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)
                val answers = json.optJSONArray("Answer") ?: return null
                for (i in 0 until answers.length()) {
                    val item = answers.getJSONObject(i)
                    if (item.optInt("type") == 1) {
                        val data = item.optString("data")
                        if (UrlExtractor.isValidIpv4(data)) return data
                    }
                }
                null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "DoH lookup failed for $domain ($mode): ${t.message}")
            null
        }
    }

    private fun refineIpStatus(domain: String, geoStatus: IpStatus, isp: String): IpStatus {
        if (MaskingDetector.isOfficialBankDomain(domain)) {
            return IpStatus.OFFICIAL
        }
        val lowerIsp = isp.lowercase()
        if (geoStatus == IpStatus.SUSPICIOUS ||
            lowerIsp.contains("vps") ||
            lowerIsp.contains("digitalocean") ||
            lowerIsp.contains("vultr") ||
            lowerIsp.contains("contabo") ||
            lowerIsp.contains("hetzner") ||
            lowerIsp.contains("hosting")
        ) {
            return IpStatus.SUSPICIOUS
        }
        return geoStatus
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val TAG = "DnsResolver"
        private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
