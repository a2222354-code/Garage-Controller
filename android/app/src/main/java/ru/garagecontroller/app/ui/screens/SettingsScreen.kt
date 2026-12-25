package ru.garagecontroller.app.ui.screens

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
