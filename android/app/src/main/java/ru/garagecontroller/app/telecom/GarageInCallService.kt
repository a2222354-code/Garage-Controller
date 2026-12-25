package ru.garagecontroller.app.telecom

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import ru.garagecontroller.app.MainActivity

/**
 * Работает только когда приложение выбрано приложением телефона по умолчанию (ROLE_DIALER).
 * Передаёт объект Call в CallManager для управления DTMF (в т.ч. до ответа контроллера) и завершения вызова.
 */
class GarageInCallService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        CallManager.attachInCallService(this)
    }

    override fun onDestroy() {
        CallManager.detachInCallService(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.onCallAdded(call)

        val openUiIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        startActivity(openUiIntent)
    }

    override fun onCallRemoved(call: Call) {
        CallManager.onCallRemoved(call)
        super.onCallRemoved(call)
    }

    @Deprecated("Deprecated in Android 14+, kept for Android 8-13 compatibility")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        CallManager.onAudioStateChanged(audioState)
    }
}
