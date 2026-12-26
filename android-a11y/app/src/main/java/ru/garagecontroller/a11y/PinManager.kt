package ru.garagecontroller.a11y

/**
 * Управляет только визуальной маской ввода PIN (количеством символов ●).
 * Сами цифры PIN нигде не сохраняются, не сравниваются и не логируются.
 * Завершающий # или иная команда подтверждения никогда не добавляются.
 */
class PinManager {
    var entryLength: Int = 0
        private set

    var changeLength: Int = 0
        private set

    fun onEntryDigitSent() {
        entryLength = (entryLength + 1).coerceAtMost(12)
    }

    fun resetEntry() {
        entryLength = 0
    }

    fun onChangeDigitSent() {
        changeLength = (changeLength + 1).coerceAtMost(12)
    }

    fun resetChange() {
        changeLength = 0
    }

    fun resetAll() {
        entryLength = 0
        changeLength = 0
    }

    fun formatMask(length: Int): String =
        if (length <= 0) "—" else "● ".repeat(length).trim()
}
