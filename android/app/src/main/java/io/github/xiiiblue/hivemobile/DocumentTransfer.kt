package io.github.xiiiblue.hivemobile

import android.util.Base64
import java.io.File
import org.json.JSONObject

internal class DocumentTransfer(private val cache: File, private val export: (File, String, String) -> Unit) {
    private data class Transfer(val file: File, val name: String, val type: String, val size: Long, var written: Long = 0)
    private var active: Transfer? = null

    fun receive(message: String) {
        require(message.length <= 270_000)
        val payload = JSONObject(message)
        when (payload.getString("action")) {
            "start" -> {
                check(active == null)
                val size = payload.getLong("size")
                require(size in 0..128L * 1024 * 1024)
                val name = payload.optString("name").substringAfterLast('/').substringAfterLast('\\')
                    .filterNot { it.isISOControl() }.trim().take(180).ifBlank { "HiveOS文件" }
                    .let { if (it == "." || it == "..") "HiveOS文件" else it }
                val mime = payload.optString("type").takeIf { it.matches(Regex("[a-zA-Z0-9.+-]+/[a-zA-Z0-9.+-]+")) }
                    ?: "application/octet-stream"
                active = Transfer(File.createTempFile("hive-download-", ".part", cache), name, mime, size)
            }
            "chunk" -> {
                val transfer = checkNotNull(active)
                val bytes = Base64.decode(payload.getString("data"), Base64.NO_WRAP)
                require(transfer.written + bytes.size <= transfer.size)
                transfer.file.appendBytes(bytes)
                transfer.written += bytes.size
            }
            "finish" -> {
                val transfer = checkNotNull(active)
                check(transfer.written == transfer.size)
                export(transfer.file, transfer.name, transfer.type)
                active = null
            }
            "fail" -> error("文件下载失败")
            else -> error("不支持的文件操作")
        }
    }

    fun cancel() {
        active?.file?.delete()
        active = null
    }
}
