package ru.garagecontroller.poc

import android.content.Context

object PocPrefs {
    private const val PREFS_NAME = "garage_poc_prefs"
    private const val KEY_TEST_DIGIT = "test_digit"
    private const val KEY_AUTO_SHOW = "auto_show_on_call"
    private const val KEY_SAFE_NUMBER = "safe_test_number"

    val ALLOWED_DIGITS: List<String> = listOf(
        "1", "2", "3", "4", "5", "6", "7", "9", "0", "*", "#"
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getTestDigit(context: Context): String {
        val value = prefs(context).getString(KEY_TEST_DIGIT, "0") ?: "0"
        return if (value in ALLOWED_DIGITS) value else "0"
    }

    fun setTestDigit(context: Context, digit: String) {
        if (digit in ALLOWED_DIGITS) {
            prefs(context).edit().putString(KEY_TEST_DIGIT, digit).apply()
        }
    }

    fun isAutoShowEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SHOW, true)

    fun setAutoShowEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SHOW, enabled).apply()
    }

    fun getSafeTestNumber(context: Context): String =
        prefs(context).getString(KEY_SAFE_NUMBER, "").orEmpty()

    fun setSafeTestNumber(context: Context, number: String) {
        prefs(context).edit().putString(KEY_SAFE_NUMBER, number.trim()).apply()
    }
}
