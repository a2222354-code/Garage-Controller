package ru.garagecontroller.a11y

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvControllerNumber: TextView
    private lateinit var tvVersionInfo: TextView
    private lateinit var tvCallState: TextView
    private lateinit var tvPermissionsStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvSessionLog: TextView

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.READ_PHONE_STATE] == true) {
            AccessibilityController.instance?.refreshCallMonitor()
        }
        refreshUi()
    }

    private val logListener: () -> Unit = {
        tvCallState.text = "Состояние: ${SessionLog.callStateLabel}"
        tvSessionLog.text = SessionLog.getText()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvControllerNumber = findViewById(R.id.tvControllerNumber)
        tvVersionInfo = findViewById(R.id.tvVersionInfo)
        tvCallState = findViewById(R.id.tvCallState)
        tvPermissionsStatus = findViewById(R.id.tvPermissionsStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvSessionLog = findViewById(R.id.tvSessionLog)

        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        findViewById<Button>(R.id.btnCallController).setOnClickListener {
            initiateControllerCall()
        }

        findViewById<Button>(R.id.btnShowPanel).setOnClickListener {
            val service = AccessibilityController.instance
            if (service == null) {
                Toast.makeText(
                    this,
                    "Включите службу «Garage Controller — панель DTMF»",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            service.showOverlayManually(expand = true)
        }

        findViewById<Button>(R.id.btnHidePanel).setOnClickListener {
            AccessibilityController.instance?.hideOverlayManually()
        }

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

        findViewById<Button>(R.id.btnClearLog).setOnClickListener {
            SessionLog.clear()
        }
    }

    override fun onResume() {
        super.onResume()
        SessionLog.addListener(logListener)
        refreshUi()
    }

    override fun onPause() {
        SessionLog.removeListener(logListener)
        super.onPause()
    }

    private fun initiateControllerCall() {
        val number = AppPrefs.getPhoneNumber(this).filter { it.isDigit() || it == '+' }
        if (number.isBlank()) {
            Toast.makeText(this, "Укажите номер контроллера в настройках", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }

        val uri = Uri.fromParts("tel", number, null)
        val canDirectCall = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intent = Intent(if (canDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri)
        runCatching {
            AccessibilityController.instance?.markControllerCallInitiated()
            startActivity(intent)
            SessionLog.add(if (canDirectCall) "Исходящий вызов на контроллер запущен" else "Открыт набор номера контроллера")
        }.onFailure {
            Toast.makeText(this, "Ошибка вызова: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshUi() {
        val number = AppPrefs.getPhoneNumber(this)
        tvControllerNumber.text = number.ifBlank { "Не задан (откройте настройки)" }
        val holdMs = AppPrefs.getDtmfHoldMs(this)
        val filterLabel = if (AppPrefs.isOnlyControllerEnabled(this)) "фильтр: вкл" else "фильтр: выкл"
        tvVersionInfo.text = "v1.2.0 · DTMF: ${holdMs} мс · $filterLabel"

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

        tvCallState.text = "Состояние: ${SessionLog.callStateLabel}"
        tvSessionLog.text = SessionLog.getText()
    }
}
