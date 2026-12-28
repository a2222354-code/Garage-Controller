package ru.garagecontroller.a11y

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var tvPermissionsStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.READ_PHONE_STATE] == true) {
            AccessibilityController.instance?.refreshCallMonitor()
        }
        refreshReadinessStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        tvPermissionsStatus = findViewById(R.id.tvPermissionsStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)

        findViewById<Button>(R.id.btnGrantPermissions).setOnClickListener {
            permissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.CALL_PHONE
                )
            )
        }

        findViewById<Button>(R.id.btnOpenAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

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

    override fun onResume() {
        super.onResume()
        refreshReadinessStatus()
    }

    private fun refreshReadinessStatus() {
        val phoneStateGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val callGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        tvPermissionsStatus.text = when {
            phoneStateGranted && callGranted -> "Разрешения телефона: ВЫДАНЫ"
            phoneStateGranted -> "Состояние вызова: OK · Прямой вызов: нет (откроет набор)"
            else -> "Разрешения телефона: НЕ ВЫДАНЫ"
        }
        tvPermissionsStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (phoneStateGranted) R.color.status_ok else R.color.status_warn
            )
        )

        val serviceActive = AccessibilityController.instance != null
        tvAccessibilityStatus.text = if (serviceActive) {
            "Служба панели DTMF: АКТИВНА"
        } else {
            "Служба панели DTMF: ВЫКЛЮЧЕНА"
        }
        tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (serviceActive) R.color.status_ok else R.color.danger_red
            )
        )
    }
}
