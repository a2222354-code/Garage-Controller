package ru.garagecontroller.app.ui.screens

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
