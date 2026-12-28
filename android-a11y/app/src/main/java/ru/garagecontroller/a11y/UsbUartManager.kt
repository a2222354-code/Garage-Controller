package ru.garagecontroller.a11y

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.Executors

/**
 * Реальный USB-OTG UART транспорт для SIM800 / ОВЕН ПМ01 на базе usb-serial-for-android.
 * Поддерживает CP2102, CH340, FT232, PL2303 и CDC-ACM адаптеры (8N1).
 */
class UsbUartManager(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onRawLine: (direction: String, text: String) -> Unit
) {

    data class PortInfo(
        val key: String,
        val label: String,
        val driver: UsbSerialDriver
    )

    companion object {
        private const val ACTION_USB_PERMISSION = "ru.garagecontroller.a11y.USB_UART_PERMISSION"
        private const val READ_TIMEOUT_MS = 250
        private const val WRITE_TIMEOUT_MS = 1000
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var serialPort: UsbSerialPort? = null
    private var pendingDriver: UsbSerialDriver? = null
    private var pendingBaud: Int = 115200
    private var activeLabel: String = ""
    private var receiverRegistered = false

    val isConnected: Boolean
        get() = serialPort != null

    val connectedLabel: String
        get() = activeLabel

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_USB_PERMISSION) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val driver = pendingDriver
            pendingDriver = null
            if (granted && driver != null) {
                openDriverPort(driver, pendingBaud)
            } else {
                postStatus("Доступ к USB-порту отклонён")
                postLine("ERR", "Пользователь отклонил разрешение USB-OTG")
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        ContextCompat.registerReceiver(
            context,
            permissionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    fun unregister() {
        close()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(permissionReceiver) }
            receiverRegistered = false
        }
        ioExecutor.shutdownNow()
    }

    fun scanPorts(): List<PortInfo> {
        return runCatching {
            val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
            drivers.mapIndexed { idx, driver ->
                val dev = driver.device
                val vidHex = String.format("%04X", dev.vendorId)
                val pidHex = String.format("%04X", dev.productId)
                val shortName = dev.productName?.takeIf { it.isNotBlank() }
                    ?: driver.javaClass.simpleName.removeSuffix("SerialDriver")
                PortInfo(
                    key = "usb:$idx:$vidHex:$pidHex",
                    label = "USB: $shortName ($vidHex:$pidHex)",
                    driver = driver
                )
            }
        }.getOrDefault(emptyList())
    }

    fun connect(portInfo: PortInfo, baudRate: Int) {
        val safeBaud = if (baudRate <= 0) 115200 else baudRate
        val driver = portInfo.driver
        val device: UsbDevice = driver.device
        if (usbManager.hasPermission(device)) {
            openDriverPort(driver, safeBaud)
        } else {
            pendingDriver = driver
            pendingBaud = safeBaud
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(context, 0, intent, flags)
            usbManager.requestPermission(device, pi)
            postStatus("Запрос разрешения USB-OTG…")
            postLine("SYS", "Подтвердите доступ к USB-адаптеру ${portInfo.label}")
        }
    }

    private fun openDriverPort(driver: UsbSerialDriver, baudRate: Int) {
        close()
        val conn = usbManager.openDevice(driver.device)
        if (conn == null) {
            postStatus("Не удалось открыть USB-устройство")
            postLine("ERR", "usbManager.openDevice вернул null")
            return
        }
        val port = driver.ports.firstOrNull()
        if (port == null) {
            conn.close()
            postStatus("В адаптере нет последовательного порта")
            postLine("ERR", "Список ports пуст")
            return
        }
        runCatching {
            port.open(conn)
            port.setParameters(
                baudRate,
                UsbSerialPort.DATABITS_8,
                UsbSerialPort.STOPBITS_1,
                UsbSerialPort.PARITY_NONE
            )
            runCatching {
                port.setDTR(true)
                port.setRTS(true)
            }
            serialPort = port
            val vid = String.format("%04X", driver.device.vendorId)
            val pid = String.format("%04X", driver.device.productId)
            activeLabel = "USB ($vid:$pid) · $baudRate"
            postStatus("Подключено: $activeLabel")
            postLine("SYS", "Реальный порт открыт ($baudRate бод, 8N1)")
        }.onFailure { err ->
            runCatching { port.close() }
            runCatching { conn.close() }
            serialPort = null
            activeLabel = ""
            postStatus("Ошибка открытия порта: ${err.message}")
            postLine("ERR", "Ошибка USB-UART: ${err.message}")
        }
    }

    fun close() {
        val p = serialPort
        serialPort = null
        activeLabel = ""
        if (p != null) {
            runCatching { p.close() }
            postStatus("USB-порт отключён")
            postLine("SYS", "Реальный USB-UART порт закрыт")
        }
    }

    /**
     * Отправляет AT-команду и ждёт ответа до OK / ERROR / +CME ERROR / таймаута.
     * Вызывает callback в главном потоке.
     */
    fun sendAtCommand(
        command: String,
        timeoutMs: Long = 1800L,
        onComplete: (lines: List<String>, isError: Boolean) -> Unit
    ) {
        val port = serialPort
        if (port == null) {
            postLine("ERR", "USB-порт не подключён")
            onComplete(listOf("ERROR: port closed"), true)
            return
        }

        val clean = command.trim()
        postLine("TX>", clean)

        ioExecutor.execute {
            val collected = mutableListOf<String>()
            var isErr = false
            try {
                // Очистить старые байты из буфера приёмника
                val drainBuf = ByteArray(256)
                while (port.read(drainBuf, 20) > 0) {
                    // skip stale bytes
                }

                val payload = (clean + "\r\n").toByteArray(Charset.forName("US-ASCII"))
                port.write(payload, WRITE_TIMEOUT_MS)

                val rx = StringBuilder()
                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + timeoutMs

                while (System.currentTimeMillis() < deadline) {
                    val n = port.read(buf, READ_TIMEOUT_MS)
                    if (n > 0) {
                        rx.append(String(buf, 0, n, Charset.forName("UTF-8")))
                        val text = rx.toString()
                        val lines = text.split(Regex("\r?\n"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        val last = lines.lastOrNull().orEmpty()
                        if (last == "OK" || last == "0" || last == "ERROR" || last == "4" ||
                            last.startsWith("+CME ERROR") || last.startsWith("+CMS ERROR") ||
                            last == "NO CARRIER" || last == ">"
                        ) {
                            collected.addAll(lines)
                            isErr = last == "ERROR" || last == "4" ||
                                last.startsWith("+CME ERROR") || last.startsWith("+CMS ERROR") ||
                                last == "NO CARRIER"
                            break
                        }
                    }
                }

                if (collected.isEmpty() && rx.isNotEmpty()) {
                    collected.addAll(
                        rx.toString().split(Regex("\r?\n"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    )
                }
            } catch (e: IOException) {
                isErr = true
                collected.add("IO ERROR: ${e.message}")
            } catch (e: Exception) {
                isErr = true
                collected.add("ERROR: ${e.message}")
            }

            mainHandler.post {
                if (collected.isEmpty()) {
                    postLine("ERR", "Таймаут ответа от модема (${timeoutMs} мс)")
                    onComplete(listOf("TIMEOUT"), true)
                } else {
                    collected.forEach { line ->
                        postLine(if (isErr) "ERR" else "RX<", line)
                    }
                    onComplete(collected, isErr)
                }
            }
        }
    }

    /**
     * Отправляет SMS в текстовом режиме (AT+CMGS="<number>" -> тело + Ctrl+Z 0x1A).
     */
    fun sendSms(
        number: String,
        body: String,
        onComplete: (lines: List<String>, isError: Boolean) -> Unit
    ) {
        val port = serialPort
        if (port == null) {
            postLine("ERR", "USB-порт не подключён")
            onComplete(listOf("ERROR: port closed"), true)
            return
        }

        val cmd = "AT+CMGS=\"$number\""
        postLine("TX>", cmd)
        postLine("TX>", "$body [Ctrl+Z]")

        ioExecutor.execute {
            val collected = mutableListOf<String>()
            var isErr = false
            try {
                port.write((cmd + "\r").toByteArray(Charset.forName("US-ASCII")), WRITE_TIMEOUT_MS)
                Thread.sleep(350)
                val bodyBytes = body.toByteArray(Charset.forName("UTF-8")) + byteArrayOf(0x1A)
                port.write(bodyBytes, WRITE_TIMEOUT_MS)

                val rx = StringBuilder()
                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + 8000L
                while (System.currentTimeMillis() < deadline) {
                    val n = port.read(buf, READ_TIMEOUT_MS)
                    if (n > 0) {
                        rx.append(String(buf, 0, n, Charset.forName("UTF-8")))
                        val lines = rx.toString().split(Regex("\r?\n"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        val last = lines.lastOrNull().orEmpty()
                        if (last == "OK" || last == "ERROR" ||
                            last.startsWith("+CMS ERROR") || last.startsWith("+CME ERROR")
                        ) {
                            collected.addAll(lines)
                            isErr = last != "OK"
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                isErr = true
                collected.add("ERROR: ${e.message}")
            }

            mainHandler.post {
                if (collected.isEmpty()) {
                    postLine("ERR", "Таймаут отправки SMS")
                    onComplete(listOf("TIMEOUT"), true)
                } else {
                    collected.forEach { postLine(if (isErr) "ERR" else "RX<", it) }
                    onComplete(collected, isErr)
                }
            }
        }
    }

    private fun postStatus(msg: String) {
        mainHandler.post { onStatus(msg) }
    }

    private fun postLine(direction: String, text: String) {
        mainHandler.post { onRawLine(direction, text) }
    }
}
