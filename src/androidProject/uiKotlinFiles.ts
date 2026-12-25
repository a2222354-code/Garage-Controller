import type { AndroidProjectFile } from '../types/gsm';

export const UI_KOTLIN_FILES: AndroidProjectFile[] = [
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/theme/Theme.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Цветовая палитра Material 3 для Garage Controller',
    content: `package ru.garagecontroller.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object GsmColors {
    val Canvas = Color(0xFFF4F6F8)
    val Surface = Color(0xFFFFFFFF)
    val Ink = Color(0xFF0F172A)
    val SecondaryInk = Color(0xFF475569)
    val Border = Color(0xFFE2E8F0)
    val PrimaryBlue = Color(0xFF1D4ED8)
    val ActiveGreen = Color(0xFF15803D)
    val WarningAmber = Color(0xFFB45309)
    val DangerRed = Color(0xFFB91C1C)
    val DangerSurface = Color(0xFFFEF2F2)
    val ActiveSurface = Color(0xFFF0FDF4)
    val AmberSurface = Color(0xFFFFFBEB)
}

private val LightColors = lightColorScheme(
    primary = GsmColors.PrimaryBlue,
    onPrimary = Color.White,
    background = GsmColors.Canvas,
    onBackground = GsmColors.Ink,
    surface = GsmColors.Surface,
    onSurface = GsmColors.Ink,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = GsmColors.SecondaryInk,
    error = GsmColors.DangerRed,
    onError = Color.White,
    outline = GsmColors.Border
)

private val GsmTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = GsmColors.Ink),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GsmColors.Ink),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, color = GsmColors.SecondaryInk),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
)

@Composable
fun GarageControllerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = GsmTypography,
        content = content
    )
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/components/CommonComponents.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Верхняя панель состояния вызова, таймер, громкая связь, кнопка завершения и цифровая клавиатура 0–9',
    content: `package ru.garagecontroller.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.model.GsmCallState
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun CallStatusBanner(
    phoneNumber: String,
    callState: GsmCallState,
    durationSeconds: Long,
    isSpeakerEnabled: Boolean,
    isSendingDtmf: Boolean,
    isDefaultDialer: Boolean,
    onRequestDialerRole: () -> Unit,
    onCallClick: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onHangUpClick: () -> Unit
) {
    val inCall = callState == GsmCallState.DIALING ||
        callState == GsmCallState.RINGING ||
        callState == GsmCallState.ACTIVE

    val bannerBg = when (callState) {
        GsmCallState.ACTIVE -> GsmColors.ActiveSurface
        GsmCallState.DIALING, GsmCallState.RINGING -> GsmColors.AmberSurface
        GsmCallState.ENDED -> GsmColors.DangerSurface
        GsmCallState.IDLE -> GsmColors.Surface
    }

    val stateColor = when (callState) {
        GsmCallState.ACTIVE -> GsmColors.ActiveGreen
        GsmCallState.DIALING, GsmCallState.RINGING -> GsmColors.WarningAmber
        GsmCallState.ENDED -> GsmColors.DangerRed
        GsmCallState.IDLE -> GsmColors.SecondaryInk
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bannerBg)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Garage Controller",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GsmColors.Ink
                )
                Text(
                    text = phoneNumber.ifBlank { "Номер не задан" },
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    color = GsmColors.SecondaryInk
                )
            }

            if (callState == GsmCallState.ACTIVE) {
                Text(
                    text = formatDuration(durationSeconds),
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = GsmColors.ActiveGreen
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isSendingDtmf) "Отправка DTMF…" else callState.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = stateColor
            )
            if (!isDefaultDialer) {
                TextButton(onClick = onRequestDialerRole) {
                    Text(
                        text = "Включить DTMF (роль телефона)",
                        fontSize = 12.sp,
                        color = GsmColors.PrimaryBlue
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (inCall) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleSpeaker,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, GsmColors.Border)
                ) {
                    Icon(
                        imageVector = if (isSpeakerEnabled) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = GsmColors.Ink
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSpeakerEnabled) "Громкая: вкл" else "Динамик",
                        color = GsmColors.Ink,
                        fontSize = 13.sp
                    )
                }

                Button(
                    onClick = onHangUpClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GsmColors.DangerRed)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CallEnd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Завершить", fontSize = 14.sp)
                }
            }
        } else {
            Button(
                onClick = onCallClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GsmColors.PrimaryBlue)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Call,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Позвонить на контроллер", fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun MaskedPinIndicator(length: Int) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
        shape = RoundedCornerShape(12.dp),
        color = GsmColors.Surface,
        border = BorderStroke(1.dp, GsmColors.Border)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (length == 0) {
                Text(
                    text = "Введённые цифры не сохраняются",
                    fontSize = 13.sp,
                    color = GsmColors.SecondaryInk
                )
            } else {
                Text(
                    text = "● ".repeat(length).trim(),
                    fontSize = 24.sp,
                    letterSpacing = 4.sp,
                    color = GsmColors.Ink
                )
            }
        }
    }
}

