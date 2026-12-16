package ar.camaras.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.net.http.SslError
import android.view.Gravity
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        private const val MAX_LOG_LINES = 40
        private const val BLANK_CHECK_DELAY_MS = 8_000L
        private const val MAX_AUTOSTART_RUNS = 200
    }

    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var debugView: TextView
    private val debugLog = ArrayDeque<String>()

    // Usa el user-agent real del WebView (misma versión de Chrome) pero con aspecto de escritorio.
    // Declarar una versión de Chrome que no es la real hace que el sitio entregue código que el WebView no soporta.
    private fun desktopUserAgent(): String {
        val ua = WebSettings.getDefaultUserAgent(this)
        return ua.replace(Regex("\\(Linux; Android[^)]*\\)"), "(X11; Linux x86_64)")
            .replace(" Mobile Safari", " Safari")
    }

    private fun log(msg: String) {
        handler.post {
            if (debugLog.size >= MAX_LOG_LINES) debugLog.removeFirst()
            debugLog.addLast(msg)
            debugView.text = "WebView ${webViewVersion()}\n" + debugLog.joinToString("\n")
        }
    }

    private fun webViewVersion(): String =
        if (android.os.Build.VERSION.SDK_INT >= 26) WebView.getCurrentWebViewPackage()?.versionName ?: "?" else "?"

    private fun toggleDebug(show: Boolean = debugView.visibility != View.VISIBLE) {
        debugView.visibility = if (show) View.VISIBLE else View.GONE
    }
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private var retryPending = false
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    private val url: String
        get() = prefs.getString("url", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.DASHBOARD_URL

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        web = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = desktopUserAgent()
            }
            WebView.setWebContentsDebuggingEnabled(true)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        log("JS: ${m.message()} (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})")
                    }
                    return true
                }
                override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                    if (customView != null) { callback.onCustomViewHidden(); return }
                    customView = view; customCallback = callback
                    setContentView(view); hideSystemUi()
                }
                override fun onHideCustomView() {
                    customView = null
                    customCallback?.onCustomViewHidden(); customCallback = null
                    setContentView(root); hideSystemUi()
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, pageUrl: String) {
                    CookieManager.getInstance().flush()
                    runAutostart()
                    scheduleBlankCheck()
                }

                override fun onReceivedError(
                    view: WebView, request: WebResourceRequest, error: WebResourceError
                ) {
                    log("NET: ${error.description} ${request.url}")
                    if (request.isForMainFrame) showOfflineAndRetry()
                }

                override fun onReceivedHttpError(
                    view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse
                ) {
                    log("HTTP ${errorResponse.statusCode} ${request.url}")
                }

                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                    log("SSL error ${error.primaryError} ${error.url} (revisá fecha/hora del TV)")
                    handler.cancel()
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    log("Render process gone (crash=${detail.didCrash()})")
                    toggleDebug(true)
                    return true
                }
            }
        }

        debugView = TextView(this).apply {
            setBackgroundColor(Color.argb(220, 0, 0, 0))
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(24, 16, 24, 16)
            visibility = View.GONE
        }
        root = FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(debugView, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        setContentView(root)
        hideSystemUi()

        if (url.isBlank()) askUrl() else web.loadUrl(url)
    }

    // Si la página cargó pero no muestra nada, abre el panel de diagnóstico automáticamente.
    private fun scheduleBlankCheck() {
        handler.postDelayed({
            web.evaluateJavascript(
                "(function(){return document.body ? document.body.innerText.trim().length : -1})()"
            ) { r ->
                val len = r?.toIntOrNull() ?: 0
                if (len <= 0) {
                    log("Página en blanco tras ${BLANK_CHECK_DELAY_MS / 1000}s: ${web.url}")
                    toggleDebug(true)
                }
            }
        }, BLANK_CHECK_DELAY_MS)
    }

    private val autostartJs: String by lazy {
        try { assets.open("autostart.js").bufferedReader().readText() } catch (e: Exception) { "" }
    }
    private var autoRuns = 0
    private var autostartTick: Runnable? = null

    // Se reintenta hasta entrar en pantalla completa (la página puede tardar en cargar o pedir login).
    private fun runAutostart() {
        if (autostartJs.isBlank()) return
        autostartTick?.let { handler.removeCallbacks(it) }
        autoRuns = 0
        val tick = object : Runnable {
            override fun run() {
                if (customView != null) return
                web.evaluateJavascript(autostartJs) { r ->
                    val point = r?.trim('"')?.takeIf { it != "null" && it.isNotBlank() }
                    if (point != null) tapPoint(point)
                }
                if (++autoRuns < MAX_AUTOSTART_RUNS) handler.postDelayed(this, 3000)
            }
        }
        autostartTick = tick
        handler.postDelayed(tick, 1500)
    }

    // requestFullscreen exige un gesto real del usuario: se simula un toque sobre el botón de la página.
    // point = "x,y,anchoViewport" en píxeles CSS.
    private fun tapPoint(point: String) {
        val p = point.split(",").mapNotNull { it.toFloatOrNull() }
        if (p.size < 3 || p[2] <= 0f || web.width == 0) return
        val scale = web.width / p[2]
        val x = p[0] * scale
        val y = p[1] * scale
        val t = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val ev = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, x, y, 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            web.dispatchTouchEvent(ev)
            ev.recycle()
        }
        log("Tap pantalla completa en ${x.toInt()},${y.toInt()}")
    }

    private fun toggleFullscreen() {
        if (customView != null) {
            web.evaluateJavascript("document.exitFullscreen && document.exitFullscreen()", null)
            handler.postDelayed({ if (customView != null) web.webChromeClient?.onHideCustomView() }, 500)
        } else {
            autoRuns = 0
            runAutostart()
        }
    }

    private fun showOfflineAndRetry() {
        val html = "<html><body style='background:#000;color:#9fb3c8;font-family:sans-serif;" +
            "display:flex;align-items:center;justify-content:center;height:100vh;font-size:32px'>" +
            "Sin conexión con el servidor. Reintentando…<br>(botón MENU para cambiar la URL)</body></html>"
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        if (!retryPending) {
            retryPending = true
            handler.postDelayed({
                retryPending = false
                if (url.isNotBlank()) web.loadUrl(url)
            }, 10_000)
        }
    }

    private fun askUrl() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setText(url.ifBlank { "https://" })
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("URL del panel de cámaras")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    prefs.edit().putString("url", v).apply()
                    web.loadUrl(v)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> { askUrl(); true }
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_D -> { toggleDebug(); true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> { toggleFullscreen(); true }
            KeyEvent.KEYCODE_BACK -> {
                if (customView != null) toggleFullscreen()
                else if (web.canGoBack()) web.goBack()
                else Toast.makeText(this, "Mantené BACK para salir", Toast.LENGTH_SHORT).show()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { finish(); return true }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onResume() { super.onResume(); web.onResume(); hideSystemUi() }
    override fun onPause() { web.onPause(); CookieManager.getInstance().flush(); super.onPause() }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
