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
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }

    private lateinit var web: WebView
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
                userAgentString = DESKTOP_UA
            }
            WebView.setWebContentsDebuggingEnabled(true)
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(this@apply, true)
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                    if (customView != null) { callback.onCustomViewHidden(); return }
                    customView = view; customCallback = callback
                    setContentView(view); hideSystemUi()
                }
                override fun onHideCustomView() {
                    customView = null
                    customCallback?.onCustomViewHidden(); customCallback = null
                    setContentView(web); hideSystemUi()
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, pageUrl: String) {
                    CookieManager.getInstance().flush()
                    runAutostart()
                }

                override fun onReceivedError(
                    view: WebView, request: WebResourceRequest, error: WebResourceError
                ) {
                    if (request.isForMainFrame) showOfflineAndRetry()
                }
            }
        }
        setContentView(web)
        hideSystemUi()

        if (url.isBlank()) askUrl() else web.loadUrl(url)
    }

    private val autostartJs: String by lazy {
        try { assets.open("autostart.js").bufferedReader().readText() } catch (e: Exception) { "" }
    }
    private var autoRuns = 0

    private fun runAutostart() {
        if (autostartJs.isBlank()) return
        autoRuns = 0
        val tick = object : Runnable {
            override fun run() {
                web.evaluateJavascript(autostartJs, null)
                if (++autoRuns < 15) handler.postDelayed(this, 2000)
            }
        }
        handler.postDelayed(tick, 1500)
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
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                web.evaluateJavascript("window.__camToggle && window.__camToggle()", null); true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (customView != null) { web.webChromeClient.onHideCustomView() }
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
