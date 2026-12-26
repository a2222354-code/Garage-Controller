package ru.garagecontroller.app.telecom

import android.os.Build
import android.telecom.Call
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import ru.garagecontroller.app.model.GsmCommands

/**
 * Гарантирует:
 * 1. DTMF отправляется при любом живом GSM-вызове (включая фазу набора/ожидания ответа,
 *    когда allowBeforeAnswer = true — пользователь ориентируется на голосовой ответ в динамике).
 * 2. Один вызов playDtmfTone -> фиксированная длительность -> stopDtmfTone.
 * 3. Случайные повторные нажатия во время передачи игнорируются.
 * 4. Цифры PIN нигде не логируются.
 */
class DtmfDispatcher(
    private val toneDurationMs: Long = 1250L,
    private val guardPauseMs: Long = 200L
) {
    private val sendMutex = Mutex()

    suspend fun sendSingleTone(
        call: Call?,
        digit: Char,
        isSensitivePin: Boolean,
        allowBeforeAnswer: Boolean
    ): DtmfSendResult {
        if (digit !in GsmCommands.validDtmfChars) {
            return DtmfSendResult.InvalidDigit
        }
        if (call == null || !canTransmitOnCall(call, allowBeforeAnswer)) {
            return DtmfSendResult.NoActiveCall
        }

        // Защита от случайного двойного нажатия
        if (!sendMutex.tryLock()) {
            return DtmfSendResult.Busy
        }

        return try {
            if (!canTransmitOnCall(call, allowBeforeAnswer)) {
                return DtmfSendResult.NoActiveCall
            }

            call.playDtmfTone(digit)
            delay(toneDurationMs)
            call.stopDtmfTone()
            delay(guardPauseMs)

            DtmfSendResult.Sent(masked = isSensitivePin)
        } catch (t: Throwable) {
            runCatching { call.stopDtmfTone() }
            DtmfSendResult.Failed(t.message ?: "Ошибка отправки DTMF")
        } finally {
            sendMutex.unlock()
        }
    }

    @Suppress("DEPRECATION")
    private fun canTransmitOnCall(call: Call, allowBeforeAnswer: Boolean): Boolean = runCatching {
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details.state
        } else {
            call.state
        }

        if (allowBeforeAnswer) {
            state != Call.STATE_DISCONNECTED && state != Call.STATE_DISCONNECTING
        } else {
            state == Call.STATE_ACTIVE
        }
    }.getOrDefault(false)
}

sealed interface DtmfSendResult {
    data class Sent(val masked: Boolean) : DtmfSendResult
    data object Busy : DtmfSendResult
    data object NoActiveCall : DtmfSendResult
    data object InvalidDigit : DtmfSendResult
    data class Failed(val reason: String) : DtmfSendResult
}
