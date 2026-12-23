package io.github.xiiiblue.hivemobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

internal object MapNavigation {
    private fun MapRoute.intent() = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
        if (targetPackage != null) setPackage(targetPackage)
    }

    fun availableApps(context: Context): JSONArray {
        val result = JSONArray()
        // 检查实际路由是否有可处理的Activity，避免展示已禁用或不支持该协议的应用。
        for (app in listOf("amap", "baidu", "qqmap", "system")) {
            val probe = mapOf("app" to app, "gcjLat" to 0, "gcjLng" to 0, "bdLat" to 0, "bdLng" to 0)
            if (MapRoute.from(probe)?.intent()?.resolveActivity(context.packageManager) != null) result.put(app)
        }
        return result
    }

    fun open(context: Context, payload: JSONObject?): Boolean {
        if (payload == null || payload.length() > 7) return false
        val route = MapRoute.from(payload.keys().asSequence().associateWith { payload.opt(it) }) ?: return false
        return try {
            context.startActivity(route.intent())
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
