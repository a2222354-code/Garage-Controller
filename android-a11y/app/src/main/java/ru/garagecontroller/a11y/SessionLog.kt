package ru.garagecontroller.a11y

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Оперативный журнал событий сеанса.
 * Цифры PIN-кода передаются только как masked = true и пишутся исключительно как '●'.
 */
object SessionLog {
    private const val MAX_LINES = 80
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lines = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile
    var callStateLabel: String = "IDLE (ожидание)"
        private set

    fun add(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        lines.add(0, "[$ts] $message")
        while (lines.size > MAX_LINES) {
            lines.removeAt(lines.lastIndex)
        }
        notifyListeners()
    }

    fun setCallState(label: String) {
        callStateLabel = label
        notifyListeners()
    }

    fun getText(): String = lines.joinToString("\n").ifBlank { "Событий пока нет." }

    fun clear() {
        lines.clear()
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
