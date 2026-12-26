package ru.garagecontroller.a11y

import android.content.Context

/**
 * Хранит только один номер телефона контроллера и параметры интерфейса.
 * PIN-код намеренно никогда не сохраняется.
 */
object AppPrefs {
    private const val PREFS_NAME = "garage_controller_a11y_prefs"
    private const val KEY_PHONE_NUMBER = "controller_phone_number"
    private const val KEY_AUTO_SHOW = "auto_show_on_call"
    private const val KEY_AUTO_EXPAND = "auto_expand_on_call"
    private const val KEY_DIALPAD_DELAY_MS = "dialpad_open_delay_ms"
    private const val KEY_DEBOUNCE_MS = "dtmf_debounce_ms"
    private const val KEY_DTMF_HOLD_MS = "dtmf_hold_duration_ms"

    const val MIN_DTMF_HOLD_MS = 1200L
    const val DEFAULT_DTMF_HOLD_MS = 1250L

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPhoneNumber(context: Context): String =
        prefs(context).getString(KEY_PHONE_NUMBER, "").orEmpty()

    fun setPhoneNumber(context: Context, phone: String) {
        prefs(context).edit().putString(KEY_PHONE_NUMBER, phone.trim()).apply()
    }

    fun isAutoShowEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SHOW, true)

    fun setAutoShowEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SHOW, enabled).apply()
    }

    fun isAutoExpandEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_EXPAND, false)

    fun setAutoExpandEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_EXPAND, enabled).apply()
    }

    fun getDialpadDelayMs(context: Context): Long =
        prefs(context).getLong(KEY_DIALPAD_DELAY_MS, 320L).coerceIn(150L, 1200L)

    fun setDialpadDelayMs(context: Context, delayMs: Long) {
        prefs(context).edit().putLong(KEY_DIALPAD_DELAY_MS, delayMs.coerceIn(150L, 1200L)).apply()
    }

    fun getDebounceMs(context: Context): Long =
        prefs(context).getLong(KEY_DEBOUNCE_MS, 350L).coerceIn(200L, 1500L)

    fun setDebounceMs(context: Context, debounceMs: Long) {
        prefs(context).edit().putLong(KEY_DEBOUNCE_MS, debounceMs.coerceIn(200L, 1500L)).apply()
    }

    fun getDtmfHoldMs(context: Context): Long =
        prefs(context).getLong(KEY_DTMF_HOLD_MS, DEFAULT_DTMF_HOLD_MS)
            .coerceIn(MIN_DTMF_HOLD_MS, 3000L)

    fun setDtmfHoldMs(context: Context, holdMs: Long) {
        prefs(context).edit()
            .putLong(KEY_DTMF_HOLD_MS, holdMs.coerceIn(MIN_DTMF_HOLD_MS, 3000L))
            .apply()
    }
}
