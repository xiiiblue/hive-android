package io.github.xiiiblue.hivemobile

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.net.URI
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private lateinit var connections: Connections
    private lateinit var page: LinearLayout
    private var web: WebView? = null
    private var upload: ValueCallback<Array<Uri>>? = null
    private var export: File? = null
    private lateinit var transfer: DocumentTransfer
    private val backups get() = getSharedPreferences("retired-profiles", MODE_PRIVATE)
    private val inkColor = Color.rgb(24, 38, 31)
    private val surface = Color.rgb(247, 248, 245)

    private val pickUpload = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        upload?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        upload = null
    }
    private val pickDestination = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        finishSave(result.resultCode, result.data?.data)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        connections = Connections(this)
        transfer = DocumentTransfer(cacheDir, ::saveDocument)
        cacheDir.listFiles { file -> file.name.startsWith("hive-download-") }?.forEach { it.delete() }
        if (profilesAvailable()) deleteRetiredProfiles()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
        connections.active?.let(::open) ?: environmentList()
    }

    private fun profilesAvailable() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    private fun deleteRetiredProfiles() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val ids = backups.getStringSet("pending", emptySet()).orEmpty()
        val remaining = ids.filter { id -> runCatching { ProfileStore.getInstance().deleteProfile(id) }.isFailure }
        backups.edit().putStringSet("pending", remaining.toSet()).apply()
    }

    private fun retire(id: String) {
        val pending = backups.getStringSet("pending", emptySet()).orEmpty() + id
        backups.edit().putStringSet("pending", pending).apply()
        if (profilesAvailable()) deleteRetiredProfiles()
    }

    private fun back() {
        val current = web
        if (current?.canGoBack() == true) current.goBack()
        else if (current != null) environmentList()
        else if (connections.active != null) open(checkNotNull(connections.active))
        else finish()
    }

    private fun closeWeb() {
        transfer.cancel()
        upload?.onReceiveValue(null)
        upload = null
        web?.let { previous ->
            page.removeView(previous)
            previous.stopLoading()
            previous.destroy()
        }
        web = null
    }

    private fun frame(title: String, action: Pair<String, () -> Unit>? = null) {
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surface)
            val nav = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(17), dp(5), dp(9), dp(5))
                addView(label(title, 19), LinearLayout.LayoutParams(0, -2, 1f))
                action?.let { (text, callback) -> addView(button(text, callback)) }
            }
            addView(nav)
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val margin = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                    view.setPadding(margin.left, margin.top, margin.right, margin.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        setContentView(page)
        page.requestApplyInsets()
    }

    private fun environmentList() {
        closeWeb()
        frame("HiveMobile", connections.active?.let { "返回工作台" to { open(it) } })
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(20))
            if (connections.entries.isEmpty()) {
                addView(label("连接HiveOS", 26))
                addView(label("添加团队提供的工作台地址。", 16).apply { setPadding(0, dp(8), 0, dp(14)) })
            }
            connections.entries.forEach { entry ->
                addView(label(entry.name, 20).apply { setPadding(0, dp(11), 0, dp(4)) })
                addView(label(entry.address, 14))
                addView(LinearLayout(context).apply {
                    addView(button("连接") { open(entry) })
                    addView(button("编辑") { editor(entry) })
                    addView(button("移除") { confirmRemoval(entry) })
                })
            }
            addView(button("添加环境") { editor(null) })
        }
        page.addView(ScrollView(this).apply { addView(list) })
    }

    private fun editor(old: Environment?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
        }
        val name = EditText(this).apply {
            hint = "环境名称"
            setSingleLine()
            setText(old?.name.orEmpty())
        }
        val address = EditText(this).apply {
            hint = "https://hive.example.com/"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(old?.address.orEmpty())
        }
        val error = label("", 14)
        container.addView(name)
        container.addView(address)
        container.addView(error)
        val dialog = AlertDialog.Builder(this).setTitle(if (old == null) "添加环境" else "编辑环境")
            .setView(container).setNegativeButton("取消", null).setPositiveButton("保存并连接", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching { connections.put(old, name.text.toString(), address.text.toString()) }
                    .onSuccess { entry ->
                        if (old != null && old.id != entry.id) retire(old.id)
                        dialog.dismiss()
                        open(entry)
                    }
                    .onFailure { error.text = it.message ?: "无法保存环境。" }
            }
        }
        dialog.show()
    }

    private fun confirmRemoval(entry: Environment) {
        AlertDialog.Builder(this).setTitle("移除${entry.name}？")
            .setMessage("这会移除该环境在这台设备上的登录状态。")
            .setNegativeButton("取消", null).setPositiveButton("移除") { _, _ ->
                connections.remove(entry)
                retire(entry.id)
                environmentList()
            }.show()
    }

    private fun open(entry: Environment) {
        closeWeb()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            frame("HiveMobile", "管理环境" to ::environmentList)
            page.addView(label("请更新Android System WebView后重试。当前版本无法分开保存各环境的登录状态。", 16)
                .apply { setPadding(dp(20), dp(20), dp(20), 0) })
            return
        }
        connections.choose(entry.id)
        frame(entry.name, "切换环境" to ::environmentList)
        val status = label("正在打开工作台…", 14).apply { setPadding(dp(16), dp(4), dp(16), dp(7)) }
        page.addView(status)
        val view = WebView(this)
        web = view
        WebViewCompat.setProfile(view, entry.id)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        installDownloads(view, entry)
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = runCatching { URI(request.url.toString()) }.getOrNull()
                return uri == null || !Addresses.allowed(uri)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                status.visibility = View.VISIBLE
                status.setOnClickListener(null)
                status.text = uriHost(url) ?: "正在打开工作台…"
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!status.hasOnClickListeners()) status.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) connectionError(status, "无法连接工作台，点此重试。", view, entry)
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) connectionError(status, "工作台返回HTTP ${response.statusCode}，点此重试。", view, entry)
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(webView: WebView, filePathCallback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                upload?.onReceiveValue(null)
                upload = filePathCallback
                try {
                    pickUpload.launch(params.createIntent())
                } catch (_: android.content.ActivityNotFoundException) {
                    upload?.onReceiveValue(null)
                    upload = null
                }
                return true
            }
        }
        page.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        view.loadUrl(entry.address)
    }

    private fun installDownloads(view: WebView, entry: Environment) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val origin = setOf(entry.origin)
        WebViewCompat.addWebMessageListener(view, "hiveFile", origin) { sender, message, _, mainFrame, reply ->
            val current = sender.url?.let { runCatching { URI(it) }.getOrNull() }
            if (!mainFrame || sender != web || current == null || !current.rawPath.startsWith(entry.mobilePath)
                || "${current.scheme}://${current.rawAuthority}" != entry.origin) {
                reply.postMessage("error")
                return@addWebMessageListener
            }
            runCatching { transfer.receive(requireNotNull(message.data)) }
                .onSuccess { reply.postMessage("ok") }
                .onFailure {
                    transfer.cancel()
                    reply.postMessage("error")
                    Toast.makeText(this, "无法保存文件。", Toast.LENGTH_SHORT).show()
                }
        }
        val script = assets.open("download.js").bufferedReader().use { it.readText() }
        val path = JSONObject.quote(entry.mobilePath)
        WebViewCompat.addDocumentStartJavaScript(view, "if (self === top && location.pathname.startsWith($path)) { $script }", origin)
    }

    private fun connectionError(status: TextView, text: String, view: WebView, entry: Environment) {
        status.text = text
        status.visibility = View.VISIBLE
        status.setOnClickListener { view.loadUrl(entry.address) }
    }

    private fun saveDocument(file: File, name: String, mime: String) {
        check(export == null)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = mime
        intent.putExtra(Intent.EXTRA_TITLE, name)
        pickDestination.launch(intent)
        export = file
    }

    private fun finishSave(resultCode: Int, destination: Uri?) {
        val staged = export ?: return
        export = null
        if (resultCode != RESULT_OK || destination == null) {
            staged.delete()
            return
        }
        Thread {
            val saved = runCatching {
                checkNotNull(contentResolver.openOutputStream(destination)).use { output ->
                    staged.inputStream().use { it.copyTo(output) }
                }
            }
            staged.delete()
            runOnUiThread { Toast.makeText(this, if (saved.isSuccess) "文件已保存。" else "无法保存文件。", Toast.LENGTH_SHORT).show() }
        }.start()
    }

    override fun onDestroy() {
        closeWeb()
        export?.delete()
        super.onDestroy()
    }

    private fun uriHost(value: String?): String? = value?.let { runCatching { URI(it).host }.getOrNull() }
    private fun label(value: String, size: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(inkColor) }
    private fun button(value: String, action: () -> Unit) = Button(this).apply { text = value; isAllCaps = false; setOnClickListener { action() } }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
