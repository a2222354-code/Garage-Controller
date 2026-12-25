package ru.garagecontroller.app.ui.screens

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
