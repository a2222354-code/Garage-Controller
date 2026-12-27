package ru.garagecontroller.a11y

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val etPhone = findViewById<EditText>(R.id.etPhoneNumber)
        val etContactName = findViewById<EditText>(R.id.etContactName)
        val swOnlyController = findViewById<Switch>(R.id.swOnlyController)
        val swAutoShow = findViewById<Switch>(R.id.swAutoShow)
        val swAutoExpand = findViewById<Switch>(R.id.swAutoExpand)
        val swAutoAccessMenu = findViewById<Switch>(R.id.swAutoAccessMenu)
        val etAutoAccessDelayMs = findViewById<EditText>(R.id.etAutoAccessDelayMs)
        val etDtmfHold = findViewById<EditText>(R.id.etDtmfHoldMs)
        val etDialpadDelay = findViewById<EditText>(R.id.etDialpadDelay)
        val etDebounce = findViewById<EditText>(R.id.etDebounce)

        etPhone.setText(AppPrefs.getPhoneNumber(this))
        etContactName.setText(AppPrefs.getContactName(this))
        swOnlyController.isChecked = AppPrefs.isOnlyControllerEnabled(this)
        swAutoShow.isChecked = AppPrefs.isAutoShowEnabled(this)
        swAutoExpand.isChecked = AppPrefs.isAutoExpandEnabled(this)
        swAutoAccessMenu.isChecked = AppPrefs.isAutoAccessMenuEnabled(this)
        etAutoAccessDelayMs.setText(AppPrefs.getAutoAccessDelayMs(this).toString())
        etDtmfHold.setText(AppPrefs.getDtmfHoldMs(this).toString())
        etDialpadDelay.setText(AppPrefs.getDialpadDelayMs(this).toString())
        etDebounce.setText(AppPrefs.getDebounceMs(this).toString())

        findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            val phone = etPhone.text?.toString()?.trim().orEmpty()
            val contactName = etContactName.text?.toString()?.trim().orEmpty()
            val autoAccessDelay = etAutoAccessDelayMs.text?.toString()?.toLongOrNull()
                ?: AppPrefs.DEFAULT_AUTO_ACCESS_DELAY_MS
            val appliedAutoDelay = autoAccessDelay.coerceIn(1000L, 15000L)
            val requestedHold = etDtmfHold.text?.toString()?.toLongOrNull()
                ?: AppPrefs.DEFAULT_DTMF_HOLD_MS
            val appliedHold = requestedHold.coerceIn(AppPrefs.MIN_DTMF_HOLD_MS, 3000L)
            val delayMs = etDialpadDelay.text?.toString()?.toLongOrNull() ?: 320L
            val debounceMs = etDebounce.text?.toString()?.toLongOrNull() ?: 350L

            AppPrefs.setPhoneNumber(this, phone)
            AppPrefs.setContactName(this, contactName)
            AppPrefs.setOnlyControllerEnabled(this, swOnlyController.isChecked)
            AppPrefs.setAutoShowEnabled(this, swAutoShow.isChecked)
            AppPrefs.setAutoExpandEnabled(this, swAutoExpand.isChecked)
            AppPrefs.setAutoAccessMenuEnabled(this, swAutoAccessMenu.isChecked)
            AppPrefs.setAutoAccessDelayMs(this, appliedAutoDelay)
            AppPrefs.setDtmfHoldMs(this, appliedHold)
            AppPrefs.setDialpadDelayMs(this, delayMs)
            AppPrefs.setDebounceMs(this, debounceMs)

            SessionLog.add(
                "Настройки сохранены (DTMF=${appliedHold} мс, фильтр=${if (swOnlyController.isChecked) "вкл" else "выкл"}, автоменю=${if (swAutoAccessMenu.isChecked) "${appliedAutoDelay} мс" else "выкл"})"
            )
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            finish()
        }

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }
}
