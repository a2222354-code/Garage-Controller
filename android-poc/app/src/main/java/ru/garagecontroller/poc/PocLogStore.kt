package ru.garagecontroller.poc

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object PocLogStore {
    private const val MAX_LINES = 200
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lines = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile
    var lastDump: String = ""
        private set

    @Volatile
    var lastCallState: String = "IDLE"
        private set

    fun addLog(message: String) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        lines.add(0, "[$time] $message")
        while (lines.size > MAX_LINES) {
            lines.removeAt(lines.lastIndex)
        }
        notifyListeners()
    }

    fun setDump(dumpText: String) {
        lastDump = dumpText
        notifyListeners()
    }

    fun setCallState(stateLabel: String) {
        lastCallState = stateLabel
        notifyListeners()
    }

    fun getLogsText(): String = lines.joinToString("\n")

    fun getFullReport(): String = buildString {
        appendLine("=== Состояние вызова: $lastCallState ===")
        appendLine()
        appendLine("=== Журнал PoC ===")
        appendLine(lines.joinToString("\n").ifBlank { "(пусто)" })
        if (lastDump.isNotBlank()) {
            appendLine()
            appendLine("=== Последний снимок UI ===")
            appendLine(lastDump)
        }
    }

    fun clear() {
        lines.clear()
        lastDump = ""
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post {
            for (listener in listeners) {
                listener()
            }
        }
    }
}
