package io.github.xiiiblue.hivemobile

import java.net.URLEncoder
import java.util.Locale

internal class MapRoute private constructor(val uri: String, val targetPackage: String? = null) {
    companion object {
        private val fields = setOf("app", "gcjLat", "gcjLng", "bdLat", "bdLng", "name", "mode")
        private fun coordinate(value: Any?, max: Double): String? {
            val number = (value as? Number)?.toDouble() ?: return null
            if (!number.isFinite() || number !in -max..max) return null
            return String.format(Locale.US, "%.6f", number)
        }

        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        fun from(payload: Map<String, Any?>): MapRoute? {
            if (!fields.containsAll(payload.keys)) return null
            val lat = coordinate(payload["gcjLat"], 90.0) ?: return null
            val lng = coordinate(payload["gcjLng"], 180.0) ?: return null
            val bdLat = coordinate(payload["bdLat"], 90.0) ?: return null
            val bdLng = coordinate(payload["bdLng"], 180.0) ?: return null
            val raw = payload.getOrDefault("name", "") as? String ?: return null
            if (raw.length > 120) return null
            val name = raw.trim().ifEmpty { "目的地" }.replace(Regex("[\\r\\n\\t]+"), " ")
                .replace('|', '｜').replace(',', '，')
            val mode = payload.getOrDefault("mode", "drive") as? String ?: return null
            val index = listOf("drive", "transit", "walk", "ride").indexOf(mode)
            if (index < 0) return null
            val baidu = listOf("driving", "transit", "walking", "riding")[index]
            val qq = listOf("drive", "bus", "walk", "bike")[index]
            val amap = listOf("car", "bus", "walk", "ride")[index]
            val qqQuery = "type=$qq&to=${encode(name)}&tocoord=$lat,$lng&referer=HiveMobile"
            val destination = encode("name:$name|latlng:$bdLat,$bdLng")
            val baiduQuery = "destination=$destination&coord_type=bd09ll&mode=$baidu"
            return when (payload["app"]) {
                "amap" -> MapRoute("amapuri://route/plan/?sourceApplication=HiveMobile&dlat=$lat&dlon=$lng" +
                    "&dname=${encode(name)}&dev=0&t=$index", "com.autonavi.minimap")
                "baidu" -> MapRoute("baidumap://map/direction?$baiduQuery&src=andr.hive.mobile", "com.baidu.BaiduMap")
                "qqmap" -> MapRoute("qqmap://map/routeplan?$qqQuery", "com.tencent.map")
                "system" -> MapRoute("geo:$lat,$lng?q=${encode("$lat,$lng($name)")}")
                "web-amap" -> MapRoute("https://uri.amap.com/navigation?to=$lng,$lat,${encode(name)}" +
                    "&mode=$amap&coordinate=gaode&callnative=0")
                "web-baidu" -> MapRoute("https://api.map.baidu.com/direction?$baiduQuery&output=html&src=webapp.hive.mobile")
                "web-qqmap" -> MapRoute("https://apis.map.qq.com/uri/v1/routeplan?$qqQuery")
                else -> null
            }
        }
    }
}
