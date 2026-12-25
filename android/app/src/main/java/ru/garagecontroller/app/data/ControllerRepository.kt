package ru.garagecontroller.app.data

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
