package ru.garagecontroller.app.model

enum class GsmCallState(val label: String) {
    IDLE("Готов к вызову"),
    DIALING("Вызов выполняется"),
    RINGING("Ожидание ответа"),
    ACTIVE("Соединение установлено"),
    ENDED("Соединение завершено")
}

enum class AppScreen {
    MAIN,
    PIN_ENTRY,
    ACCESS_MENU,
    PIN_CHANGE,
    SETTINGS
}

enum class CommandCategory {
    STANDBY,
    DEVICE,
    DANGER,
    SYSTEM,
    ACCESS
}

data class DtmfCommand(
    val digit: Char,
    val label: String,
    val description: String,
    val category: CommandCategory
)

object GsmCommands {
    val mainMenu: List<DtmfCommand> = listOf(
        DtmfCommand('1', "Дежурный режим 30 минут", "Передать цифру 1", CommandCategory.STANDBY),
        DtmfCommand('2', "Дежурный режим 1 час", "Передать цифру 2", CommandCategory.STANDBY),
        DtmfCommand('3', "Компьютер", "Передать цифру 3", CommandCategory.DEVICE),
        DtmfCommand('4', "Кондиционер", "Передать цифру 4", CommandCategory.DEVICE),
        DtmfCommand('5', "Лампа", "Передать цифру 5", CommandCategory.DEVICE),
        DtmfCommand('6', "Прожектор", "Передать цифру 6", CommandCategory.DEVICE),
        DtmfCommand('7', "Розетки", "Передать цифру 7", CommandCategory.DEVICE),
        DtmfCommand('0', "Состояние системы", "Передать цифру 0", CommandCategory.SYSTEM),
        DtmfCommand('*', "Голосовое меню", "Передать символ *", CommandCategory.SYSTEM),
        DtmfCommand('#', "Вход по PIN-коду", "Передать символ #", CommandCategory.ACCESS)
    )

    val powerOffAll = DtmfCommand(
        digit = '9',
        label = "Выключить всё",
        description = "Передать цифру 9",
        category = CommandCategory.DANGER
    )

    val accessMenu: List<DtmfCommand> = listOf(
        DtmfCommand('1', "Открыть дверь", "Команда открытия двери", CommandCategory.ACCESS),
        DtmfCommand('2', "Открыть ворота", "Команда открытия ворот", CommandCategory.ACCESS),
        DtmfCommand('3', "Открыть ворота полностью", "Команда полного открытия ворот", CommandCategory.ACCESS),
        DtmfCommand('*', "Сменить PIN-код", "Переход к смене PIN", CommandCategory.SYSTEM),
        DtmfCommand('0', "Отмена", "Отмена текущей операции", CommandCategory.SYSTEM)
    )

    val validDtmfChars: Set<Char> = setOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#'
    )
}
