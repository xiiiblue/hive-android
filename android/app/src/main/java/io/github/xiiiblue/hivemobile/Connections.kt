package io.github.xiiiblue.hivemobile

import android.content.Context
import java.net.URI
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class Environment(val id: String, val name: String, val address: String) {
    val uri: URI get() = URI(address)
    val origin: String get() = "${uri.scheme}://${uri.rawAuthority}"
    val mobilePath: String get() = uri.rawPath

    fun allowsMobilePage(address: String?): Boolean {
        val current = address?.let { runCatching { URI(it).normalize() }.getOrNull() } ?: return false
        return Addresses.allowed(current) && current.scheme == uri.scheme && current.rawAuthority == uri.rawAuthority &&
            mobilePath.endsWith("/m/") && current.rawPath.startsWith(mobilePath)
    }
}

internal object Addresses {
    private fun isPrivateDebugHost(host: String): Boolean {
        if (host in setOf("localhost", "127.0.0.1") || host.endsWith(".local") || host.endsWith(".internal")) {
            return true
        }
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { part ->
            if (part.isEmpty() || (part.length > 1 && part.startsWith('0'))) return false
            part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
        }
        val a = octets[0]
        val b = octets[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    fun allowed(uri: URI): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)
        if (host == null || uri.rawUserInfo != null || uri.port > 65535 || uri.port == 0) return false
        return scheme == "https" || (BuildConfig.DEBUG && scheme == "http" && isPrivateDebugHost(host))
    }

    fun mobile(input: String): String {
        val value = input.trim()
        val parsed = runCatching { URI(if ("://" in value) value else "https://$value") }.getOrNull()
        require(parsed != null && allowed(parsed) && parsed.rawQuery == null && parsed.rawFragment == null) {
            if (BuildConfig.DEBUG) "请输入有效的HiveOS工作台地址（调试版支持局域网HTTP）。"
            else "请输入有效的HiveOS工作台HTTPS地址。"
        }
        val scheme = parsed.scheme.lowercase(Locale.ROOT)
        val host = parsed.host.lowercase(Locale.ROOT)
        val port = parsed.port.takeUnless { it < 0 || (scheme == "https" && it == 443) || (scheme == "http" && it == 80) }
        val authority = host + (port?.let { ":$it" } ?: "")
        val path = parsed.normalize().rawPath.trimEnd('/')
        val pathParts = path.split('/')
        val mobile = pathParts.indexOfLast { it == "m" }
        val mobileRoutes = setOf("conversations", "records", "skills", "me", "settings", "tools")
        val prefix = if (mobile >= 0 && (mobile == pathParts.lastIndex || pathParts[mobile + 1] in mobileRoutes))
            pathParts.take(mobile).joinToString("/") else path
        return "$scheme://$authority$prefix/m/"
    }
}

internal class Connections(context: Context) {
    private val preferences = context.getSharedPreferences("environments", Context.MODE_PRIVATE)
    val entries = read()
    var activeId: String? = preferences.getString("active", null)
        private set
    val active get() = entries.firstOrNull { it.id == activeId }

    fun choose(id: String?) {
        activeId = id
        save()
    }

    fun put(old: Environment?, name: String, address: String): Environment {
        val label = name.trim()
        require(label.isNotEmpty() && label.length <= 60) { "请输入1至60个字符的环境名称。" }
        val normalized = Addresses.mobile(address)
        require(entries.none { it.id != old?.id && it.address == normalized }) { "已经添加了这个环境。" }
        val entry = Environment(if (old?.address == normalized) old.id else UUID.randomUUID().toString(), label, normalized)
        val index = entries.indexOfFirst { it.id == old?.id }
        if (index < 0) entries.add(entry) else entries[index] = entry
        if (activeId == old?.id || activeId == null) activeId = entry.id
        save()
        return entry
    }

    fun remove(entry: Environment) {
        entries.removeAll { it.id == entry.id }
        if (activeId == entry.id) activeId = entries.firstOrNull()?.id
        save()
    }

    private fun read(): MutableList<Environment> {
        val array = runCatching { JSONArray(preferences.getString("entries", "[]")) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { index ->
            runCatching {
                val item = array.getJSONObject(index)
                Environment(item.getString("id"), item.getString("name"), Addresses.mobile(item.getString("address")))
            }.getOrNull()
        }.toMutableList()
    }

    private fun save() {
        val entriesJson = JSONArray()
        entries.forEach { entriesJson.put(JSONObject().put("id", it.id).put("name", it.name).put("address", it.address)) }
        preferences.edit().putString("active", activeId).putString("entries", entriesJson.toString()).apply()
    }
}
