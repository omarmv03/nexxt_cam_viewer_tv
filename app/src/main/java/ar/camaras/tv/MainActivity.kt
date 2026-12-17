package ar.camaras.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

class MainActivity : Activity() {

    companion object {
        private const val MAX_LOG_LINES = 40
        private const val BLANK_CHECK_DELAY_MS = 8_000L
        private const val AUTOSTART_INTERVAL_MS = 3_000L
        private const val DEFAULT_CAMS = 2
        private const val INITIAL_COUNTDOWN_S = 6
        private const val STATUS_HIDE_MS = 8_000L
    }

    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var menu: WelcomeMenu
    private lateinit var debugView: TextView
    private lateinit var statusView: TextView
    private var started = false
    private var appliedCams = -1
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
        menu = WelcomeMenu(
            this,
            cams = prefs.getInt("cams", DEFAULT_CAMS),
            onStart = { startViewing(it) },
            onChangeUrl = { askUrl() },
        )
        statusView = TextView(this).apply {
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(16, 8, 16, 8)
            visibility = View.GONE
        }
        root = FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(menu, FrameLayout.LayoutParams(-1, -1))
            addView(debugView, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(statusView, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        }
        setContentView(root)
        hideSystemUi()

        menu.setUrl(url)
        menu.setInfo(sessionInfo())
        menu.show(countdownSeconds = INITIAL_COUNTDOWN_S)
        if (url.isBlank()) askUrl() else web.loadUrl(url)
    }

    private fun startViewing(cams: Int) {
        prefs.edit().putInt("cams", cams).apply()
        // Cambiar la cantidad exige recargar: la página conserva las cámaras ya abiertas.
        if (appliedCams != -1 && appliedCams != cams && url.isNotBlank()) web.loadUrl(url)
        appliedCams = cams
        started = true
        menu.hide()
        web.requestFocus()
        runAutostart()
    }

    private fun showMenu() {
        started = false
        autostartTick?.let { handler.removeCallbacks(it) }
        menu.setUrl(url)
        menu.show()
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
    private var autostartTick: Runnable? = null
    private var lastStatus = ""

    // Reintenta siempre: la página puede tardar en cargar, pedir login (QR) o navegar sin recargar.
    private fun runAutostart() {
        if (autostartJs.isBlank() || !started) return
        autostartTick?.let { handler.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                web.evaluateJavascript("window.__camWanted=$appliedCams;\n$autostartJs") { r ->
                    val status = r?.trim('"') ?: "null"
                    trackSession(status)
                    if (status != lastStatus) { lastStatus = status; log("AUTO: $status"); showStatus(status) }
                }
                handler.postDelayed(this, AUTOSTART_INTERVAL_MS)
            }
        }
        autostartTick = tick
        handler.postDelayed(tick, 1500)
    }

    private fun toggleFullscreen() {
        web.evaluateJavascript("window.__camToggleFs && window.__camToggleFs()", null)
    }

    // Estado del arranque automático siempre visible (el control del Chromecast no tiene INFO/MENU).
    // Cuando todas las cámaras están reproduciendo se oculta solo a los pocos segundos.
    private val hideStatus = Runnable { statusView.visibility = View.GONE }

    private fun showStatus(status: String) {
        handler.removeCallbacks(hideStatus)
        statusView.text = "$status\nOK: menú   ▲: diagnóstico   ▶⏸: pantalla completa"
        statusView.visibility = View.VISIBLE
        val ready = Regex("""videos (\d+)/(\d+) fs""").matchEntire(status)
            ?.let { it.groupValues[1] == it.groupValues[2] } == true
        if (ready) handler.postDelayed(hideStatus, STATUS_HIDE_MS)
    }

    // Mide cuánto dura la sesión del panel: desde que se ve el árbol de dispositivos hasta que vuelve el login.
    private fun trackSession(status: String) {
        val now = System.currentTimeMillis()
        val since = prefs.getLong("logged_since", 0L)
        when {
            status.startsWith("sin arbol") && since != 0L -> {
                prefs.edit().remove("logged_since").putLong("last_session_ms", now - since).apply()
                log("Sesión vencida tras ${formatDuration(now - since)}")
                menu.setInfo(sessionInfo())
            }
            !status.startsWith("sin arbol") && status != "null" && since == 0L ->
                prefs.edit().putLong("logged_since", now).apply()
        }
    }

    private fun formatDuration(ms: Long): String {
        val min = ms / 60_000
        return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    }

    private fun sessionInfo(): String {
        val last = prefs.getLong("last_session_ms", 0L)
        return if (last > 0) "Última sesión duró ${formatDuration(last)}" else ""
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
                    menu.setUrl(v)
                    web.loadUrl(v)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Cualquier tecla cancela la cuenta regresiva del menú de bienvenida.
    // Mientras se ven las cámaras, OK abre el menú y ▲ el diagnóstico (el control del Chromecast no tiene MENU/INFO).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (menu.visibility == View.VISIBLE) {
            if (down) menu.cancelCountdown()
        } else if (customView == null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (down && event.repeatCount == 0) showMenu()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (down && event.repeatCount == 0) toggleDebug()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val menuOpen = menu.visibility == View.VISIBLE
        return when (keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> { if (!menuOpen) showMenu(); true }
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_D -> { toggleDebug(); true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> { if (!menuOpen) toggleFullscreen(); true }
            KeyEvent.KEYCODE_BACK -> {
                when {
                    customView != null -> web.webChromeClient?.onHideCustomView()
                    debugView.visibility == View.VISIBLE -> toggleDebug(false)
                    menuOpen && appliedCams != -1 -> startViewing(menu.cams) // menú reabierto: volver a las cámaras
                    else -> finish()
                }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onResume() { super.onResume(); web.onResume(); hideSystemUi(); runAutostart() }
    override fun onPause() {
        autostartTick?.let { handler.removeCallbacks(it) }
        web.onPause(); CookieManager.getInstance().flush(); super.onPause()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
