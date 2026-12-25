package ru.garagecontroller.poc

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvCallState: TextView
    private lateinit var tvReport: TextView
    private lateinit var swAutoShow: Switch
    private lateinit var spTestDigit: Spinner
    private lateinit var etSafeNumber: EditText

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        PocLogStore.addLog("READ_PHONE_STATE выдан: $granted")
        if (granted) {
            PocAccessibilityService.instance?.refreshCallMonitor()
        }
        refreshUi()
    }

    private val logListener: () -> Unit = {
        refreshReportOnly()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvCallState = findViewById(R.id.tvCallState)
        tvReport = findViewById(R.id.tvReport)
        swAutoShow = findViewById(R.id.swAutoShow)
        spTestDigit = findViewById(R.id.spTestDigit)
        etSafeNumber = findViewById(R.id.etSafeNumber)

        findViewById<Button>(R.id.btnGrantPermission).setOnClickListener {
            permissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
        }

        findViewById<Button>(R.id.btnOpenAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnOpenAppInfo).setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        swAutoShow.isChecked = PocPrefs.isAutoShowEnabled(this)
        swAutoShow.setOnCheckedChangeListener { _, isChecked ->
            PocPrefs.setAutoShowEnabled(this, isChecked)
            PocLogStore.addLog("Автопоказ при звонке: ${if (isChecked) "вкл" else "выкл"}")
        }

        val digits = PocPrefs.ALLOWED_DIGITS
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, digits)
        spTestDigit.adapter = adapter
        val currentDigit = PocPrefs.getTestDigit(this)
        spTestDigit.setSelection(digits.indexOf(currentDigit).coerceAtLeast(0))
        spTestDigit.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val chosen = digits[position]
                PocPrefs.setTestDigit(this@MainActivity, chosen)
                PocAccessibilityService.instance?.refreshDigitLabel()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        etSafeNumber.setText(PocPrefs.getSafeTestNumber(this))

        findViewById<Button>(R.id.btnShowOverlay).setOnClickListener {
            val service = PocAccessibilityService.instance
            if (service == null) {
                Toast.makeText(
                    this,
                    "Сначала включите службу в «Спец. возможностях»",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            service.showOverlay(expanded = true)
        }

        findViewById<Button>(R.id.btnHideOverlay).setOnClickListener {
            PocAccessibilityService.instance?.hideOverlay()
        }

        findViewById<Button>(R.id.btnDialSafe).setOnClickListener {
            val number = etSafeNumber.text?.toString()?.trim().orEmpty()
            if (number.isEmpty()) {
                Toast.makeText(this, "Введите безопасный тестовый номер", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            PocPrefs.setSafeTestNumber(this, number)
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            runCatching { startActivity(dialIntent) }
                .onFailure {
                    Toast.makeText(this, "Не удалось открыть набор: ${it.message}", Toast.LENGTH_SHORT).show()
                }
        }

        findViewById<Button>(R.id.btnCopyReport).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Garage DTMF PoC Report", PocLogStore.getFullReport())
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Отчёт скопирован в буфер обмена", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnClearLogs).setOnClickListener {
            PocLogStore.clear()
        }
    }

    override fun onResume() {
        super.onResume()
        PocLogStore.addListener(logListener)
        refreshUi()
    }

    override fun onPause() {
        PocLogStore.removeListener(logListener)
        super.onPause()
    }

    private fun refreshUi() {
        val phoneGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        tvPermissionStatus.text = if (phoneGranted) {
            "READ_PHONE_STATE: ВЫДАНО"
        } else {
            "READ_PHONE_STATE: НЕ ВЫДАНО"
        }
        tvPermissionStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (phoneGranted) R.color.status_ok else R.color.status_warn
            )
        )

        val a11yRunning = PocAccessibilityService.instance != null
        tvAccessibilityStatus.text = if (a11yRunning) {
            "AccessibilityService: АКТИВЕН"
        } else {
            "AccessibilityService: ВЫКЛЮЧЕН"
        }
        tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (a11yRunning) R.color.status_ok else R.color.status_err
            )
        )

        refreshReportOnly()
    }

    private fun refreshReportOnly() {
        tvCallState.text = "Вызов: ${PocLogStore.lastCallState}"
        tvReport.text = PocLogStore.getFullReport()
    }
}
