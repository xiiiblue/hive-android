package io.github.xiiiblue.hivemobile

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class MapNavigationTest {
    private val payload = mapOf("app" to "amap", "mode" to "ride", "name" to "东门&mode=walk|西门",
        "gcjLat" to 36.6, "gcjLng" to 117.1, "bdLat" to 36.61, "bdLng" to 117.11)

    @Test fun verifyMobileRoot() {
        val entry = Environment("1", "测试", "https://work.example/site/m/")
        assertTrue(entry.allowsMobilePage("https://work.example/site/m/panels/demo"))
        for (url in listOf("https://other.example/site/m/", "https://work.example:8443/site/m/",
            "https://work.example/site/m/../admin", "https://work.example/site/misc", "file:///site/m/")) {
            assertFalse(entry.allowsMobilePage(url))
        }
    }

    @Test fun rejectInvalidPayload() {
        for (value in listOf(null, "36", true, -91, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(MapRoute.from(payload + ("gcjLat" to value)))
        }
        assertNull(MapRoute.from(payload + ("app" to "browser")))
        assertNull(MapRoute.from(payload + ("url" to "https://example.org")))
        assertNull(MapRoute.from(payload + ("mode" to "other")))
    }

    @Test fun verifyDestinations() {
        fun route(app: String) = checkNotNull(MapRoute.from(payload + ("app" to app)))
        assertEquals("com.autonavi.minimap", route("amap").targetPackage)
        assertTrue(route("amap").uri.endsWith("&t=3"))
        assertEquals("com.baidu.BaiduMap", route("baidu").targetPackage)
        assertTrue(URI(route("baidu").uri).query.contains("latlng:36.610000,117.110000"))
        assertEquals("com.tencent.map", route("qqmap").targetPackage)
        assertEquals("geo", URI(route("system").uri).scheme)
        for ((app, host) in mapOf("web-amap" to "uri.amap.com", "web-baidu" to "api.map.baidu.com",
            "web-qqmap" to "apis.map.qq.com")) {
            val url = URI(route(app).uri)
            assertEquals("https", url.scheme)
            assertEquals(host, url.host)
            assertFalse(url.rawQuery.contains("&mode=walk"))
        }
    }
}
