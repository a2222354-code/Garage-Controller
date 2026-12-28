package ru.garagecontroller.a11y

/**
 * Полный справочник AT-команд SIM800 / ОВЕН ПМ01 по категориям.
 */
object Sim800CommandCatalog {

    data class CommandDoc(
        val command: String,
        val example: String,
        val title: String,
        val description: String,
        val category: String,
        val memory: String
    )

    val CATEGORIES = listOf(
        "Все",
        "UART и профиль",
        "Сеть и питание",
        "Звонки и DTMF",
        "Аудио",
        "Белый список",
        "SMS и USSD",
        "Файлы и AMR"
    )

    val COMMANDS = listOf(
        // UART и профиль
        CommandDoc("AT", "AT", "Проверка связи", "Тест готовности UART. Рабочий модуль отвечает OK.", "UART и профиль", "ОЗУ"),
        CommandDoc("AT+IPR", "AT+IPR=115200", "Скорость UART", "Фиксирует скорость порта (0 — авто). Для ПЛК лучше 115200.", "UART и профиль", "сразу"),
        CommandDoc("ATE", "ATE0", "Эхо команд", "ATE0 отключает повтор команды в ответе (рекомендуется для ПЛК).", "UART и профиль", "AT&W"),
        CommandDoc("ATV", "ATV1", "Формат ответов", "ATV1 — текстовые ответы (OK/ERROR), ATV0 — числовые коды (0/4).", "UART и профиль", "AT&W"),
        CommandDoc("AT+CMEE", "AT+CMEE=2", "Детализация ошибок", "0=ERROR, 1=код ошибки, 2=текстовое описание причины.", "UART и профиль", "AT&W"),
        CommandDoc("AT+IFC", "AT+IFC=0,0", "Контроль потока UART", "0,0 отключает RTS/CTS, 2,2 включает аппаратный контроль.", "UART и профиль", "AT&W"),
        CommandDoc("AT&V", "AT&V", "Активный профиль", "Показывает текущие значения E, V, S0 и основных параметров.", "UART и профиль", "ОЗУ"),
        CommandDoc("AT&W", "AT&W", "Сохранить профиль", "Записывает активные настройки профиля в NVRAM.", "UART и профиль", "сразу"),
        CommandDoc("AT&F", "AT&F", "Заводской сброс ОЗУ", "Возвращает заводские настройки в ОЗУ (для записи нужен AT&W).", "UART и профиль", "ОЗУ"),

        // Сеть и питание
        CommandDoc("ATI", "ATI", "Модель модуля", "Возвращает тип и ревизию SIM800.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CGSN", "AT+CGSN", "IMEI модема", "Выводит 15-значный IMEI.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CGMR", "AT+CGMR", "Версия прошивки", "Показывает точную версию firmware.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CPIN?", "AT+CPIN?", "Готовность SIM", "Проверяет статус SIM-карты (READY / SIM PIN).", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CSQ", "AT+CSQ", "Уровень сигнала", "Возвращает RSSI (0–31, 99=нет) и BER. Для DTMF желательно ≥ 14.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CREG?", "AT+CREG?", "Регистрация в сети", "1 — домашняя сеть, 5 — роуминг, 0/2 — поиск.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+COPS?", "AT+COPS?", "Оператор связи", "Показывает имя текущего GSM-оператора.", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CBC", "AT+CBC", "Напряжение питания", "Выводит заряд и напряжение в мВ (норма 3700–4200 мВ).", "Сеть и питание", "ОЗУ"),
        CommandDoc("AT+CFUN=1,1", "AT+CFUN=1,1", "Перезагрузка модема", "Программный перезапуск SIM800.", "Сеть и питание", "ОЗУ"),

        // Звонки и DTMF
        CommandDoc("AT+CLIP", "AT+CLIP=1", "АОН (номер входящего)", "Выводит +CLIP с номером звонящего сразу после RING.", "Звонки и DTMF", "AT&W"),
        CommandDoc("ATS0", "ATS0=0", "Автоответ", "0 — выкл (подъём по ATA), 1..255 — автоответ через N гудков.", "Звонки и DTMF", "AT&W"),
        CommandDoc("AT+DDET", "AT+DDET=1", "Декодер DTMF", "Распознавание входящих тонов (+DTMF). Часто живёт только в ОЗУ.", "Звонки и DTMF", "ОЗУ"),
        CommandDoc("AT+VTD", "AT+VTD=3", "Длительность DTMF", "Длительность исходящих тонов AT+VTS (1 = 100 мс).", "Звонки и DTMF", "ОЗУ"),
        CommandDoc("AT+VTS", "AT+VTS=\"5\"", "Отправить DTMF", "Передаёт тональный сигнал во время активного звонка.", "Звонки и DTMF", "ОЗУ"),
        CommandDoc("AT+CLCC", "AT+CLCC", "Текущие вызовы", "Список активных или входящих вызовов.", "Звонки и DTMF", "ОЗУ"),
        CommandDoc("ATA", "ATA", "Ответить на звонок", "Поднимает трубку при входящем RING.", "Звонки и DTMF", "ОЗУ"),
        CommandDoc("ATH", "ATH", "Завершить вызов", "Кладёт трубку.", "Звонки и DTMF", "ОЗУ"),

        // Аудио
        CommandDoc("AT+CLVL", "AT+CLVL=60", "Громкость динамика", "Уровень выхода аудио (0–100).", "Аудио", "AT&W"),
        CommandDoc("AT+CMIC", "AT+CMIC=0,8", "Усиление микрофона", "Чувствительность микрофонного входа (0–15).", "Аудио", "сразу"),
        CommandDoc("AT+CHFA", "AT+CHFA=0", "Аудиоканал", "Переключение между основным (0) и вспомогательным (1).", "Аудио", "сразу"),
        CommandDoc("AT+CMUT", "AT+CMUT=0", "Откл. микрофона", "1 — заглушить микрофон, 0 — включить.", "Аудио", "ОЗУ"),

        // Белый список
        CommandDoc("AT+CWHITELIST?", "AT+CWHITELIST?", "Читать белый список", "Показывает режим и заполненные слоты (1–30).", "Белый список", "ОЗУ"),
        CommandDoc("AT+CWHITELIST", "AT+CWHITELIST=3,1,\"+79494407404\"", "Записать слот", "0=выкл, 1=звонки, 2=SMS, 3=звонки+SMS. Пустой номер удаляет слот.", "Белый список", "сразу"),

        // SMS и USSD
        CommandDoc("AT+CPMS?", "AT+CPMS?", "Память SMS", "Показывает занято/всего SMS на SIM-карте.", "SMS и USSD", "ОЗУ"),
        CommandDoc("AT+CMGF", "AT+CMGF=1", "Режим SMS", "1 — Text, 0 — PDU.", "SMS и USSD", "AT&W"),
        CommandDoc("AT+CSCS", "AT+CSCS=\"GSM\"", "Кодировка текста", "GSM, UCS2 (кириллица) или IRA.", "SMS и USSD", "AT&W"),
        CommandDoc("AT+CNMI", "AT+CNMI=2,1,0,0,0", "Уведомления о SMS", "Настраивает вывод +CMTI при входящем SMS.", "SMS и USSD", "AT&W"),
        CommandDoc("AT+CMGL", "AT+CMGL=\"ALL\"", "Список всех SMS", "Читает все сообщения из памяти (ALL / REC UNREAD).", "SMS и USSD", "ОЗУ"),
        CommandDoc("AT+CMGR", "AT+CMGR=1", "Прочитать SMS", "Читает одно SMS по индексу.", "SMS и USSD", "ОЗУ"),
        CommandDoc("AT+CMGS", "AT+CMGS=\"+79494407404\"", "Отправить SMS", "После приглашения '>' отправляется текст + Ctrl+Z (0x1A).", "SMS и USSD", "ОЗУ"),
        CommandDoc("AT+CMGD", "AT+CMGD=1", "Удалить SMS", "Удаляет одно SMS; AT+CMGD=1,4 удаляет все.", "SMS и USSD", "сразу"),
        CommandDoc("AT+CUSD", "AT+CUSD=1,\"*100#\"", "USSD-запрос", "Запрос баланса или сервисного кода оператора.", "SMS и USSD", "ОЗУ"),

        // Файлы и AMR
        CommandDoc("AT+FSMEM", "AT+FSMEM", "Свободная память FS", "Возвращает свободное место на диске C:\\ в байтах.", "Файлы и AMR", "ОЗУ"),
        CommandDoc("AT+FSLS", "AT+FSLS=C:\\User\\", "Список файлов", "Показывает все файлы в папке C:\\User\\.", "Файлы и AMR", "ОЗУ"),
        CommandDoc("AT+FSFLSIZE", "AT+FSFLSIZE=\"C:\\User\\welcome.amr\"", "Размер файла", "Точный размер файла в байтах.", "Файлы и AMR", "ОЗУ"),
        CommandDoc("AT+FSCREATE", "AT+FSCREATE=\"C:\\User\\voice.amr\"", "Создать файл", "Создаёт пустой файл на флэш-памяти.", "Файлы и AMR", "сразу"),
        CommandDoc("AT+FSWRITE", "AT+FSWRITE=\"C:\\User\\voice.amr\",0,32,10", "Записать файл", "Записывает байты AMR в файл через UART.", "Файлы и AMR", "сразу"),
        CommandDoc("AT+FSREAD", "AT+FSREAD=\"C:\\User\\welcome.amr\",0,64,0", "Прочитать файл", "Читает заданное число байт из файла.", "Файлы и AMR", "ОЗУ"),
        CommandDoc("AT+FSDEL", "AT+FSDEL=\"C:\\User\\pin_ok.amr\"", "Удалить файл", "Удаляет файл с флэш-памяти.", "Файлы и AMR", "сразу"),
        CommandDoc("AT+CPAMR", "AT+CPAMR=\"C:\\User\\welcome.amr\",0", "Играть AMR", "Воспроизводит AMR-подсказку. Остановка: AT+CPAMR.", "Файлы и AMR", "ОЗУ")
    )
}
