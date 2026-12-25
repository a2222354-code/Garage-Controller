package ru.garagecontroller.app.telecom

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.garagecontroller.app.model.GsmCallState

object CallManager {

    private var appContext: Context? = null
    private var inCallServiceRef: GarageInCallService? = null
    private var activeCall: Call? = null
    private val dtmfDispatcher = DtmfDispatcher()

    private val _callState = MutableStateFlow(GsmCallState.IDLE)
    val callState: StateFlow<GsmCallState> = _callState.asStateFlow()

    private val _isSpeakerEnabled = MutableStateFlow(false)
    val isSpeakerEnabled: StateFlow<Boolean> = _isSpeakerEnabled.asStateFlow()

    private val _connectedAtMillis = MutableStateFlow<Long?>(null)
    val connectedAtMillis: StateFlow<Long?> = _connectedAtMillis.asStateFlow()

    private val _isSendingDtmf = MutableStateFlow(false)
    val isSendingDtmf: StateFlow<Boolean> = _isSendingDtmf.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            updateCallState(state)
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun attachInCallService(service: GarageInCallService) {
        inCallServiceRef = service
    }

    fun detachInCallService(service: GarageInCallService) {
        if (inCallServiceRef === service) {
            inCallServiceRef = null
        }
    }

    fun onCallAdded(call: Call) {
        activeCall?.unregisterCallback(callCallback)
        activeCall = call
        call.registerCallback(callCallback)
        _lastError.value = null
        updateCallState(resolveState(call))
    }

    fun onCallRemoved(call: Call) {
        if (activeCall === call) {
            call.unregisterCallback(callCallback)
            activeCall = null
            _connectedAtMillis.value = null
            _isSpeakerEnabled.value = false
            _isSendingDtmf.value = false
            _callState.value = GsmCallState.ENDED
        }
    }

    fun onAudioStateChanged(audioState: CallAudioState?) {
        _isSpeakerEnabled.value = audioState?.route == CallAudioState.ROUTE_SPEAKER
    }

    fun isDefaultDialer(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom?.defaultDialerPackage == context.packageName
        }
    }

    fun createDefaultDialerRequestIntent(context: Context): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else {
                null
            }
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(
                    TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                    context.packageName
                )
            }
        }
    }

    fun placeGsmCall(context: Context, rawPhoneNumber: String): Boolean {
        val sanitized = rawPhoneNumber.filter { it.isDigit() || it == '+' }
        if (sanitized.isBlank()) {
            _lastError.value = "Укажите номер телефона контроллера в настройках"
            return false
        }

        _lastError.value = null
        val uri = Uri.fromParts("tel", sanitized, null)
        return try {
            val intent = Intent(Intent.ACTION_CALL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            _callState.value = GsmCallState.DIALING
            true
        } catch (se: SecurityException) {
            _lastError.value = "Нет разрешения на совершение телефонных звонков"
            false
        } catch (t: Throwable) {
            _lastError.value = "Не удалось начать вызов: ${t.message ?: "неизвестная ошибка"}"
            false
        }
    }

    suspend fun sendDtmf(
        digit: Char,
        isSensitivePin: Boolean,
        allowBeforeAnswer: Boolean = false
    ): DtmfSendResult {
        if (_isSendingDtmf.value) {
            return DtmfSendResult.Busy
        }
        _isSendingDtmf.value = true
        return try {
            val result = dtmfDispatcher.sendSingleTone(
                call = activeCall,
                digit = digit,
                isSensitivePin = isSensitivePin,
                allowBeforeAnswer = allowBeforeAnswer
            )
            when (result) {
                is DtmfSendResult.NoActiveCall -> {
                    _lastError.value = "Сначала начните звонок на контроллер"
                }
                is DtmfSendResult.Failed -> {
                    _lastError.value = result.reason
                }
                else -> Unit
            }
            result
        } finally {
            _isSendingDtmf.value = false
        }
    }

    fun toggleSpeakerphone() {
        val service = inCallServiceRef ?: return
        val nextRoute = if (_isSpeakerEnabled.value) {
            CallAudioState.ROUTE_EARPIECE
        } else {
            CallAudioState.ROUTE_SPEAKER
        }
        service.setAudioRoute(nextRoute)
    }

    fun disconnectCall() {
        val call = activeCall
        if (call != null) {
            runCatching { call.stopDtmfTone() }
            call.disconnect()
        } else {
            _callState.value = GsmCallState.IDLE
        }
    }

    fun acknowledgeCallEnded() {
        if (_callState.value == GsmCallState.ENDED) {
            _callState.value = GsmCallState.IDLE
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    private fun updateCallState(androidState: Int) {
        when (androidState) {
            Call.STATE_NEW,
            Call.STATE_CONNECTING,
            Call.STATE_SELECT_PHONE_ACCOUNT -> {
                _callState.value = GsmCallState.DIALING
            }
            Call.STATE_DIALING,
            Call.STATE_RINGING -> {
                _callState.value = GsmCallState.RINGING
            }
            Call.STATE_ACTIVE -> {
                if (_connectedAtMillis.value == null) {
                    _connectedAtMillis.value = System.currentTimeMillis()
                }
                _callState.value = GsmCallState.ACTIVE
            }
            Call.STATE_DISCONNECTED,
            Call.STATE_DISCONNECTING -> {
                _connectedAtMillis.value = null
                _isSendingDtmf.value = false
                _callState.value = GsmCallState.ENDED
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveState(call: Call): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details.state
        } else {
            call.state
        }
}
