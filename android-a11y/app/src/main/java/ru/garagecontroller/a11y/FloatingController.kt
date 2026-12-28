package ru.garagecontroller.a11y

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

enum class PanelMode(val title: String) {
    MAIN("Garage Controller"),
    PIN_ENTRY("Ввод PIN-кода"),
    ACCESS_MENU("Меню доступа"),
    PIN_CHANGE("Смена PIN-кода")
}

private data class MenuCommand(
    val digit: String,
    val label: String,
    val isDanger: Boolean = false
)

/**
 * Компактная тёмная плавающая панель (TYPE_ACCESSIBILITY_OVERLAY).
 * Не закрывает нижний ряд (Без звука, Гарнитура) и красную кнопку завершения вызова.
 */
class FloatingController(
    private val service: Context,
    private val dtmfManager: DtmfManager,
    private val pinManager: PinManager,
    private val onHangUp: () -> Boolean
) {
    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var collapsedPill: Button? = null
    private var expandedCard: LinearLayout? = null
    private var headerTitle: TextView? = null
    private var statusLine: TextView? = null
    private var bodyContainer: LinearLayout? = null
    private var pinMaskView: TextView? = null

    private var currentMode: PanelMode = PanelMode.MAIN
    private var isExpanded: Boolean = false
    private var isPassThrough: Boolean = false
    private val autoAccessHandler = Handler(Looper.getMainLooper())
    private var autoAccessRunnable: Runnable? = null

    // Цифра 8 намеренно отсутствует в основном меню
    private val mainCommands: List<MenuCommand> = listOf(
        MenuCommand("1", "Дежурный режим 30 минут"),
        MenuCommand("2", "Дежурный режим 1 час"),
        MenuCommand("3", "Компьютер"),
        MenuCommand("4", "Кондиционер"),
        MenuCommand("5", "Лампа"),
        MenuCommand("6", "Прожектор"),
        MenuCommand("7", "Розетки"),
        MenuCommand("9", "Выключить всё"),
        MenuCommand("0", "Состояние системы"),
        MenuCommand("*", "Голосовое меню"),
        MenuCommand("#", "Вход по PIN-коду")
    )

    private val accessCommands: List<MenuCommand> = listOf(
        MenuCommand("1", "Открыть дверь"),
        MenuCommand("2", "Открыть ворота"),
        MenuCommand("3", "Открыть ворота полностью"),
        MenuCommand("*", "Сменить PIN-код"),
        MenuCommand("0", "Отмена")
    )

    fun show(expand: Boolean) {
        if (rootView != null) {
            setExpanded(expand)
            return
        }
        try {
            val view = buildRootView()
            val widthPx = (service.resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(360))
            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = dp(74)
            }

            rootView = view
            params = layoutParams
            expandedCard?.layoutParams = LinearLayout.LayoutParams(
                widthPx,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            windowManager.addView(view, layoutParams)
            renderMode(currentMode)
            setExpanded(expand)
        } catch (t: Throwable) {
            SessionLog.add("Ошибка показа панели: ${t.message}")
            rootView = null
            params = null
        }
    }

    fun hide() {
        cancelAutoAccessTimer()
        val view = rootView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Throwable) {
            // Already removed
        } finally {
            rootView = null
            params = null
            collapsedPill = null
            expandedCard = null
            headerTitle = null
            statusLine = null
            bodyContainer = null
            pinMaskView = null
            isExpanded = false
            isPassThrough = false
        }
    }

    /**
     * Временно пропускает касания сквозь панель к экрану com.google.android.dialer,
     * чтобы жест удержания DTMF попадал точно на цифровую кнопку.
     */
    fun setPassThrough(enabled: Boolean) {
        val view = rootView ?: return
        val lp = params ?: return
        if (isPassThrough == enabled) return

        isPassThrough = enabled
        lp.flags = if (enabled) {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        val targetAlpha = if (enabled) 0.25f else 1f
        expandedCard?.alpha = targetAlpha
        collapsedPill?.alpha = targetAlpha
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    fun collapseIfExpanded() {
        if (isExpanded) {
            setExpanded(false)
        }
    }

    fun resetAndHide() {
        cancelAutoAccessTimer()
        setPassThrough(false)
        currentMode = PanelMode.MAIN
        pinManager.resetAll()
        hide()
    }

    private fun cancelAutoAccessTimer() {
        autoAccessRunnable?.let { autoAccessHandler.removeCallbacks(it) }
        autoAccessRunnable = null
    }

    private fun scheduleAutoAccessTransitionIfEnabled() {
        cancelAutoAccessTimer()
        if (!AppPrefs.isAutoAccessMenuEnabled(service)) return
        if (pinManager.entryLength < MIN_PIN_DIGITS_FOR_AUTO_MENU) {
            return
        }
        val delayMs = AppPrefs.getAutoAccessDelayMs(service)
        val delayLabel = formatSecondsRu(delayMs)
        updateStatus("Отправлено: ● · меню через $delayLabel с", false)

        val task = object : Runnable {
            override fun run() {
                if (rootView == null ||
                    currentMode != PanelMode.PIN_ENTRY ||
                    pinManager.entryLength < MIN_PIN_DIGITS_FOR_AUTO_MENU
                ) {
                    autoAccessRunnable = null
                    return
                }
                if (dtmfManager.isBusy) {
                    autoAccessHandler.postDelayed(this, 400L)
                    return
                }
                autoAccessRunnable = null
                pinManager.resetEntry()
                SessionLog.add("Автопереход в меню доступа ($delayLabel с)")
                renderMode(PanelMode.ACCESS_MENU)
                updateStatus("Меню доступа (если ошибка — вернитесь к PIN)", false)
            }
        }
        autoAccessRunnable = task
        autoAccessHandler.postDelayed(task, delayMs)
    }

    private fun formatSecondsRu(ms: Long): String {
        val raw = String.format(Locale.forLanguageTag("ru-RU"), "%.2f", ms / 1000.0)
        return raw.trimEnd('0').trimEnd(',')
    }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        collapsedPill?.visibility = if (expand) View.GONE else View.VISIBLE
        expandedCard?.visibility = if (expand) View.VISIBLE else View.GONE
        if (expand) {
            val holdMs = AppPrefs.getDtmfHoldMs(service)
            updateStatus("Готов · DTMF ${holdMs} мс", false)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildRootView(): LinearLayout {
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val pill = Button(service).apply {
            text = "GC · DTMF"
            textSize = 12f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F1F5F9"))
            background = roundedBg("#E60F172A", "#2563EB", 20)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minHeight = dp(40)
            minimumHeight = dp(40)
        }
        attachDragOrTap(pill, container) { setExpanded(true) }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#F2111822", "#334155", 16)
            setPadding(dp(10), dp(8), dp(10), dp(10))
            visibility = View.GONE
        }

        val header = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }

        val title = TextView(service).apply {
            text = PanelMode.MAIN.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F1F5F9"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        attachDragOrTap(header, container) {}

        val quickPinBtn = TextView(service).apply {
            text = "PIN"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#93C5FD"))
            background = roundedBg("#1E293B", "#3B82F6", 8)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                pinManager.resetEntry()
                renderMode(PanelMode.PIN_ENTRY)
                updateStatus("Введите PIN (слушайте динамик)", false)
            }
        }

        val collapseBtn = TextView(service).apply {
            text = "—"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(0), dp(6), dp(2))
            setOnClickListener { setExpanded(false) }
        }

        header.addView(title)
        header.addView(quickPinBtn, marginStart(dp(6)))
        header.addView(collapseBtn)

        val status = TextView(service).apply {
            text = "Готов к передаче DTMF"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2), dp(0), dp(2), dp(8))
        }

        val body = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }

        card.addView(header)
        card.addView(status)
        card.addView(body)

        collapsedPill = pill
        expandedCard = card
        headerTitle = title
        statusLine = status
        bodyContainer = body

        container.addView(pill)
        container.addView(card)
        return container
    }

    private fun renderMode(mode: PanelMode) {
        cancelAutoAccessTimer()
        currentMode = mode
        headerTitle?.text = mode.title
        val body = bodyContainer ?: return
        body.removeAllViews()
        pinMaskView = null

        when (mode) {
            PanelMode.MAIN -> renderMainMenu(body)
            PanelMode.PIN_ENTRY -> renderPinPad(body, isChangeMode = false)
            PanelMode.ACCESS_MENU -> renderAccessMenu(body)
            PanelMode.PIN_CHANGE -> renderPinPad(body, isChangeMode = true)
        }
    }

    private fun renderMainMenu(body: LinearLayout) {
        mainCommands.chunked(2).forEach { pair ->
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            if (pair.size == 1) {
                val cmd = pair[0]
                val centeredBtn = Button(service).apply {
                    text = "${cmd.digit}  ${cmd.label}"
                    textSize = 13f
                    isAllCaps = false
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#F1F5F9"))
                    background = roundedBg("#1E2733", "#334155", 10)
                    minHeight = dp(48)
                    minimumHeight = dp(48)
                    setOnClickListener { sendMainCommand(cmd) }
                }
                row.addView(
                    centeredBtn,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
                )
            } else {
                pair.forEachIndexed { idx, cmd ->
                    val btn = buildCommandTile(cmd) {
                        sendMainCommand(cmd)
                    }
                    row.addView(
                        btn,
                        LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                            if (idx == 0) marginEnd = dp(3) else marginStart = dp(3)
                        }
                    )
                }
            }
            body.addView(row)
        }

        body.addView(
            buildHangUpButton(),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(4)
            }
        )
    }

    private fun sendMainCommand(cmd: MenuCommand) {
        dtmfManager.sendDigit(
            digit = cmd.digit,
            masked = false,
            onStatus = ::updateStatus,
            onComplete = { success ->
                if (success && cmd.digit == "#") {
                    pinManager.resetEntry()
                    renderMode(PanelMode.PIN_ENTRY)
                    updateStatus("Введите PIN (без # в конце)", false)
                }
            }
        )
    }

    private fun renderAccessMenu(body: LinearLayout) {
        accessCommands.forEach { cmd ->
            val btn = Button(service).apply {
                text = "${cmd.digit}  ·  ${cmd.label}"
                textSize = 13.5f
                isAllCaps = false
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(Color.parseColor("#F1F5F9"))
                background = roundedBg("#1E2733", "#334155", 10)
                setPadding(dp(14), dp(6), dp(12), dp(6))
                minHeight = dp(48)
                minimumHeight = dp(48)
                setOnClickListener {
                    dtmfManager.sendDigit(
                        digit = cmd.digit,
                        masked = false,
                        onStatus = ::updateStatus,
                        onComplete = { success ->
                            if (success && cmd.digit == "*") {
                                pinManager.resetChange()
                                renderMode(PanelMode.PIN_CHANGE)
                                updateStatus("Слушайте: «Введите новый PIN-код»", false)
                            } else if (success && cmd.digit == "0") {
                                renderMode(PanelMode.MAIN)
                            }
                        }
                    )
                }
            }
            body.addView(
                btn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    bottomMargin = dp(6)
                }
            )
        }

        val footer = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val backMainBtn = makeSecondaryButton("← Основное меню") {
            renderMode(PanelMode.MAIN)
        }
        val backPinBtn = makeSecondaryButton("← Ввод PIN") {
            pinManager.resetEntry()
            renderMode(PanelMode.PIN_ENTRY)
            updateStatus("Введите PIN повторно", false)
        }
        footer.addView(backMainBtn, LinearLayout.LayoutParams(0, dp(40), 1.3f).apply { marginEnd = dp(4) })
        footer.addView(backPinBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(4) })
        body.addView(footer)
        body.addView(
            buildHangUpButton(),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(8)
            }
        )
    }

    private fun renderPinPad(body: LinearLayout, isChangeMode: Boolean) {
        val hint = TextView(service).apply {
            text = if (isChangeMode) {
                "Каждая цифра уходит сразу. Совпадение проверяет контроллер."
            } else {
                "Каждая цифра уходит сразу по DTMF. Символ # не добавляется."
            }
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(2), dp(0), dp(2), dp(6))
        }
        body.addView(hint)

        val mask = TextView(service).apply {
            text = pinManager.formatMask(if (isChangeMode) pinManager.changeLength else pinManager.entryLength)
            textSize = 20f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#F1F5F9"))
            background = roundedBg("#0B0F14", "#334155", 10)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        pinMaskView = mask
        body.addView(
            mask,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                bottomMargin = dp(8)
            }
        )

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("0")
        )
        rows.forEach { rowDigits ->
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            rowDigits.forEachIndexed { idx, digit ->
                val btn = Button(service).apply {
                    text = digit
                    textSize = 18f
                    typeface = Typeface.MONOSPACE
                    isAllCaps = false
                    setTextColor(Color.parseColor("#F1F5F9"))
                    background = roundedBg("#1E2733", "#334155", 10)
                    minHeight = dp(48)
                    minimumHeight = dp(48)
                    setOnClickListener {
                        if (!isChangeMode) {
                            cancelAutoAccessTimer()
                        }
                        dtmfManager.sendDigit(
                            digit = digit,
                            masked = true,
                            onStatus = ::updateStatus,
                            onComplete = { success ->
                                if (success) {
                                    if (isChangeMode) {
                                        pinManager.onChangeDigitSent()
                                        pinMaskView?.text = pinManager.formatMask(pinManager.changeLength)
                                    } else {
                                        pinManager.onEntryDigitSent()
                                        pinMaskView?.text = pinManager.formatMask(pinManager.entryLength)
                                        scheduleAutoAccessTransitionIfEnabled()
                                    }
                                }
                            }
                        )
                    }
                }
                val lp = if (rowDigits.size == 1) {
                    LinearLayout.LayoutParams(dp(96), dp(48))
                } else {
                    LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        if (idx > 0) marginStart = dp(6)
                    }
                }
                row.addView(btn, lp)
            }
            body.addView(row)
        }

        val actions = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }

        if (isChangeMode) {
            val back = makeSecondaryButton("← Меню доступа") {
                pinManager.resetChange()
                renderMode(PanelMode.ACCESS_MENU)
            }
            actions.addView(back, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)))
        } else {
            val back = makeSecondaryButton("← Меню") {
                pinManager.resetEntry()
                renderMode(PanelMode.MAIN)
            }
            val access = Button(service).apply {
                text = "Меню доступа"
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = roundedBg("#2563EB", "#3B82F6", 10)
                minHeight = dp(42)
                minimumHeight = dp(42)
                setOnClickListener {
                    pinManager.resetEntry()
                    renderMode(PanelMode.ACCESS_MENU)
                    updateStatus("Выберите команду доступа", false)
                }
            }
            actions.addView(back, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(4) })
            actions.addView(access, LinearLayout.LayoutParams(0, dp(42), 1.4f).apply { marginStart = dp(4) })
        }
        body.addView(actions)
        if (!isChangeMode) {
            body.addView(
                buildHangUpButton(),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    topMargin = dp(8)
                }
            )
        }
    }

    private fun buildHangUpButton(): ImageButton =
        ImageButton(service).apply {
            setImageDrawable(ContextCompat.getDrawable(service, R.drawable.ic_call_end))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = roundedBg("#DC2626", "#EF4444", 24)
            contentDescription = "Завершить вызов"
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener {
                cancelAutoAccessTimer()
                val ok = onHangUp()
                updateStatus(
                    if (ok) "Завершение вызова…" else "Кнопка завершения не найдена",
                    !ok
                )
            }
        }

    private fun buildCommandTile(cmd: MenuCommand, onClick: () -> Unit): LinearLayout =
        LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg("#1E2733", "#334155", 10)
            setPadding(dp(10), dp(6), dp(8), dp(6))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }

            val digitView = TextView(service).apply {
                text = cmd.digit
                textSize = 16f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(Color.parseColor("#60A5FA"))
                gravity = Gravity.CENTER
                minWidth = dp(20)
            }

            val labelView = TextView(service).apply {
                text = cmd.label
                textSize = 11.5f
                lineHeight = sp(14)
                setTextColor(Color.parseColor("#F1F5F9"))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(8)
                }
            }

            addView(digitView)
            addView(labelView)
        }

    private fun makeSecondaryButton(label: String, onClick: () -> Unit): Button =
        Button(service).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#CBD5E1"))
            background = roundedBg("#151C24", "#334155", 10)
            minHeight = dp(40)
            minimumHeight = dp(40)
            setOnClickListener { onClick() }
        }

    private fun updateStatus(text: String, isError: Boolean) {
        statusLine?.text = text
        statusLine?.setTextColor(
            Color.parseColor(if (isError) "#F87171" else "#93C5FD")
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragOrTap(target: View, moveContainer: View, onTap: () -> Unit) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        target.setOnTouchListener { _, event ->
            val lp = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                        lp.x = startX + dx
                        lp.y = (startY + dy).coerceAtLeast(dp(32))
                        runCatching { windowManager.updateViewLayout(moveContainer, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun marginStart(px: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = px }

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
            service.resources.displayMetrics
        ).toInt()

    private fun sp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            value.toFloat(),
            service.resources.displayMetrics
        ).toInt()

    companion object {
        private const val MIN_PIN_DIGITS_FOR_AUTO_MENU = 4
    }
}
