package app.wisp.browser

import android.content.Context
import android.system.Os
import android.system.OsConstants
import org.json.JSONObject
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

fun Context.profiles(): List<Profile> {
    return try {
        val source = assets.open("android-display-profiles-filtered.json").bufferedReader().use { it.readText() }
        val items = JSONObject(source).getJSONArray("profiles")
        val ids = mutableSetOf<String>()
        List(items.length()) { index ->
            with(items.getJSONObject(index)) {
                val p = Profile(getString("id"), getInt("widthPx"), getInt("heightPx"),
                    getInt("densityDpi"), getDouble("density").toFloat())
                if (!ids.add(p.id) || p.id.isBlank() || p.width <= 0 || p.height <= p.width ||
                    p.dpi <= 0 || p.density * 160 != p.dpi.toFloat()) return emptyList()
                p
            }
        }
    } catch (_: IOException) { emptyList() } catch (_: JSONException) { emptyList() }
}

const val UNSUPPORTED_REGION = "不在一键配置支持的国家地区列表，无法一键配置"
val oneClickLanguages = mapOf(
    "CN" to "zh-CN", "JP" to "ja-JP", "KR" to "ko-KR", "SG" to "en-SG",
    "MY" to "ms-MY", "TH" to "th-TH", "VN" to "vi-VN", "ID" to "id-ID",
    "PH" to "fil-PH", "IN" to "hi-IN", "TR" to "tr-TR", "US" to "en-US",
    "CA" to "en-CA", "GB" to "en-GB", "DE" to "de-DE", "TW" to "zh-TW",
    "HK" to "zh-HK", "MO" to "zh-MO"
)

class Region(val country: String, val zone: String, val ip: String)

private const val REGION_TIMEOUT_MS = 30_000
const val REGION_ENDPOINT = "https://ipwho.is/?fields=success,ip,country_code,timezone"

fun lookupRegion(endpoint: String = REGION_ENDPOINT): Region? {
    val task = FutureTask { region(endpoint) }
    thread { task.run() }
    return try { task.get(REGION_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS) }
    catch (_: TimeoutException) { task.cancel(true); null }
}

fun region(endpoint: String): Region? {
    val client = URL(endpoint).openConnection() as HttpURLConnection
    return try {
        client.connectTimeout = REGION_TIMEOUT_MS
        client.readTimeout = REGION_TIMEOUT_MS
        client.instanceFollowRedirects = false
        client.useCaches = false
        val json = JSONObject(client.inputStream.bufferedReader().use { it.readText() })
        val ip = json.getString("ip")
        val code = json.getString("country_code")
        val zone = json.getJSONObject("timezone").getString("id")
        val family = if (':' in ip) OsConstants.AF_INET6 else OsConstants.AF_INET
        if (json.getBoolean("success") && code in Locale.getISOCountries() &&
            zone in ZoneId.getAvailableZoneIds() && Os.inet_pton(family, ip) != null)
            Region(code, zone, ip) else null
    } catch (_: IOException) { null } catch (_: JSONException) { null }
    finally { client.disconnect() }
}

fun locales(country: String): Array<String> {
    val tag = oneClickLanguages.getValue(country)
    // Gecko bundles Tagalog as tl and Traditional Chinese as zh-TW.
    return when (tag) {
        "fil-PH" -> arrayOf(tag, "fil", "tl")
        "zh-HK", "zh-MO" -> arrayOf(tag, "zh-TW", "zh")
        else -> arrayOf(tag, tag.substringBefore('-')).distinct().toTypedArray()
    }
}
