package ru.garagecontroller.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.atomic.AtomicBoolean

data class DigitClickResult(
    val found: Boolean,
    val clicked: Boolean,
    val reason: String
)

/**
 * Работает поверх штатного экрана вызова (подтверждён на устройстве: com.google.android.dialer),
 * не заменяя DW Contacts & Phone (com.dw.contacts).
 */
class AccessibilityController : AccessibilityService() {

    private var callMonitor: CallMonitor? = null
    private var dtmfManager: DtmfManager? = null
    private var floatingController: FloatingController? = null
    private val pinManager = PinManager()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isCallActive = false

    @Volatile
    private var isControllerCallConfirmed = false

    @Volatile
    private var initiatedControllerCallAtMs = 0L

    private var controllerMatchPollRunnable: Runnable? = null
    private var matchPollAttemptsLeft = 0
    private var warnedEmptyFilter = false

    private var pendingGestureRunnable: Runnable? = null
    private var gestureTimeoutRunnable: Runnable? = null
    private var activeGestureCancelFlag: AtomicBoolean? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        val dtmf = DtmfManager(this)
        dtmfManager = dtmf
        floatingController = FloatingController(
            service = this,
            dtmfManager = dtmf,
            pinManager = pinManager,
            onHangUp = ::endActiveCall
        )

