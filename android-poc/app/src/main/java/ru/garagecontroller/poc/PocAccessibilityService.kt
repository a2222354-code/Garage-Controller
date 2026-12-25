package ru.garagecontroller.poc

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class PocAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var overlayRoot: LinearLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var expandedPanel: LinearLayout? = null
    private var collapsedButton: Button? = null
    private var digitButton: Button? = null
    private var isExpanded = false
    private var isClickLocked = false
    private var lastObservedPackage = ""

    private var callMonitor: CallStateMonitor? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        PocLogStore.addLog("AccessibilityService подключён (Android API ${android.os.Build.VERSION.SDK_INT})")

        callMonitor = CallStateMonitor(this) { state ->
            val label = CallStateMonitor.stateLabel(state)
            PocLogStore.setCallState(label)
            PocLogStore.addLog("Состояние вызова: $label")

            mainHandler.post {
                when (state) {
                    TelephonyManager.CALL_STATE_OFFHOOK,
                    TelephonyManager.CALL_STATE_RINGING -> {
                        if (PocPrefs.isAutoShowEnabled(this)) {
                            showOverlay(expanded = false)
                        }
                    }
                    TelephonyManager.CALL_STATE_IDLE -> {
                        if (PocPrefs.isAutoShowEnabled(this)) {
                            hideOverlay()
                        }
                    }
                }
            }
        }
        callMonitor?.start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotEmpty() && pkg != packageName && pkg != lastObservedPackage) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                lastObservedPackage = pkg
                PocLogStore.addLog("Активное окно: $pkg")
            }
        }
    }

    override fun onInterrupt() {
        PocLogStore.addLog("AccessibilityService прерван системой")
    }

    override fun onDestroy() {
        hideOverlay()
        callMonitor?.stop()
        callMonitor = null
        if (instance === this) {
            instance = null
        }
        PocLogStore.addLog("AccessibilityService остановлен")
        super.onDestroy()
    }

    fun refreshCallMonitor() {
        callMonitor?.stop()
        callMonitor?.start()
    }

    fun refreshDigitLabel() {
        mainHandler.post {
            val digit = PocPrefs.getTestDigit(this)
            digitButton?.text = "Нажать $digit"
        }
    }

    fun showOverlay(expanded: Boolean = false) {
        mainHandler.post {
            if (overlayRoot != null) {
                refreshDigitLabel()
                setExpanded(expanded)
                return@post
            }
            val wm = windowManager ?: return@post
            try {
                val root = buildOverlayView()
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    x = 0
                    y = dp(96)
                }

                overlayRoot = root
                overlayParams = params
                wm.addView(root, params)
                setExpanded(expanded)
                PocLogStore.addLog("TYPE_ACCESSIBILITY_OVERLAY показан (y=${params.y})")
            } catch (t: Throwable) {
                overlayRoot = null
                overlayParams = null
                PocLogStore.addLog("Ошибка показа overlay: ${t.message}")
            }
        }
    }

    fun hideOverlay() {
        mainHandler.post {
            val root = overlayRoot ?: return@post
            try {
                windowManager?.removeView(root)
                PocLogStore.addLog("Плавающая панель скрыта")
            } catch (_: Throwable) {
                // Already detached
            } finally {
                overlayRoot = null
                overlayParams = null
                expandedPanel = null
                collapsedButton = null
                digitButton = null
                isExpanded = false
            }
        }
    }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        collapsedButton?.visibility = if (expand) View.GONE else View.VISIBLE
        expandedPanel?.visibility = if (expand) View.VISIBLE else View.GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val collapsed = Button(this).apply {
            text = "DTMF тест"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#F1F5F9"))
            background = roundedBg("#CC0F172A", "#3B82F6", 18)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minHeight = dp(40)
            minimumHeight = dp(40)
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        collapsed.setOnTouchListener { _, event ->
            val params = overlayParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                        params.x = startX + dx
                        params.y = (startY + dy).coerceAtLeast(dp(36))
                        runCatching { windowManager?.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        setExpanded(true)
                    }
                    true
                }
                else -> false
            }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg("#E6151C24", "#334155", 14)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }

        val dumpBtn = makePanelButton("UI дамп", "#1E293B") {
            runDumpAction()
        }
        val keypadBtn = makePanelButton("Клавиатура", "#1D4ED8") {
            runKeypadAction()
        }
        val testDigitBtn = makePanelButton("Нажать ${PocPrefs.getTestDigit(this)}", "#15803D") {
            runSingleDigitAction()
        }
        val closeBtn = TextView(this).apply {
            text = "×"
            textSize = 20f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(6), dp(4))
            setOnClickListener { setExpanded(false) }
        }

        val gap = dp(6)
        panel.addView(dumpBtn, marginEnd(gap))
        panel.addView(keypadBtn, marginEnd(gap))
        panel.addView(testDigitBtn, marginEnd(dp(4)))
        panel.addView(closeBtn)

        collapsedButton = collapsed
        expandedPanel = panel
        digitButton = testDigitBtn

        container.addView(collapsed)
        container.addView(panel)
        return container
    }

    private fun runDumpAction() {
        val dump = NodeFinder.dumpVisibleWindows(this, packageName)
        PocLogStore.setDump(dump)
        val count = dump.lines().size
        PocLogStore.addLog("Снимок UI сохранён ($count строк). Откройте PoC для копирования.")
    }

    private fun runKeypadAction() {
        if (isClickLocked) {
            PocLogStore.addLog("Игнор повторного нажатия (блокировка 400 мс)")
            return
        }
        isClickLocked = true
        try {
            val result = NodeFinder.findAndClickKeypadToggle(this, packageName)
            PocLogStore.addLog("Клавиатура: ${result.summary}")
        } finally {
            mainHandler.postDelayed({ isClickLocked = false }, 400L)
        }
    }

    private fun runSingleDigitAction() {
        if (isClickLocked) {
            PocLogStore.addLog("Игнор повторного нажатия (блокировка 400 мс)")
            return
        }
        isClickLocked = true
        try {
            val digit = PocPrefs.getTestDigit(this)
            val result = NodeFinder.findAndClickDigit(this, packageName, digit)
            PocLogStore.addLog("Цифра [$digit]: ${result.summary}")
        } finally {
            mainHandler.postDelayed({ isClickLocked = false }, 400L)
        }
    }

    private fun makePanelButton(label: String, colorHex: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg(colorHex, "#475569", 10)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            minHeight = dp(38)
            minimumHeight = dp(38)
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }

    private fun marginEnd(px: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = px }

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    companion object {
        @Volatile
        var instance: PocAccessibilityService? = null
            private set
    }
}
