package ru.garagecontroller.app.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.garagecontroller.app.GarageControllerApp
import ru.garagecontroller.app.model.AppScreen
import ru.garagecontroller.app.model.GsmCallState
import ru.garagecontroller.app.telecom.CallManager
import ru.garagecontroller.app.telecom.DtmfSendResult

data class GarageUiState(
    val screen: AppScreen = AppScreen.MAIN,
    val callState: GsmCallState = GsmCallState.IDLE,
    val phoneNumber: String = "",
    val isSpeakerEnabled: Boolean = false,
    val isSendingDtmf: Boolean = false,
    val maskedPinLength: Int = 0,
    val maskedNewPinLength: Int = 0,
    val callDurationSeconds: Long = 0L,
    val statusNotice: String? = null,
    val errorMessage: String? = null,
    val isDefaultDialer: Boolean = false
)

class GarageControllerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as GarageControllerApp).controllerRepository

    private val screenFlow = MutableStateFlow(AppScreen.MAIN)
    // Хранится только количество нажатий для маски ●, сами цифры PIN не сохраняются.
    private val maskedPinLengthFlow = MutableStateFlow(0)
    private val maskedNewPinLengthFlow = MutableStateFlow(0)
    private val callDurationFlow = MutableStateFlow(0L)
    private val statusNoticeFlow = MutableStateFlow<String?>(null)
    private val isDefaultDialerFlow = MutableStateFlow(CallManager.isDefaultDialer(application))

    val uiState: StateFlow<GarageUiState> = combine(
        screenFlow,
        CallManager.callState,
        repository.phoneNumberFlow,
        CallManager.isSpeakerEnabled,
        CallManager.isSendingDtmf,
        maskedPinLengthFlow,
        maskedNewPinLengthFlow,
        callDurationFlow,
        statusNoticeFlow,
        CallManager.lastError,
        isDefaultDialerFlow
    ) { values ->
        GarageUiState(
            screen = values[0] as AppScreen,
            callState = values[1] as GsmCallState,
            phoneNumber = values[2] as String,
            isSpeakerEnabled = values[3] as Boolean,
            isSendingDtmf = values[4] as Boolean,
            maskedPinLength = values[5] as Int,
            maskedNewPinLength = values[6] as Int,
            callDurationSeconds = values[7] as Long,
            statusNotice = values[8] as String?,
            errorMessage = values[9] as String?,
            isDefaultDialer = values[10] as Boolean
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GarageUiState()
    )

    init {
        viewModelScope.launch {
            CallManager.callState.collect { state ->
                if (state == GsmCallState.ENDED) {
                    resetTemporarySessionState()
                    delay(1_800)
                    CallManager.acknowledgeCallEnded()
                }
            }
        }

        viewModelScope.launch {
            while (true) {
                val startedAt = CallManager.connectedAtMillis.value
                callDurationFlow.value = if (startedAt != null) {
                    (System.currentTimeMillis() - startedAt) / 1_000L
                } else {
                    0L
                }
                delay(1_000L)
            }
        }
    }

    fun refreshDialerRole(context: Context) {
        isDefaultDialerFlow.value = CallManager.isDefaultDialer(context)
    }

    fun navigateTo(screen: AppScreen) {
        statusNoticeFlow.value = null
        CallManager.clearError()
        screenFlow.value = screen
    }

    fun startCall(context: Context) {
        val number = uiState.value.phoneNumber
        if (number.isBlank()) {
            statusNoticeFlow.value = "Сначала укажите номер телефона контроллера в настройках"
            screenFlow.value = AppScreen.SETTINGS
            return
        }
        statusNoticeFlow.value = null
        CallManager.placeGsmCall(context, number)
    }

    fun onMainCommandClick(context: Context, digit: Char) {
        val state = CallManager.callState.value

        // Кнопка # всегда открывает экран ввода PIN — в том числе до ответа контроллера,
        // чтобы пользователь слушал динамик и сразу начинал ввод цифр.
        if (digit == '#') {
            if (state == GsmCallState.IDLE || state == GsmCallState.ENDED) {
                startCall(context)
                maskedPinLengthFlow.value = 0
                screenFlow.value = AppScreen.PIN_ENTRY
                statusNoticeFlow.value = "Слушайте ответ контроллера в динамике"
                return
            }
            if (state == GsmCallState.DIALING || state == GsmCallState.RINGING) {
                maskedPinLengthFlow.value = 0
                screenFlow.value = AppScreen.PIN_ENTRY
                statusNoticeFlow.value = "Ввод PIN доступен до ответа контроллера"
                return
            }
        }

        if (state == GsmCallState.IDLE || state == GsmCallState.ENDED) {
            startCall(context)
            statusNoticeFlow.value = "После ответа контроллера нажмите кнопку повторно"
            return
        }
        if (state != GsmCallState.ACTIVE) {
            statusNoticeFlow.value = "Ожидание ответа контроллера…"
            return
        }

        viewModelScope.launch {
            val result = CallManager.sendDtmf(digit, isSensitivePin = false)
            if (result is DtmfSendResult.Sent) {
                statusNoticeFlow.value = "Отправлен DTMF: $digit"
                if (digit == '#') {
                    maskedPinLengthFlow.value = 0
                    screenFlow.value = AppScreen.PIN_ENTRY
                }
            }
        }
    }

    fun onPinDigitClick(digit: Char) {
        val state = CallManager.callState.value
        val inCall = state == GsmCallState.DIALING ||
            state == GsmCallState.RINGING ||
            state == GsmCallState.ACTIVE
        if (!inCall) {
            statusNoticeFlow.value = "Сначала начните звонок на контроллер"
            return
        }
        viewModelScope.launch {
            // allowBeforeAnswer = true: разрешаем ввод PIN до официального STATE_ACTIVE,
            // пользователь отслеживает голосовой ответ контроллера в динамике.
            val result = CallManager.sendDtmf(
                digit = digit,
                isSensitivePin = true,
                allowBeforeAnswer = true
            )
            if (result is DtmfSendResult.Sent) {
                maskedPinLengthFlow.value += 1
                statusNoticeFlow.value = "Цифра отправлена (контроллер проверяет PIN)"
            }
        }
    }

    fun openAccessMenuAfterVoiceConfirmation() {
        maskedPinLengthFlow.value = 0
        statusNoticeFlow.value = "Меню управления доступом"
        screenFlow.value = AppScreen.ACCESS_MENU
    }

    fun onAccessCommandClick(digit: Char) {
        if (CallManager.callState.value != GsmCallState.ACTIVE) {
            statusNoticeFlow.value = "Нет активного соединения"
            return
        }
        viewModelScope.launch {
            val result = CallManager.sendDtmf(digit, isSensitivePin = false)
            if (result is DtmfSendResult.Sent) {
                when (digit) {
                    '*' -> {
                        maskedNewPinLengthFlow.value = 0
                        statusNoticeFlow.value = "Слушайте голосовую подсказку контроллера"
                        screenFlow.value = AppScreen.PIN_CHANGE
                    }
                    '0' -> {
                        statusNoticeFlow.value = "Отправлена отмена (0)"
                        screenFlow.value = AppScreen.MAIN
                    }
                    else -> {
                        statusNoticeFlow.value = "Отправлен DTMF: $digit"
                    }
                }
            }
        }
    }

    fun onPinChangeDigitClick(digit: Char) {
        if (CallManager.callState.value != GsmCallState.ACTIVE) {
            statusNoticeFlow.value = "Нет активного соединения"
            return
        }
        viewModelScope.launch {
            val result = CallManager.sendDtmf(digit, isSensitivePin = true)
            if (result is DtmfSendResult.Sent) {
                maskedNewPinLengthFlow.value += 1
                statusNoticeFlow.value = "Цифра нового PIN отправлена контроллеру"
            }
        }
    }

    fun toggleSpeakerphone() {
        CallManager.toggleSpeakerphone()
    }

    fun endCall() {
        CallManager.disconnectCall()
    }

    fun savePhoneNumber(phone: String) {
        viewModelScope.launch {
            repository.savePhoneNumber(phone)
            statusNoticeFlow.value = "Номер телефона сохранён"
        }
    }

    private fun resetTemporarySessionState() {
        maskedPinLengthFlow.value = 0
        maskedNewPinLengthFlow.value = 0
        callDurationFlow.value = 0L
        statusNoticeFlow.value = null
        if (screenFlow.value != AppScreen.SETTINGS) {
            screenFlow.value = AppScreen.MAIN
        }
    }
}
