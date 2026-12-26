package ru.garagecontroller.a11y

import android.os.Handler
import android.os.Looper
import java.util.Locale

/**
 * Гарантирует одиночную отправку каждой DTMF-команды через долгое нажатие жестом
 * (не менее 1200 мс, по умолчанию 1250 мс) с защитой от случайного повторного нажатия.
 * Если цифровая клавиатура свёрнута, сначала открывает её, ждёт завершения анимации
 * и только затем удерживает нужную кнопку.
 */
class DtmfManager(
    private val service: AccessibilityController
) {
    private val handler = Handler(Looper.getMainLooper())
    private var activeToken: Int = 0

    @Volatile
    var isBusy: Boolean = false
        private set

    fun sendDigit(
        digit: String,
        masked: Boolean,
        onStatus: (text: String, isError: Boolean) -> Unit,
        onComplete: (success: Boolean) -> Unit
    ) {
        if (isBusy) {
            onStatus("Дождитесь завершения передачи", false)
            return
        }

        isBusy = true
        val token = ++activeToken
        val debounceMs = AppPrefs.getDebounceMs(service)
        val openDelayMs = AppPrefs.getDialpadDelayMs(service)
        val holdMs = AppPrefs.getDtmfHoldMs(service)
        val holdLabel = formatHoldSeconds(holdMs)
        val displayToken = if (masked) "●" else digit

        // Попытка 1: если клавиатура уже открыта — сразу удерживаем цифру жестом
        val startedDirect = service.tryHoldDigit(
            digit = digit,
            holdDurationMs = holdMs,
            onHoldStarted = {
                if (token == activeToken) {
                    val msg = if (masked) {
                        "Передача PIN: ● ($holdLabel с)…"
                    } else {
                        "Передача: [$displayToken] ($holdLabel с)…"
                    }
                    onStatus(msg, false)
                }
            },
            onResult = { result ->
                if (token == activeToken) {
                    finishAttempt(
                        token = token,
                        digit = digit,
                        masked = masked,
                        success = result.clicked,
                        reason = result.reason,
                        holdLabel = holdLabel,
                        debounceMs = debounceMs,
                        onStatus = onStatus,
                        onComplete = onComplete
                    )
                }
            }
        )
        if (startedDirect) {
            return
        }

        // Клавиатура свёрнута — открываем её через подтверждённый ID BUTTON_DIALPAD
        onStatus("Открываю клавиатуру…", false)
        val opened = service.clickKeypadToggle()
        if (!opened) {
            finishAttempt(
                token = token,
                digit = digit,
                masked = masked,
                success = false,
                reason = "Не найдено окно вызова или кнопка клавиатуры",
                holdLabel = holdLabel,
                debounceMs = debounceMs,
                onStatus = onStatus,
                onComplete = onComplete
            )
            return
        }

        // Ждём появления кнопок клавиатуры (до 3 попыток)
        waitAndHoldDigit(
            token = token,
            digit = digit,
            masked = masked,
            holdMs = holdMs,
            holdLabel = holdLabel,
            attemptsLeft = 3,
            stepDelayMs = openDelayMs,
            debounceMs = debounceMs,
            onStatus = onStatus,
            onComplete = onComplete
        )
    }

    private fun waitAndHoldDigit(
        token: Int,
        digit: String,
        masked: Boolean,
        holdMs: Long,
        holdLabel: String,
        attemptsLeft: Int,
        stepDelayMs: Long,
        debounceMs: Long,
        onStatus: (text: String, isError: Boolean) -> Unit,
        onComplete: (success: Boolean) -> Unit
    ) {
        handler.postDelayed({
            if (token != activeToken) return@postDelayed
            val displayToken = if (masked) "●" else digit
            val started = service.tryHoldDigit(
                digit = digit,
                holdDurationMs = holdMs,
                onHoldStarted = {
                    if (token == activeToken) {
                        val msg = if (masked) {
                            "Передача PIN: ● ($holdLabel с)…"
                        } else {
                            "Передача: [$displayToken] ($holdLabel с)…"
                        }
                        onStatus(msg, false)
                    }
                },
                onResult = { result ->
                    if (token == activeToken) {
                        finishAttempt(
                            token = token,
                            digit = digit,
                            masked = masked,
                            success = result.clicked,
                            reason = result.reason,
                            holdLabel = holdLabel,
                            debounceMs = debounceMs,
                            onStatus = onStatus,
                            onComplete = onComplete
                        )
                    }
                }
            )
            if (started) {
                return@postDelayed
            }

            if (attemptsLeft > 1) {
                waitAndHoldDigit(
                    token = token,
                    digit = digit,
                    masked = masked,
                    holdMs = holdMs,
                    holdLabel = holdLabel,
                    attemptsLeft = attemptsLeft - 1,
                    stepDelayMs = 140L,
                    debounceMs = debounceMs,
                    onStatus = onStatus,
                    onComplete = onComplete
                )
            } else {
                finishAttempt(
                    token = token,
                    digit = digit,
                    masked = masked,
                    success = false,
                    reason = "Клавиатура не открылась или кнопка не найдена",
                    holdLabel = holdLabel,
                    debounceMs = debounceMs,
                    onStatus = onStatus,
                    onComplete = onComplete
                )
            }
        }, stepDelayMs)
    }

    private fun finishAttempt(
        token: Int,
        digit: String,
        masked: Boolean,
        success: Boolean,
        reason: String,
        holdLabel: String,
        debounceMs: Long,
        onStatus: (text: String, isError: Boolean) -> Unit,
        onComplete: (success: Boolean) -> Unit
    ) {
        if (token != activeToken) return
        val displayToken = if (masked) "●" else digit
        if (success) {
            onStatus("Отправлено: $displayToken ($holdLabel с)", false)
            SessionLog.add(
                if (masked) "DTMF PIN: ● (OK, $holdLabel с)" else "DTMF [$digit]: OK ($holdLabel с)"
            )
        } else {
            onStatus("Ошибка: $reason", true)
            SessionLog.add(
                if (masked) "DTMF PIN: ● (ошибка: $reason)" else "DTMF [$digit]: ошибка ($reason)"
            )
        }

        onComplete(success)
        handler.postDelayed({
            if (token == activeToken) {
                isBusy = false
            }
        }, debounceMs)
    }

    fun cancelPending() {
        activeToken++
        handler.removeCallbacksAndMessages(null)
        service.cancelActiveGesture()
        isBusy = false
    }

    private fun formatHoldSeconds(ms: Long): String {
        val raw = String.format(Locale.forLanguageTag("ru-RU"), "%.2f", ms / 1000.0)
        return raw.trimEnd('0').trimEnd(',')
    }
}