        callMonitor = CallMonitor(this) { state ->
            val label = CallMonitor.labelFor(state)
            SessionLog.setCallState(label)
            mainHandler.post { handleCallState(state) }
        }
        callMonitor?.start()
        SessionLog.add("Служба Garage Controller активна")
    }

    fun markControllerCallInitiated() {
        initiatedControllerCallAtMs = System.currentTimeMillis()
    }

    private fun isRecentInitiatedControllerCall(): Boolean {
        val ts = initiatedControllerCallAtMs
        return ts > 0L && (System.currentTimeMillis() - ts) <= 45_000L
    }

    private fun handleCallState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                isCallActive = true
                if (!AppPrefs.isAutoShowEnabled(this)) {
                    SessionLog.add("Вызов активен (автопоказ выключен)")
                    return
                }

                if (!AppPrefs.isOnlyControllerEnabled(this)) {
                    confirmControllerCall("фильтр выключен")
                    return
                }

                if (isRecentInitiatedControllerCall()) {
                    initiatedControllerCallAtMs = 0L
                    confirmControllerCall("звонок из приложения")
                    return
                }

                isControllerCallConfirmed = false
                warnedEmptyFilter = false
                SessionLog.add("Вызов активен — проверка номера/имени контроллера…")
                startMatchPolling()
            }
            TelephonyManager.CALL_STATE_RINGING -> {
                isCallActive = false
                isControllerCallConfirmed = false
                stopMatchPolling()
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                isCallActive = false
                isControllerCallConfirmed = false
                initiatedControllerCallAtMs = 0L
                warnedEmptyFilter = false
                stopMatchPolling()
                cancelActiveGesture()
                dtmfManager?.cancelPending()
                pinManager.resetAll()
                floatingController?.resetAndHide()
                SessionLog.add("Вызов завершён — панель скрыта")
            }
        }
    }

    private fun confirmControllerCall(reason: String) {
        if (isControllerCallConfirmed) return
        isControllerCallConfirmed = true
        stopMatchPolling()
        SessionLog.add("Контроллер подтверждён ($reason) — панель показана")
        floatingController?.show(expand = AppPrefs.isAutoExpandEnabled(this))
    }

    private fun startMatchPolling() {
        stopMatchPolling()
        matchPollAttemptsLeft = 40
        checkAndConfirmControllerMatch()
        if (isControllerCallConfirmed || !isCallActive) return

        val task = object : Runnable {
            override fun run() {
                if (!isCallActive || isControllerCallConfirmed) {
                    stopMatchPolling()
                    return
                }
                checkAndConfirmControllerMatch()
                if (isControllerCallConfirmed) return

                matchPollAttemptsLeft--
                if (matchPollAttemptsLeft > 0) {
                    mainHandler.postDelayed(this, 600L)
                } else {
                    stopMatchPolling()
                }
            }
        }
        controllerMatchPollRunnable = task
        mainHandler.postDelayed(task, 500L)
    }

    private fun stopMatchPolling() {
        controllerMatchPollRunnable?.let { mainHandler.removeCallbacks(it) }
        controllerMatchPollRunnable = null
    }

    private fun checkAndConfirmControllerMatch() {
        val reason = detectControllerMatchInCallUi()
        if (reason != null) {
            confirmControllerCall(reason)
        }
    }

    private fun detectControllerMatchInCallUi(): String? {
        val savedPhone = AppPrefs.getPhoneNumber(this)
        val targetDigits = savedPhone.filter { it.isDigit() }
        val phoneSuffix = if (targetDigits.length >= 7) targetDigits.takeLast(7) else targetDigits
        val savedName = AppPrefs.getContactName(this).trim().lowercase()

        if (phoneSuffix.length < 3 && savedName.length < 2) {
            if (!warnedEmptyFilter) {
                warnedEmptyFilter = true
                SessionLog.add("Фильтр включён, но не заданы номер или имя контакта в настройках")
            }
            return null
        }

        val roots = collectCallFilterRoots()
        for (root in roots) {
            val matched = findControllerMatchInTree(root, phoneSuffix, savedName)
            if (matched != null) return matched
        }
        return null
    }

    private fun collectCallFilterRoots(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        val seen = mutableSetOf<Int>()

        fun consider(root: AccessibilityNodeInfo?) {
            if (root == null) return
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg != GOOGLE_DIALER_PKG && pkg != DW_CONTACTS_PKG) return
            val hash = System.identityHashCode(root)
            if (seen.add(hash)) {
                if (pkg == GOOGLE_DIALER_PKG) result.add(0, root) else result.add(root)
            }
        }

        consider(rootInActiveWindow)
        windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .forEach { consider(it.root) }

        return result
    }

    private fun findControllerMatchInTree(
        root: AccessibilityNodeInfo,
        phoneSuffix: String,
        savedNameLower: String
    ): String? {
        var visited = 0
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)

        while (stack.isNotEmpty() && visited < 250) {
            val node = stack.removeLast()
            visited++

            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()

            if (text.isNotEmpty()) {
                matchCandidate(text, phoneSuffix, savedNameLower)?.let { return it }
            }
            if (desc.isNotEmpty() && desc != text) {
                matchCandidate(desc, phoneSuffix, savedNameLower)?.let { return it }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                stack.addLast(child)
            }
        }
        return null
    }

    private fun matchCandidate(
        candidate: String,
        phoneSuffix: String,
        savedNameLower: String
    ): String? {
        if (savedNameLower.length >= 2 && candidate.lowercase().contains(savedNameLower)) {
            return "имя контакта"
        }
        if (phoneSuffix.length >= 3) {
            val digits = candidate.filter { it.isDigit() }
            if (digits.length >= phoneSuffix.length && digits.contains(phoneSuffix)) {
                return "номер телефона"
            }
        }
        return null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !isCallActive) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (!isControllerCallConfirmed) {
                if (AppPrefs.isAutoShowEnabled(this) &&
                    AppPrefs.isOnlyControllerEnabled(this) &&
                    (pkg == GOOGLE_DIALER_PKG || pkg == DW_CONTACTS_PKG)
                ) {
                    checkAndConfirmControllerMatch()
                }
                return
            }

            // Если пользователь свернул экран разговора в другое приложение — аккуратно сворачиваем панель в кнопку
            if (pkg.isNotEmpty() && pkg != packageName && pkg != GOOGLE_DIALER_PKG && pkg != "com.android.systemui") {
                floatingController?.collapseIfExpanded()
            }
        }
    }

    override fun onInterrupt() {
        stopMatchPolling()
        cancelActiveGesture()
        dtmfManager?.cancelPending()
    }

    override fun onDestroy() {
        stopMatchPolling()
        cancelActiveGesture()
        dtmfManager?.cancelPending()
        floatingController?.resetAndHide()
        callMonitor?.stop()
        callMonitor = null
        floatingController = null
        dtmfManager = null
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun refreshCallMonitor() {
        callMonitor?.stop()
        callMonitor?.start()
    }

    fun showOverlayManually(expand: Boolean = true) {
        mainHandler.post {
            floatingController?.show(expand = expand)
        }
    }

    fun hideOverlayManually() {
        mainHandler.post {
            floatingController?.hide()
        }
    }

    /**
     * Завершает активный вызов нажатием на штатную красную кнопку завершения
     * в com.google.android.dialer через AccessibilityService (DW Contacts не заменяется).
     */
    fun endActiveCall(): Boolean {
        cancelActiveGesture()
        dtmfManager?.cancelPending()

        val roots = collectDialerRoots()
        for (root in roots) {
            val byId = findFirst(root) { node ->
                val id = node.viewIdResourceName?.lowercase().orEmpty()
                id.contains("button_end_call") ||
                    id.contains("button_hangup") ||
                    id.contains("incall_end_call") ||
                    id.contains("end_call_button") ||
                    id.endsWith("/end_call") ||
                    id.contains("hangup") ||
                    id.contains("disconnect_call")
            }
            if (byId != null && performClickOnSelfOrParent(byId)) {
                SessionLog.add("Завершение вызова (кнопка сброса)")
                return true
            }

            val byLabel = findFirst(root) { node ->
                val text = normalize(node.text?.toString())
                val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                desc.contains("завершить вызов") ||
                    desc.contains("заверш") ||
                    desc.contains("положить трубку") ||
                    desc.contains("сброс") ||
                    desc.contains("end call") ||
                    desc.contains("hang up") ||
                    text.contains("заверш") ||
                    text.contains("endcall") ||
                    text.contains("hangup")
            }
            if (byLabel != null && performClickOnSelfOrParent(byLabel)) {
                SessionLog.add("Завершение вызова (по подписи)")
                return true
            }
        }

        SessionLog.add("Кнопка завершения вызова не найдена")
        return false
    }

    fun clickKeypadToggle(): Boolean {
        val roots = collectDialerRoots()
        for (root in roots) {
            // Подтверждённый на реальном устройстве viewId Google Phone
            val byConfirmedId = findFirst(root) { node ->
                val id = node.viewIdResourceName?.lowercase().orEmpty()
                id.endsWith("fixed_button__button_button_dialpad") ||
                    id.contains("button_dialpad") ||
                    id.contains("dialpad_button")
            }
            if (byConfirmedId != null && performClickOnSelfOrParent(byConfirmedId)) {
                return true
            }

            // Резервный поиск по тексту / contentDescription
            val byLabel = findFirst(root) { node ->
                val text = normalize(node.text?.toString())
                val desc = normalize(node.contentDescription?.toString())
                text.contains("клавиатур") || desc.contains("клавиатур") ||
                    text.contains("dialpad") || desc.contains("dialpad") ||
                    text.contains("keypad") || desc.contains("keypad")
            }
            if (byLabel != null && performClickOnSelfOrParent(byLabel)) {
                return true
            }
        }
        return false
    }

    fun clickDigitIfVisible(digit: String): DigitClickResult {
        val roots = collectDialerRoots()
        if (roots.isEmpty()) {
            return DigitClickResult(false, false, "нет окна вызова")
        }

        val node = findDigitNode(roots, digit)
            ?: return DigitClickResult(false, false, "клавиатура закрыта")

        val clickable = findClickableSelfOrParent(node)
        val ok = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        return DigitClickResult(true, ok, if (ok) "OK" else "кнопка недоступна")
    }

    /**
     * Ищет кнопку цифры в открытой клавиатуре com.google.android.dialer и удерживает её
     * жестом dispatchGesture в течение holdDurationMs (не менее 1200 мс).
     * Возвращает true, если кнопка найдена (и передача запущена или завершилась ошибкой узла),
     * либо false, если клавиатура сейчас свёрнута.
     */
    fun tryHoldDigit(
        digit: String,
        holdDurationMs: Long,
        onHoldStarted: () -> Unit,
        onResult: (DigitClickResult) -> Unit
    ): Boolean {
        val roots = collectDialerRoots()
        if (roots.isEmpty()) {
            return false
        }

        val node = findDigitNode(roots, digit) ?: return false
        val target = findClickableSelfOrParent(node)
        if (target == null) {
            onResult(DigitClickResult(true, false, "кнопка недоступна"))
            return true
        }

        val rect = Rect()
        target.getBoundsInScreen(rect)
        if (rect.isEmpty) {
            onResult(DigitClickResult(true, false, "пустые координаты кнопки"))
            return true
        }

        val duration = holdDurationMs.coerceIn(AppPrefs.MIN_DTMF_HOLD_MS, 3000L)
        val centerX = rect.exactCenterX()
        val centerY = rect.exactCenterY()

        cancelActiveGesture()
        val finished = AtomicBoolean(false)
        activeGestureCancelFlag = finished

        fun finishOnce(clicked: Boolean, reason: String) {
            if (!finished.compareAndSet(false, true)) return
            if (activeGestureCancelFlag === finished) {
                activeGestureCancelFlag = null
            }
            gestureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            gestureTimeoutRunnable = null
            pendingGestureRunnable = null
            floatingController?.setPassThrough(false)
            onResult(DigitClickResult(true, clicked, reason))
        }

        onHoldStarted()
        // Делаем оверлей временно прозрачным для касаний, чтобы жест попал в dialer под ним
        floatingController?.setPassThrough(true)

        val dispatchTask = Runnable {
            if (finished.get()) return@Runnable
            val path = Path().apply { moveTo(centerX, centerY) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
            val gesture = GestureDescription.Builder()
                .addStroke(stroke)
                .build()

            val timeoutTask = Runnable {
                finishOnce(false, "превышено время ожидания жеста")
            }
            gestureTimeoutRunnable = timeoutTask
            mainHandler.postDelayed(timeoutTask, duration + 600L)

            val dispatched = runCatching {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            finishOnce(true, "OK")
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            finishOnce(false, "жест отменён системой")
                        }
                    },
                    mainHandler
                )
            }.getOrDefault(false)

            if (!dispatched) {
                finishOnce(false, "жест отклонён системой")
            }
        }

        pendingGestureRunnable = dispatchTask
        mainHandler.postDelayed(dispatchTask, 60L)
        return true
    }

    fun cancelActiveGesture() {
        activeGestureCancelFlag?.set(true)
        activeGestureCancelFlag = null
        pendingGestureRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingGestureRunnable = null
        gestureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        gestureTimeoutRunnable = null
        floatingController?.setPassThrough(false)
    }

    private fun findDigitNode(roots: List<AccessibilityNodeInfo>, digit: String): AccessibilityNodeInfo? {
        val idTokens = DIGIT_VIEW_IDS[digit].orEmpty()
        val extraDescs = DIGIT_EXTRA_DESCS[digit].orEmpty()

        for (root in roots) {
            // 1. Точный viewId (подтверждённые на устройстве: zero, one, two, five, seven, nine, star, pound)
            val byId = findFirst(root) { node ->
                val localId = node.viewIdResourceName?.substringAfterLast("/")?.lowercase().orEmpty()
                localId.isNotEmpty() && idTokens.any { token ->
                    localId == token || localId.endsWith("_$token")
                }
            }
            if (byId != null) return byId

            // 2. contentDescription ("1,", "2,ABC", "2 ABC", "*", "#")
            val byDesc = findFirst(root) { node ->
                val raw = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                raw == digit ||
                    raw.startsWith("$digit,") ||
                    raw.startsWith("$digit ") ||
                    raw.startsWith("$digit\n") ||
                    (extraDescs.isNotEmpty() && extraDescs.any { raw.contains(it) })
            }
            if (byDesc != null) return byDesc

            // 3. Точное совпадение текста
            val byText = findFirst(root) { node ->
                normalize(node.text?.toString()) == digit
            }
            if (byText != null) return byText
        }
        return null
    }

    private fun collectDialerRoots(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        val seen = mutableSetOf<Int>()

        fun consider(root: AccessibilityNodeInfo?) {
            if (root == null) return
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg.isEmpty() || pkg == packageName) return
            val hash = System.identityHashCode(root)
            if (seen.add(hash)) {
                // Предпочитаем окно com.google.android.dialer в начале списка
                if (pkg == GOOGLE_DIALER_PKG) {
                    result.add(0, root)
                } else {
                    result.add(root)
                }
            }
        }

        consider(rootInActiveWindow)
        windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .forEach { consider(it.root) }

        return result
    }

    private fun findClickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= 4) {
            if (current.isClickable && current.isEnabled) {
                return current
            }
            current = current.parent
            depth++
        }
        return null
    }

    private fun performClickOnSelfOrParent(node: AccessibilityNodeInfo): Boolean =
        findClickableSelfOrParent(node)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    private fun findFirst(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirst(child, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun normalize(raw: String?): String =
        raw.orEmpty()
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
            .lowercase()

    companion object {
        const val GOOGLE_DIALER_PKG = "com.google.android.dialer"
        const val DW_CONTACTS_PKG = "com.dw.contacts"

        private val DIGIT_VIEW_IDS: Map<String, List<String>> = mapOf(
            "0" to listOf("zero", "digit_0", "btn_0"),
            "1" to listOf("one", "digit_1", "btn_1"),
            "2" to listOf("two", "digit_2", "btn_2"),
            "3" to listOf("three", "digit_3", "btn_3"),
            "4" to listOf("four", "digit_4", "btn_4"),
            "5" to listOf("five", "digit_5", "btn_5"),
            "6" to listOf("six", "digit_6", "btn_6"),
            "7" to listOf("seven", "digit_7", "btn_7"),
            "8" to listOf("eight", "digit_8", "btn_8"),
            "9" to listOf("nine", "digit_9", "btn_9"),
            "*" to listOf("star", "asterisk", "digit_star"),
            "#" to listOf("pound", "hash", "digit_pound")
        )

        private val DIGIT_EXTRA_DESCS: Map<String, List<String>> = mapOf(
            "*" to listOf("*", "star", "звездоч", "звёздоч"),
            "#" to listOf("#", "pound", "hash", "решет", "решёт")
        )

        @Volatile
        var instance: AccessibilityController? = null
            private set
    }
}
