import type { AndroidProjectFile } from '../types/gsm';

export const CORE_KOTLIN_FILES: AndroidProjectFile[] = [
  {
    path: 'app/src/main/java/ru/garagecontroller/app/GarageControllerApp.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Точка входа Application: инициализирует хранилище номера телефона и менеджер звонков',
    content: `package ru.garagecontroller.app

import android.app.Application
import ru.garagecontroller.app.data.ControllerRepository
import ru.garagecontroller.app.telecom.CallManager

class GarageControllerApp : Application() {

    lateinit var controllerRepository: ControllerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        controllerRepository = ControllerRepository(this)
        CallManager.initialize(this)
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/model/ControllerModels.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Модели состояний звонка, экранов и таблиц DTMF-команд Garage Controller',
    content: `package ru.garagecontroller.app.model

enum class GsmCallState(val label: String) {
    IDLE("Готов к вызову"),
    DIALING("Вызов выполняется"),
    RINGING("Ожидание ответа"),
    ACTIVE("Соединение установлено"),
    ENDED("Соединение завершено")
}

enum class AppScreen {
    MAIN,
    PIN_ENTRY,
    ACCESS_MENU,
    PIN_CHANGE,
    SETTINGS
}

enum class CommandCategory {
    STANDBY,
    DEVICE,
    DANGER,
    SYSTEM,
    ACCESS
}

data class DtmfCommand(
    val digit: Char,
    val label: String,
    val description: String,
    val category: CommandCategory
)

object GsmCommands {
    val mainMenu: List<DtmfCommand> = listOf(
        DtmfCommand('1', "Дежурный режим 30 минут", "Передать цифру 1", CommandCategory.STANDBY),
        DtmfCommand('2', "Дежурный режим 1 час", "Передать цифру 2", CommandCategory.STANDBY),
        DtmfCommand('3', "Компьютер", "Передать цифру 3", CommandCategory.DEVICE),
        DtmfCommand('4', "Кондиционер", "Передать цифру 4", CommandCategory.DEVICE),
        DtmfCommand('5', "Лампа", "Передать цифру 5", CommandCategory.DEVICE),
        DtmfCommand('6', "Прожектор", "Передать цифру 6", CommandCategory.DEVICE),
        DtmfCommand('7', "Розетки", "Передать цифру 7", CommandCategory.DEVICE),
        DtmfCommand('0', "Состояние системы", "Передать цифру 0", CommandCategory.SYSTEM),
        DtmfCommand('*', "Голосовое меню", "Передать символ *", CommandCategory.SYSTEM),
        DtmfCommand('#', "Вход по PIN-коду", "Передать символ #", CommandCategory.ACCESS)
    )

    val powerOffAll = DtmfCommand(
        digit = '9',
        label = "Выключить всё",
        description = "Передать цифру 9",
        category = CommandCategory.DANGER
    )

    val accessMenu: List<DtmfCommand> = listOf(
        DtmfCommand('1', "Открыть дверь", "Команда открытия двери", CommandCategory.ACCESS),
        DtmfCommand('2', "Открыть ворота", "Команда открытия ворот", CommandCategory.ACCESS),
        DtmfCommand('3', "Открыть ворота полностью", "Команда полного открытия ворот", CommandCategory.ACCESS),
        DtmfCommand('*', "Сменить PIN-код", "Переход к смене PIN", CommandCategory.SYSTEM),
        DtmfCommand('0', "Отмена", "Отмена текущей операции", CommandCategory.SYSTEM)
    )

    val validDtmfChars: Set<Char> = setOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#'
    )
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/data/ControllerRepository.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Хранение единственного номера телефона контроллера в DataStore (PIN никогда не сохраняется)',
    content: `package ru.garagecontroller.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.controllerDataStore by preferencesDataStore(name = "garage_controller_settings")

/**
 * Хранит только один номер телефона контроллера.
 * PIN-код намеренно не сохраняется и не сериализуется.
 */
class ControllerRepository(private val context: Context) {

    private object Keys {
        val CONTROLLER_PHONE = stringPreferencesKey("controller_phone_number")
    }

    val phoneNumberFlow: Flow<String> =
        context.controllerDataStore.data.map { prefs ->
            prefs[Keys.CONTROLLER_PHONE].orEmpty()
        }

    suspend fun savePhoneNumber(phoneNumber: String) {
        val sanitized = phoneNumber.trim()
        context.controllerDataStore.edit { prefs ->
            prefs[Keys.CONTROLLER_PHONE] = sanitized
        }
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/telecom/DtmfDispatcher.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Отправка DTMF во время соединения и до ответа контроллера (пока существует живой вызов Call)',
    content: `package ru.garagecontroller.app.telecom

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
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/telecom/CallManager.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Управление активным GSM-вызовом, ранним вводом PIN, динамиком и ролью ROLE_DIALER',
    content: `package ru.garagecontroller.app.telecom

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
            _lastError.value = "Не удалось начать вызов: \${t.message ?: "неизвестная ошибка"}"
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
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/telecom/GarageInCallService.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Системная служба InCallService: связывает Android Telecom с экраном управления Garage Controller',
    content: `package ru.garagecontroller.app.telecom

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
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/GarageControllerViewModel.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'ViewModel: один номер телефона, ввод PIN до ответа контроллера и сброс состояния при завершении',
    content: `package ru.garagecontroller.app.ui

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
                statusNoticeFlow.value = "Отправлен DTMF: \$digit"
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
                        statusNoticeFlow.value = "Отправлен DTMF: \$digit"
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
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/MainActivity.kt',
    language: 'kotlin',
    group: 'Ядро и Telecom API',
    description: 'Главная Activity Garage Controller с запросом разрешений и роли ROLE_DIALER',
    content: `package ru.garagecontroller.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.garagecontroller.app.model.AppScreen
import ru.garagecontroller.app.telecom.CallManager
import ru.garagecontroller.app.ui.GarageControllerViewModel
import ru.garagecontroller.app.ui.components.CallStatusBanner
import ru.garagecontroller.app.ui.screens.AccessMenuScreen
import ru.garagecontroller.app.ui.screens.MainControlScreen
import ru.garagecontroller.app.ui.screens.PinChangeScreen
import ru.garagecontroller.app.ui.screens.PinEntryScreen
import ru.garagecontroller.app.ui.screens.SettingsScreen
import ru.garagecontroller.app.ui.theme.GarageControllerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GarageControllerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            GarageControllerTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshDialerRole(this)
                }

                val roleLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshDialerRole(this)
                }

                LaunchedEffect(Unit) {
                    val missing = requiredPermissions().filter {
                        ContextCompat.checkSelfPermission(this@MainActivity, it) !=
                            PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                    viewModel.refreshDialerRole(this@MainActivity)
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = state.screen != AppScreen.SETTINGS,
                                onClick = { viewModel.navigateTo(AppScreen.MAIN) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Dialpad,
                                        contentDescription = "Управление"
                                    )
                                },
                                label = { Text("Управление") }
                            )
                            NavigationBarItem(
                                selected = state.screen == AppScreen.SETTINGS,
                                onClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Настройки"
                                    )
                                },
                                label = { Text("Настройки") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        CallStatusBanner(
                            phoneNumber = state.phoneNumber,
                            callState = state.callState,
                            durationSeconds = state.callDurationSeconds,
                            isSpeakerEnabled = state.isSpeakerEnabled,
                            isSendingDtmf = state.isSendingDtmf,
                            isDefaultDialer = state.isDefaultDialer,
                            onRequestDialerRole = {
                                CallManager.createDefaultDialerRequestIntent(this@MainActivity)
                                    ?.let(roleLauncher::launch)
                            },
                            onCallClick = { viewModel.startCall(this@MainActivity) },
                            onToggleSpeaker = { viewModel.toggleSpeakerphone() },
                            onHangUpClick = { viewModel.endCall() }
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            when (state.screen) {
                                AppScreen.MAIN -> MainControlScreen(
                                    state = state,
                                    onCommandClick = { digit ->
                                        viewModel.onMainCommandClick(this@MainActivity, digit)
                                    }
                                )
                                AppScreen.PIN_ENTRY -> PinEntryScreen(
                                    state = state,
                                    onDigitClick = { viewModel.onPinDigitClick(it) },
                                    onOpenAccessMenu = { viewModel.openAccessMenuAfterVoiceConfirmation() },
                                    onBack = { viewModel.navigateTo(AppScreen.MAIN) }
                                )
                                AppScreen.ACCESS_MENU -> AccessMenuScreen(
                                    state = state,
                                    onCommandClick = { viewModel.onAccessCommandClick(it) },
                                    onBack = { viewModel.navigateTo(AppScreen.MAIN) }
                                )
                                AppScreen.PIN_CHANGE -> PinChangeScreen(
                                    state = state,
                                    onDigitClick = { viewModel.onPinChangeDigitClick(it) },
                                    onFinish = { viewModel.navigateTo(AppScreen.ACCESS_MENU) }
                                )
                                AppScreen.SETTINGS -> SettingsScreen(
                                    phoneNumber = state.phoneNumber,
                                    onSave = { viewModel.savePhoneNumber(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDialerRole(this)
    }

    private fun requiredPermissions(): List<String> = buildList {
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
`,
  },
];
