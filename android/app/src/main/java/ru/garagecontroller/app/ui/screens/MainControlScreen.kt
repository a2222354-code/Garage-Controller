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
