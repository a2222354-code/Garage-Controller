package ru.garagecontroller.app.ui.screens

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
