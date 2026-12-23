package io.github.xiiiblue.hivemobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal object MapNavigation {
    private const val AMAP_PACKAGE = "com.autonavi.minimap"
    private const val BAIDU_PACKAGE = "com.baidu.BaiduMap"
    private const val QQMAP_PACKAGE = "com.tencent.map"

    fun availableApps(context: Context): JSONArray {
        val pm = context.packageManager
        val result = JSONArray()
        if (isPackageInstalled(pm, AMAP_PACKAGE)) result.put("amap")
        if (isPackageInstalled(pm, BAIDU_PACKAGE)) result.put("baidu")
        if (isPackageInstalled(pm, QQMAP_PACKAGE)) result.put("qqmap")
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
        if (geoIntent.resolveActivity(pm) != null) result.put("system")
        return result
    }

    fun open(context: Context, payload: JSONObject?): Boolean {
        if (payload == null) return false
        val intent = buildIntent(payload) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun buildIntent(payload: JSONObject): Intent? {
        val app = payload.optString("app", "")
        val gcjLat = finiteCoordinate(payload, "gcjLat", -90.0, 90.0) ?: return null
        val gcjLng = finiteCoordinate(payload, "gcjLng", -180.0, 180.0) ?: return null
        val bdLat = finiteCoordinate(payload, "bdLat", -90.0, 90.0) ?: return null
        val bdLng = finiteCoordinate(payload, "bdLng", -180.0, 180.0) ?: return null
        val rawName = payload.optString("name", "目的地")
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .trim()
        val name = (if (rawName.isEmpty()) "目的地" else rawName).take(120)
        val mode = payload.optString("mode", "drive")
        if (mode !in setOf("drive", "walk", "ride", "transit")) return null

        val uri: Uri
        var targetPackage: String? = null
        when (app) {
            "amap" -> {
                val tValue = when (mode) {
                    "transit" -> "1"
                    "walk" -> "2"
                    "ride" -> "3"
                    else -> "0"
                }
                uri = Uri.Builder()
                    .scheme("amapuri")
                    .authority("route")
                    .appendPath("plan")
                    .appendPath("")
                    .appendQueryParameter("sourceApplication", "HiveMobile")
                    .appendQueryParameter("dlat", formatCoord(gcjLat))
                    .appendQueryParameter("dlon", formatCoord(gcjLng))
                    .appendQueryParameter("dname", name)
                    .appendQueryParameter("dev", "0")
                    .appendQueryParameter("t", tValue)
                    .build()
                targetPackage = AMAP_PACKAGE
            }
            "baidu" -> {
                val baiduMode = when (mode) {
                    "walk" -> "walking"
                    "ride" -> "riding"
                    "transit" -> "transit"
                    else -> "driving"
                }
                uri = Uri.Builder()
                    .scheme("baidumap")
                    .authority("map")
                    .appendPath("direction")
                    .appendQueryParameter("destination", "name:$name|latlng:${formatCoord(bdLat)},${formatCoord(bdLng)}")
                    .appendQueryParameter("coord_type", "bd09ll")
                    .appendQueryParameter("mode", baiduMode)
                    .appendQueryParameter("src", "andr.hive.mobile")
                    .build()
                targetPackage = BAIDU_PACKAGE
            }
            "qqmap" -> {
                val qqType = when (mode) {
                    "walk" -> "walk"
                    "ride" -> "bike"
                    "transit" -> "bus"
                    else -> "drive"
                }
                uri = Uri.Builder()
                    .scheme("qqmap")
                    .authority("map")
                    .appendPath("routeplan")
                    .appendQueryParameter("type", qqType)
                    .appendQueryParameter("to", name)
                    .appendQueryParameter("tocoord", "${formatCoord(gcjLat)},${formatCoord(gcjLng)}")
                    .appendQueryParameter("referer", "HiveMobile")
                    .build()
                targetPackage = QQMAP_PACKAGE
            }
            "system" -> {
                val coord = "${formatCoord(gcjLat)},${formatCoord(gcjLng)}"
                uri = Uri.parse("geo:$coord?q=${Uri.encode("$coord($name)")}")
            }
            else -> return null
        }
        return Intent(Intent.ACTION_VIEW, uri).apply {
            if (targetPackage != null) setPackage(targetPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)

    private fun finiteCoordinate(payload: JSONObject, key: String, min: Double, max: Double): Double? {
        if (!payload.has(key) || payload.isNull(key)) return null
        val value = payload.optDouble(key, Double.NaN)
        return if (value.isFinite() && value in min..max) value else null
    }

    private fun formatCoord(value: Double): String = String.format(Locale.US, "%.6f", value)
}
