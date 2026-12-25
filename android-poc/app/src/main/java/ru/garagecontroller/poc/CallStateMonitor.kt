package ru.garagecontroller.poc

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

class CallStateMonitor(
    private val context: Context,
    private val onStateChanged: (Int) -> Unit
) {
    private val telephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private var telephonyCallback: TelephonyCallback? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null
    private var registered = false

    fun hasReadPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (registered || telephonyManager == null || !hasReadPhoneStatePermission()) {
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        onStateChanged(state)
                    }
                }
                telephonyCallback = callback
                telephonyManager.registerTelephonyCallback(context.mainExecutor, callback)
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in API 31")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        onStateChanged(state)
                    }
                }
                legacyListener = listener
                @Suppress("DEPRECATION")
                telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            }
            registered = true
            PocLogStore.addLog("CallStateMonitor: запущен")
        } catch (se: SecurityException) {
            PocLogStore.addLog("CallStateMonitor: нет разрешения READ_PHONE_STATE")
        } catch (t: Throwable) {
            PocLogStore.addLog("CallStateMonitor: ошибка запуска — ${t.message}")
        }
    }

    fun stop() {
        if (!registered || telephonyManager == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                telephonyCallback?.let { telephonyManager.unregisterTelephonyCallback(it) }
                telephonyCallback = null
            } else {
                @Suppress("DEPRECATION")
                legacyListener?.let {
                    telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
                }
                legacyListener = null
            }
        } catch (_: Throwable) {
            // Ignore cleanup errors
        } finally {
            registered = false
        }
    }

    companion object {
        fun stateLabel(state: Int): String = when (state) {
            TelephonyManager.CALL_STATE_IDLE -> "IDLE (ожидание)"
            TelephonyManager.CALL_STATE_RINGING -> "RINGING (входящий)"
            TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK (вызов / разговор)"
            else -> "UNKNOWN ($state)"
        }
    }
}
