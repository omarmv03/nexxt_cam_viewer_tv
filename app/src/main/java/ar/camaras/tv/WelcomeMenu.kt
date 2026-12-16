package ar.camaras.tv

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Pantalla de bienvenida con logo y menú (cantidad de cámaras, URL). Se navega con el D-pad.
 * Con [startCountdownSeconds] > 0 arranca sola al terminar la cuenta; cualquier tecla la cancela.
 */
class WelcomeMenu(
    context: Context,
    cams: Int,
    private val onStart: (cams: Int) -> Unit,
    private val onChangeUrl: () -> Unit,
) : FrameLayout(context) {

    companion object {
        const val MIN_CAMS = 1
        const val MAX_CAMS = 16
        private const val BG = "#101418"
        private const val ACCENT = "#2ECC71"
    }

    var cams: Int = cams.coerceIn(MIN_CAMS, MAX_CAMS)
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val countValue = text("", 44f, bold = true)
    private val urlText = text("", 15f, color = "#7C8B99")
    private val infoText = text("", 15f, color = "#7C8B99")
    private val hint = text("", 17f, color = "#9FB3C8")
    private val startButton: Button
    private var secondsLeft = 0

    private val tick = object : Runnable {
        override fun run() {
            if (secondsLeft <= 0) { hint.text = ""; onStart(this@WelcomeMenu.cams); return }
            hint.text = "Iniciando en ${secondsLeft}s… (tocá cualquier botón para configurar)"
            secondsLeft--
            handler.postDelayed(this, 1000)
        }
    }

    init {
        setBackgroundColor(Color.parseColor(BG))
        isClickable = true // no deja pasar toques a la página de atrás

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        column.addView(ImageView(context).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(150), dp(150)))
        column.addView(text("Cámaras TV", 46f, bold = true), lp(top = 20))
        column.addView(text("Panel de cámaras en pantalla completa", 18f, color = "#9FB3C8"), lp(top = 4))

        column.addView(text("Cámaras a mostrar", 20f), lp(top = 36))
        val counter = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        counter.addView(button("−", 36) { setCams(this@WelcomeMenu.cams - 1) }, LinearLayout.LayoutParams(dp(90), dp(64)))
        counter.addView(countValue, LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT))
        counter.addView(button("+", 36) { setCams(this@WelcomeMenu.cams + 1) }, LinearLayout.LayoutParams(dp(90), dp(64)))
        column.addView(counter, lp(top = 8))

        startButton = button("Iniciar", 30) { cancelCountdown(); onStart(this.cams) }
        column.addView(startButton, LinearLayout.LayoutParams(dp(330), dp(68)).apply { topMargin = dp(30) })
        column.addView(button("Cambiar URL", 20) { cancelCountdown(); onChangeUrl() },
            LinearLayout.LayoutParams(dp(330), dp(54)).apply { topMargin = dp(12) })

        column.addView(urlText, lp(top = 22))
        column.addView(infoText, lp(top = 4))
        column.addView(hint, lp(top = 8))

        addView(column, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setCams(this.cams)
    }

    fun setUrl(url: String) { urlText.text = url }

    fun setInfo(info: String) { infoText.text = info }

    fun show(countdownSeconds: Int = 0) {
        visibility = View.VISIBLE
        startButton.requestFocus()
        cancelCountdown()
        if (countdownSeconds > 0) {
            secondsLeft = countdownSeconds
            handler.post(tick)
        }
    }

    fun hide() {
        cancelCountdown()
        visibility = View.GONE
    }

    fun cancelCountdown() {
        handler.removeCallbacks(tick)
        secondsLeft = 0
        hint.text = ""
    }

    private fun setCams(n: Int) {
        cams = n.coerceIn(MIN_CAMS, MAX_CAMS)
        countValue.text = cams.toString()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun text(s: String, sp: Float, color: String = "#E8EEF4", bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(Color.parseColor(color))
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    // El botón enfocado se pinta de verde para que se vea con el control remoto.
    private fun button(label: String, sp: Int, onClick: () -> Unit) = Button(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
        isAllCaps = false
        isFocusable = true
        stateListAnimator = null
        fun shape(fill: String) = GradientDrawable().apply {
            setColor(Color.parseColor(fill)); cornerRadius = dp(14).toFloat()
        }
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(ACCENT))
            addState(intArrayOf(android.R.attr.state_pressed), shape(ACCENT))
            addState(intArrayOf(), shape("#26323C"))
        }
        setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(Color.parseColor(BG), Color.parseColor("#E8EEF4"))))
        setOnClickListener { onClick() }
    }
}
