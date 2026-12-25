package ru.garagecontroller.app.ui.components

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