@Composable
fun PinNumericKeypad(
    enabled: Boolean,
    onDigitClick: (Char) -> Unit
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('0')
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            ) {
                row.forEach { digit ->
                    OutlinedButton(
                        onClick = { onDigitClick(digit) },
                        enabled = enabled,
                        modifier = Modifier
                            .then(if (row.size == 1) Modifier.fillMaxWidth(0.32f) else Modifier.weight(1f))
                            .height(64.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, GsmColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = GsmColors.Surface,
                            contentColor = GsmColors.Ink
                        )
                    ) {
                        Text(
                            text = digit.toString(),
                            fontSize = 24.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "%02d:%02d".format(mins, secs)
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/screens/MainControlScreen.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Основное меню с крупными кнопками команд 1–7, 0, *, # и выделенной кнопкой «Выключить всё» (9)',
    content: `package ru.garagecontroller.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.model.DtmfCommand
import ru.garagecontroller.app.model.GsmCommands
import ru.garagecontroller.app.ui.GarageUiState
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun MainControlScreen(
    state: GarageUiState,
    onCommandClick: (Char) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val message = state.errorMessage ?: state.statusNotice
        if (!message.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = if (state.errorMessage != null) GsmColors.DangerSurface else GsmColors.Surface,
                border = BorderStroke(
                    1.dp,
                    if (state.errorMessage != null) GsmColors.DangerRed.copy(alpha = 0.4f) else GsmColors.Border
                )
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    fontSize = 13.sp,
                    color = if (state.errorMessage != null) GsmColors.DangerRed else GsmColors.Ink
                )
            }
        }

        GsmCommands.mainMenu.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { command ->
                    CommandTile(
                        command = command,
                        enabled = !state.isSendingDtmf,
                        onClick = { onCommandClick(command.digit) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = { onCommandClick(GsmCommands.powerOffAll.digit) },
            enabled = !state.isSendingDtmf,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = GsmColors.DangerRed,
                disabledContainerColor = GsmColors.DangerRed.copy(alpha = 0.5f)
            )
        ) {
            Text(
                text = "9  ·  Выключить всё",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CommandTile(
    command: DtmfCommand,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(78.dp),
        shape = RoundedCornerShape(12.dp),
        color = GsmColors.Surface,
        border = BorderStroke(1.dp, GsmColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = command.digit.toString(),
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = GsmColors.PrimaryBlue
            )
            Text(
                text = command.label,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                color = GsmColors.Ink,
                maxLines = 2
            )
        }
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/screens/PinEntryScreen.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Ввод PIN до ответа контроллера (клавиатура активна в фазах набора, ожидания и разговора)',
    content: `package ru.garagecontroller.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.model.GsmCallState
import ru.garagecontroller.app.ui.GarageUiState
import ru.garagecontroller.app.ui.components.MaskedPinIndicator
import ru.garagecontroller.app.ui.components.PinNumericKeypad
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun PinEntryScreen(
    state: GarageUiState,
    onDigitClick: (Char) -> Unit,
    onOpenAccessMenu: () -> Unit,
    onBack: () -> Unit
) {
    // Разрешаем набирать PIN ещё до официального ответа контроллера (DIALING / RINGING / ACTIVE):
    // момент начала ввода отслеживается пользователем по голосовому ответу в динамике.
    val canSendPin = (state.callState == GsmCallState.DIALING ||
        state.callState == GsmCallState.RINGING ||
        state.callState == GsmCallState.ACTIVE) && !state.isSendingDtmf

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Вход по PIN-коду",
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = GsmColors.Ink
        )
        Text(
            text = "Ввод доступен до ответа контроллера — ориентируйтесь на голосовой ответ в динамике. Каждая цифра сразу уходит отдельным DTMF без #.",
            fontSize = 13.sp,
            color = GsmColors.SecondaryInk
        )

        MaskedPinIndicator(length = state.maskedPinLength)

        PinNumericKeypad(
            enabled = canSendPin,
            onDigitClick = onDigitClick
        )

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("К меню")
            }
            Button(
                onClick = onOpenAccessMenu,
                modifier = Modifier
                    .weight(1.4f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GsmColors.PrimaryBlue)
            ) {
                Text("Меню доступа", fontSize = 14.sp)
            }
        }
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/screens/AccessMenuScreen.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Меню после авторизации: дверь (1), ворота (2), полное открытие (3), смена PIN (*), отмена (0)',
    content: `package ru.garagecontroller.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.model.GsmCallState
import ru.garagecontroller.app.model.GsmCommands
import ru.garagecontroller.app.ui.GarageUiState
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun AccessMenuScreen(
    state: GarageUiState,
    onCommandClick: (Char) -> Unit,
    onBack: () -> Unit
) {
    val active = state.callState == GsmCallState.ACTIVE && !state.isSendingDtmf

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Управление доступом",
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = GsmColors.Ink
        )
        Text(
            text = "Доступно после голосового подтверждения авторизации контроллером.",
            fontSize = 13.sp,
            color = GsmColors.SecondaryInk
        )

        Spacer(modifier = Modifier.height(4.dp))

        GsmCommands.accessMenu.forEach { command ->
            Surface(
                onClick = { onCommandClick(command.digit) },
                enabled = active,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(12.dp),
                color = GsmColors.Surface,
                border = BorderStroke(1.dp, GsmColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = command.digit.toString(),
                        fontSize = 20.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = GsmColors.PrimaryBlue
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = command.label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GsmColors.Ink
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Вернуться в основное меню")
        }
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/screens/PinChangeScreen.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Экран смены PIN: посимвольная передача нового и повторного PIN без локального сравнения',
    content: `package ru.garagecontroller.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.model.GsmCallState
import ru.garagecontroller.app.ui.GarageUiState
import ru.garagecontroller.app.ui.components.MaskedPinIndicator
import ru.garagecontroller.app.ui.components.PinNumericKeypad
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun PinChangeScreen(
    state: GarageUiState,
    onDigitClick: (Char) -> Unit,
    onFinish: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Смена PIN-кода",
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = GsmColors.Ink
        )
        Text(
            text = "Следуйте голосовым подсказкам: «Введите новый PIN-код», затем «Повторите PIN-код». Совпадение проверяет контроллер.",
            fontSize = 13.sp,
            color = GsmColors.SecondaryInk
        )

        MaskedPinIndicator(length = state.maskedNewPinLength)

        PinNumericKeypad(
            enabled = state.callState == GsmCallState.ACTIVE && !state.isSendingDtmf,
            onDigitClick = onDigitClick
        )

        Spacer(modifier = Modifier.weight(1f))

        OutlinedButton(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Вернуться в меню доступа")
        }
    }
}
`,
  },
  {
    path: 'app/src/main/java/ru/garagecontroller/app/ui/screens/SettingsScreen.kt',
    language: 'kotlin',
    group: 'Экраны Jetpack Compose',
    description: 'Настройки с единственным номером телефона контроллера (без сохранения PIN)',
    content: `package ru.garagecontroller.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.garagecontroller.app.ui.theme.GsmColors

@Composable
fun SettingsScreen(
    phoneNumber: String,
    onSave: (String) -> Unit
) {
    var phoneInput by remember { mutableStateOf(phoneNumber) }
    var savedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(phoneNumber) {
        phoneInput = phoneNumber
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Настройки",
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = GsmColors.Ink
        )
        Text(
            text = "Укажите номер SIM-карты контроллера ОВЕН ПМ01 / SIM800. PIN-код не сохраняется.",
            fontSize = 13.sp,
            color = GsmColors.SecondaryInk
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = GsmColors.Surface,
            border = BorderStroke(1.dp, GsmColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = {
                        phoneInput = it
                        savedNotice = false
                    },
                    label = { Text("Номер телефона контроллера") },
                    placeholder = { Text("+79001234567") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSave(phoneInput.trim())
                        savedNotice = true
                    },
                    enabled = phoneInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GsmColors.PrimaryBlue)
                ) {
                    Text("Сохранить номер")
                }

                if (savedNotice) {
                    Text(
                        text = "Номер сохранён",
                        fontSize = 13.sp,
                        color = GsmColors.ActiveGreen
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}
`,
  },
];
