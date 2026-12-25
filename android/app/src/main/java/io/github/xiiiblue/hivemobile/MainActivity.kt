package io.github.xiiiblue.hivemobile

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.graphics.Insets
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.net.URI
import org.json.JSONObject

private const val SwitchEnvironmentAction = "io.github.xiiiblue.hivemobile.SWITCH_ENVIRONMENT"
private const val SwitchEnvironmentShortcut = "switch-environment"

class MainActivity : ComponentActivity() {
    private lateinit var connections: Connections
    private val environmentUi by lazy { EnvironmentUi(this) }
    private lateinit var page: LinearLayout
    private var web: WebView? = null
    private var upload: ValueCallback<Array<Uri>>? = null
    private var export: File? = null
    private lateinit var transfer: DocumentTransfer
    private val backups get() = getSharedPreferences("retired-profiles", MODE_PRIVATE)
    private val inkColor = Color.rgb(24, 38, 31)
    private val surface = Color.rgb(245, 245, 247)
    private var webSafeTopDp = 0
    private var webSafeBottomDp = 0

    private val pickUpload = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        upload?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        upload = null
    }
    private val pickDestination = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        finishSave(result.resultCode, result.data?.data)
    }

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(state)
        connections = Connections(this)
        transfer = DocumentTransfer(cacheDir, ::saveDocument)
        cacheDir.listFiles { file -> file.name.startsWith("hive-download-") }?.forEach { it.delete() }
        if (profilesAvailable()) deleteRetiredProfiles()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
        registerEnvironmentShortcut()
        if (intent.action == SwitchEnvironmentAction) environmentList()
        else connections.active?.let(::open) ?: environmentList()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == SwitchEnvironmentAction) {
            val current = connections.active
            if (web != null && current != null) environmentSheet(current)
            else environmentList()
        }
    }

    private fun registerEnvironmentShortcut() {
        val shortcuts = getSystemService(ShortcutManager::class.java) ?: return
        if (shortcuts.dynamicShortcuts.any { it.id == SwitchEnvironmentShortcut }) return
        val intent = Intent(this, MainActivity::class.java).setAction(SwitchEnvironmentAction)
        shortcuts.addDynamicShortcuts(listOf(ShortcutInfo.Builder(this, SwitchEnvironmentShortcut)
            .setShortLabel("切换环境")
            .setIcon(Icon.createWithResource(this, R.drawable.hive_icon))
            .setIntent(intent)
            .build()))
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

    private var pendingBack: WebView? = null

    private fun back() {
        val current = web
        if (current == null) {
            connections.active?.let(::open) ?: finish()
            return
        }
        fun fallback() {
            if (current.canGoBack()) current.goBack() else environmentList()
        }
        val address = current.url
        if (connections.active?.allowsMobilePage(address) != true || !current.isShown) {
            fallback()
            return
        }
        if (pendingBack === current) return
        pendingBack = current
        // 网页优先关闭选择器、抽屉或恢复来源面板。没有页面处理时再使用原生历史。
        current.evaluateJavascript("window.dispatchEvent(new Event('hive-app-back', {cancelable:true}))") { result ->
            if (pendingBack !== current) return@evaluateJavascript
            pendingBack = null
            if (web === current && !isDestroyed && !isFinishing && current.url == address && result != "false") fallback()
        }
    }

    private fun closeWeb() {
        pendingBack = null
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

    private fun applySystemBarStyle(dark: Boolean, background: Int) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        if (::page.isInitialized) page.setBackgroundColor(background)
        web?.setBackgroundColor(background)
    }

    private fun syncWebSafeArea(target: WebView? = web) {
        val current = target ?: return
        current.evaluateJavascript(
            "(function(){var r=document.documentElement;if(r){r.style.setProperty('--hive-app-safe-top','${webSafeTopDp}px');r.style.setProperty('--hive-app-safe-bottom','${webSafeBottomDp}px');}})()",
            null,
        )
    }

    private fun frame(title: String? = null, action: Pair<String, () -> Unit>? = null, edgeToEdgeWeb: Boolean = false) {
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surface)
            if (title != null) {
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(17), dp(5), dp(9), dp(5))
                    addView(label(title, 19), LinearLayout.LayoutParams(0, -2, 1f))
                    action?.let { (text, callback) -> addView(button(text, callback)) }
                })
            }
            setOnApplyWindowInsetsListener { view, insets ->
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                if (Build.VERSION.SDK_INT >= 30) {
                    val sysBars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    val ime = insets.getInsets(WindowInsets.Type.ime())
                    if (edgeToEdgeWeb) {
                        val keyboardOpen = ime.bottom > sysBars.bottom
                        webSafeTopDp = Math.round(sysBars.top / density)
                        webSafeBottomDp = if (keyboardOpen) 0 else Math.round(sysBars.bottom / density)
                        view.setPadding(sysBars.left, 0, sysBars.right, if (keyboardOpen) ime.bottom else 0)
                        syncWebSafeArea()
                    } else {
                        val margin = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                        view.setPadding(margin.left, margin.top, margin.right, margin.bottom)
                    }
                    val handledTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                    WindowInsets.Builder(insets).setInsets(handledTypes, Insets.NONE).build()
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        val top = insets.systemWindowInsetTop
                        val bottom = insets.systemWindowInsetBottom
                        val left = insets.systemWindowInsetLeft
                        val right = insets.systemWindowInsetRight
                        if (edgeToEdgeWeb) {
                            val keyboardOpen = bottom > dp(100)
                            webSafeTopDp = Math.round(top / density)
                            webSafeBottomDp = if (keyboardOpen) 0 else Math.round(bottom / density)
                            view.setPadding(left, 0, right, if (keyboardOpen) bottom else 0)
                            syncWebSafeArea()
                        } else {
                            view.setPadding(left, top, right, bottom)
                        }
                        insets.replaceSystemWindowInsets(0, 0, 0, 0).consumeDisplayCutout()
                    }
                }
            }
        }
        setContentView(page)
        if (!edgeToEdgeWeb) applySystemBarStyle(dark = false, background = environmentUi.backgroundColor)
        page.requestApplyInsets()
    }

    private fun environmentList() {
        closeWeb()
        frame()
        page.setBackgroundColor(environmentUi.backgroundColor)
        page.addView(environmentUi.management(
            entries = connections.entries,
            currentId = connections.activeId,
            onBack = connections.active?.let { entry -> { open(entry) } },
            onAdd = { editor(null) },
            onOpen = ::open,
            onEdit = ::editor,
            onRemove = ::confirmRemoval,
        ), LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun editor(old: Environment?) {
        environmentUi.editor(
            old = old,
            save = { name, address ->
                runCatching { connections.put(old, name, address) }.onSuccess { entry ->
                    if (old != null && old.id != entry.id) retire(old.id)
                }
            },
            open = ::open,
        )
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
        frame(edgeToEdgeWeb = true)
        val view = WebView(this)
        view.setBackgroundColor(surface)
        val status = label("", 17).apply { gravity = Gravity.CENTER }
        val failure = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            visibility = View.GONE
            addView(status)
        }
        failure.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
            addView(button("重试") {
                failure.visibility = View.GONE
                view.visibility = View.VISIBLE
                view.loadUrl(entry.address)
            })
            addView(button("更换服务器") { environmentSheet(entry) })
        })
        fun showFailure(message: String) {
            status.text = message
            view.visibility = View.GONE
            failure.visibility = View.VISIBLE
        }
        web = view
        WebViewCompat.setProfile(view, entry.id)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        installDownloads(view, entry)
        installNavigation(view, entry)
        installChromeBridge(view, entry)
        installHapticsBridge(view, entry)
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = runCatching { URI(request.url.toString()) }.getOrNull()
                return uri == null || !Addresses.allowed(uri)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (view === web) syncWebSafeArea(view)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    applySystemBarStyle(dark = false, background = surface)
                    showFailure("无法连接工作台")
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) {
                    applySystemBarStyle(dark = false, background = surface)
                    showFailure("工作台返回HTTP ${response.statusCode}")
                }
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
        page.addView(failure, LinearLayout.LayoutParams(-1, 0, 1f))
        view.loadUrl(entry.address)
    }

    private fun environmentSheet(current: Environment) {
        environmentUi.switcher(connections.entries, current, ::open, ::environmentList)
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

    private fun installNavigation(view: WebView, entry: Environment) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val origin = setOf(entry.origin)
        WebViewCompat.addWebMessageListener(view, "hiveNavigation", origin) { sender, message, source, mainFrame, reply ->
            if (!mainFrame || sender !== web || isDestroyed || isFinishing || !sender.isShown ||
                !entry.allowsMobilePage(sender.url) || "${source.scheme}://${source.encodedAuthority}" != entry.origin ||
                message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            val parsed = runCatching { JSONObject(message.data.orEmpty()) }.getOrNull()
            val id = parsed?.opt("id") as? String ?: ""
            if (parsed == null || id.isEmpty() || id.length > 32) {
                reply.postMessage(JSONObject().put("id", id).put("ok", false).put("error", "MAP_NAVIGATION_UNAUTHORIZED").toString())
                return@addWebMessageListener
            }
            when (parsed.optString("action", "")) {
                "available" -> {
                    val apps = MapNavigation.availableApps(this)
                    reply.postMessage(JSONObject().put("id", id).put("ok", true).put("result", apps).toString())
                }
                "open" -> {
                    val payload = parsed.optJSONObject("payload")
                    val opened = hasWindowFocus() && MapNavigation.open(this, payload)
                    reply.postMessage(JSONObject().put("id", id).put("ok", true).put("result", opened).toString())
                }
                else -> {
                    reply.postMessage(JSONObject().put("id", id).put("ok", false).put("error", "MAP_NAVIGATION_INVALID_ACTION").toString())
                }
            }
        }
        val script = assets.open("navigation.js").bufferedReader().use { it.readText() }
        val path = JSONObject.quote(entry.mobilePath)
        WebViewCompat.addDocumentStartJavaScript(view, "if (self === top && location.pathname.startsWith($path)) { $script }", origin)
    }

    private fun installChromeBridge(view: WebView, entry: Environment) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val origin = setOf(entry.origin)
        WebViewCompat.addWebMessageListener(view, "hiveChrome", origin) { sender, message, source, mainFrame, _ ->
            if (!mainFrame || sender !== web || isDestroyed || isFinishing ||
                "${source.scheme}://${source.encodedAuthority}" != entry.origin ||
                message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            val parsed = runCatching { JSONObject(message.data.orEmpty()) }.getOrNull() ?: return@addWebMessageListener
            val dark = parsed.optBoolean("dark", false)
            val colorText = parsed.optString("color", "")
            val parsedColor = runCatching { Color.parseColor(colorText) }.getOrElse { if (dark) 0xff0d0e11.toInt() else surface }
            runOnUiThread {
                if (sender === web && !isDestroyed && !isFinishing) {
                    applySystemBarStyle(dark = dark, background = parsedColor)
                }
            }
        }
        val script = assets.open("chrome.js").bufferedReader().use { it.readText() }
        val path = JSONObject.quote(entry.mobilePath)
        WebViewCompat.addDocumentStartJavaScript(view, "if (self === top && location.pathname.startsWith($path)) { $script }", origin)
    }

    private fun installHapticsBridge(view: WebView, entry: Environment) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val origin = setOf(entry.origin)
        WebViewCompat.addWebMessageListener(view, "hiveHaptic", origin) { sender, message, source, mainFrame, _ ->
            if (!mainFrame || sender !== web || isDestroyed || isFinishing || !sender.isShown ||
                !entry.allowsMobilePage(sender.url) || "${source.scheme}://${source.encodedAuthority}" != entry.origin ||
                message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            val style = message.data?.trim().orEmpty()
            val constant = when (style) {
                "selection" -> HapticFeedbackConstants.CLOCK_TICK
                "light" -> HapticFeedbackConstants.KEYBOARD_TAP
                "medium" -> HapticFeedbackConstants.CONTEXT_CLICK
                "warning" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
                else -> return@addWebMessageListener
            }
            runOnUiThread {
                if (sender === web && !isDestroyed && !isFinishing && sender.isShown) {
                    sender.performHapticFeedback(constant)
                }
            }
        }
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

    private fun label(value: String, size: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(inkColor) }
    private fun button(value: String, action: () -> Unit) = Button(this).apply { text = value; isAllCaps = false; setOnClickListener { action() } }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
