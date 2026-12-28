package ru.garagecontroller.a11y

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Встроенный эмулятор модема SIM800 / ОВЕН ПМ01 для Android-приложения.
 * Поддерживает профиль UART, ATE0/1, ATV0/1, AT+CMEE, AT+CLIP, ATS0, AT+DDET,
 * все 30 слотов AT+CWHITELIST и файловую систему C:\User\ для AMR-файлов.
 *
 * Позже транспорт можно заменить на реальный USB-OTG (CP2102/CH340/FT232)
 * или Bluetooth SPP, сохранив весь UI и парсер AT-команд.
 */
object Sim800Emulator {

    const val FS_DIR = "C:\\User\\"
    const val FS_TOTAL_BYTES = 131072 // 128 КБ

    val BAUD_RATES = listOf(0, 9600, 19200, 38400, 57600, 115200)
    val S0_VALUES = listOf(0, 1, 2, 3, 4, 5)
    val VTD_VALUES = listOf(1, 2, 3, 5, 8, 10)
    val CSCS_VALUES = listOf("GSM", "UCS2", "IRA")

    data class WhitelistEntry(
        val index: Int,
        val number: String
    )

    data class AmrFileEntry(
        val name: String,
        val path: String,
        val sizeBytes: Int,
        val validHeader: Boolean,
        val previewHex: String,
        val rawBytes: ByteArray = ByteArray(0),
        val updatedAt: String = "образец"
    )

    data class SmsEntry(
        val index: Int,
        val status: String,
        val sender: String,
        val timestamp: String,
        val body: String
    )

    data class LogLine(
        val timestamp: String,
        val direction: String, // "TX>", "RX<", "SYS", "ERR"
        val text: String,
        val note: String? = null
    )

    data class ModemState(
        var ipr: Int = 115200,
        var echo: Boolean = false,
        var verbose: Boolean = true,
        var cmee: Int = 2,
        var flowControl: String = "0,0",
        var clip: Boolean = true,
        var s0: Int = 0,
        var ddetMode: Boolean = true,
        var ddetInterval: Int = 0,
        var ddetReportMode: Int = 0,
        var vtd: Int = 3,
        var clvl: Int = 60,
        var cmic: Int = 8,
        var chfa: Int = 0,
        var cmut: Boolean = false,
        var whitelistMode: Int = 3,
        var whitelist: MutableList<WhitelistEntry> = mutableListOf(
            WhitelistEntry(1, "+79494407404")
        ),
        var cmgf: Int = 1,
        var cscs: String = "GSM",
        var cnmi: String = "2,1,0,0,0",
        var fsTotalBytes: Int = FS_TOTAL_BYTES,
        var fsFiles: MutableList<AmrFileEntry> = mutableListOf(),
        var playingFile: String = "",
        var smsList: MutableList<SmsEntry> = mutableListOf(),
        var rssi: Int = 22,
        var ber: Int = 0,
        var voltageMv: Int = 4080,
        var operatorName: String = "Феникс",
        var imei: String = "865214039182745",
        var firmware: String = "1418B05SIM800L24",
        var inCall: Boolean = false,
        var callerNumber: String = ""
    ) {
        fun deepCopy(): ModemState = copy(
            whitelist = whitelist.map { it.copy() }.toMutableList(),
            fsFiles = fsFiles.map { it.copy() }.toMutableList(),
            smsList = smsList.map { it.copy() }.toMutableList()
        )
    }

    data class ExecResult(
        val responses: List<String>,
        val isError: Boolean = false,
        val note: String? = null
    )

    private var ramState: ModemState = createInitialState()
    private var nvramState: ModemState = ramState.deepCopy()
    private val logs: MutableList<LogLine> = mutableListOf()

    var isConnected: Boolean = true
    var selectedPort: String = "Эмулятор UART"
    var hostBaud: Int = 115200
    var autoSaveNvram: Boolean = true

    init {
        appendLog(
            "SYS",
            "Эмулятор SIM800 готов (115200, ATE0, ATV1, CLIP=1, S0=0, DDET=1, CWHITELIST=3)."
        )
    }

    private fun createInitialState(): ModemState {
        val welcomeBytes = makeSampleAmrBytes(14820)
        val pinOkBytes = makeSampleAmrBytes(9640)
        return ModemState(
            fsFiles = mutableListOf(
                AmrFileEntry(
                    name = "welcome.amr",
                    path = "${FS_DIR}welcome.amr",
                    sizeBytes = welcomeBytes.size,
                    validHeader = true,
                    previewHex = bytesToHexPreview(welcomeBytes),
                    rawBytes = welcomeBytes,
                    updatedAt = "образец"
                ),
                AmrFileEntry(
                    name = "pin_ok.amr",
                    path = "${FS_DIR}pin_ok.amr",
                    sizeBytes = pinOkBytes.size,
                    validHeader = true,
                    previewHex = bytesToHexPreview(pinOkBytes),
                    rawBytes = pinOkBytes,
                    updatedAt = "образец"
                )
            ),
            smsList = mutableListOf(
                SmsEntry(1, "REC READ", "+79494407404", "26/12/27,18:20:11+12", "TEST STATUS"),
                SmsEntry(2, "REC UNREAD", "Феникс", "26/12/27,20:05:40+12", "Balans: 245.50 rub.")
            )
        )
    }

    fun getRam(): ModemState = ramState
    fun getNvram(): ModemState = nvramState
    fun getLogs(): List<LogLine> = logs.toList()

    fun clearLogs() {
        logs.clear()
    }

    fun timeNow(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    fun appendLog(direction: String, text: String, note: String? = null) {
        logs.add(LogLine(timeNow(), direction, text, note))
        if (logs.size > 240) {
            logs.removeAt(0)
        }
    }

    fun hasUnsavedProfileDiff(): Boolean {
        val r = ramState
        val n = nvramState
        return r.echo != n.echo ||
            r.verbose != n.verbose ||
            r.cmee != n.cmee ||
            r.clip != n.clip ||
            r.s0 != n.s0 ||
            r.ddetMode != n.ddetMode ||
            r.ddetReportMode != n.ddetReportMode ||
            r.vtd != n.vtd ||
            r.clvl != n.clvl ||
            r.cmgf != n.cmgf ||
            r.cscs != n.cscs ||
            r.cnmi != n.cnmi ||
            r.cmut != n.cmut
    }

    fun isBaudMismatch(): Boolean =
        isConnected && ramState.ipr != 0 && hostBaud != 0 && hostBaud != ramState.ipr

    fun getFsUsedBytes(): Int = ramState.fsFiles.sumOf { it.sizeBytes }

    fun getFsFreeBytes(): Int = max(0, ramState.fsTotalBytes - getFsUsedBytes())

    fun getWhitelistNumber(slot: Int): String =
        ramState.whitelist.firstOrNull { it.index == slot }?.number.orEmpty()

    fun formatBytesShort(bytes: Int): String {
        val safe = max(0, bytes)
        return if (safe < 1024) "$safe Б"
        else String.format(Locale.US, "%.1f КБ", safe / 1024.0).replace('.', ',')
    }

    fun hasAmrHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        return bytes[0] == 0x23.toByte() &&
            bytes[1] == 0x21.toByte() &&
            bytes[2] == 0x41.toByte() &&
            bytes[3] == 0x4D.toByte() &&
            bytes[4] == 0x52.toByte() &&
            bytes[5] == 0x0A.toByte()
    }

    fun bytesToHexPreview(bytes: ByteArray, maxLen: Int = 24): String {
        val count = min(bytes.size, maxLen)
        if (count <= 0) return ""
        return (0 until count).joinToString(" ") { idx ->
            String.format(Locale.US, "%02X", bytes[idx].toInt() and 0xFF)
        }
    }

    fun makeSampleAmrBytes(size: Int): ByteArray {
        val arr = ByteArray(max(32, size))
        val magic = byteArrayOf(0x23, 0x21, 0x41, 0x4D, 0x52, 0x0A)
        System.arraycopy(magic, 0, arr, 0, magic.size)
        var i = 6
        while (i < arr.size) {
            arr[i] = 0x3C
            i += 32
        }
        return arr
    }

    fun normalizeAmrPath(rawName: String): Pair<String, String> {
        var cleaned = rawName.trim().trim('"')
        if (cleaned.startsWith(FS_DIR, ignoreCase = true)) {
            cleaned = cleaned.substring(FS_DIR.length)
        }
        cleaned = cleaned.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (cleaned.isBlank()) cleaned = "audio.amr"
        val fileName = if (cleaned.lowercase(Locale.ROOT).endsWith(".amr")) cleaned else "$cleaned.amr"
        return fileName to "$FS_DIR$fileName"
    }

    fun storeRealAmrBytes(fileName: String, bytes: ByteArray): Pair<Boolean, String> {
        if (!isConnected) return false to "Порт отключён — нажмите «Подключить»."
        val (name, path) = normalizeAmrPath(fileName)
        val otherUsed = ramState.fsFiles
            .filter { !it.name.equals(name, ignoreCase = true) }
            .sumOf { it.sizeBytes }
        val available = max(0, ramState.fsTotalBytes - otherUsed)
        if (bytes.size > available) {
            appendLog("ERR", "AT+FSWRITE=\"$path\" отклонён: не хватает места")
            return false to "Недостаточно места: файл ${formatBytesShort(bytes.size)}, свободно ${formatBytesShort(available)}."
        }

        val r1 = sendCommand("AT+FSCREATE=\"$path\"")
        if (r1.isError) return false to "Ошибка создания файла."
        val r2 = sendCommand("AT+FSWRITE=\"$path\",0,${bytes.size},10")
        if (r2.isError) return false to "Ошибка записи файла."

        val entry = AmrFileEntry(
            name = name,
            path = path,
            sizeBytes = bytes.size,
            validHeader = hasAmrHeader(bytes),
            previewHex = bytesToHexPreview(bytes),
            rawBytes = bytes,
            updatedAt = timeNow()
        )
        ramState.fsFiles.removeAll { it.name.equals(name, ignoreCase = true) }
        ramState.fsFiles.add(entry)
        nvramState.fsFiles = ramState.fsFiles.map { it.copy() }.toMutableList()
        return true to "Загружено: $name (${formatBytesShort(bytes.size)}). Свободно: ${formatBytesShort(getFsFreeBytes())}."
    }

    fun buildConfigScript(): String {
        val r = ramState
        val lines = mutableListOf<String>()
        lines.add("AT+IPR=${r.ipr}".padEnd(34) + "// Скорость порта")
        lines.add((if (r.echo) "ATE1" else "ATE0").padEnd(34) + "// " + if (r.echo) "Эхо включено" else "Выключить эхо")
        lines.add((if (r.verbose) "ATV1" else "ATV0").padEnd(34) + "// " + if (r.verbose) "Полные ответы" else "Числовые коды")
        lines.add("AT+CLIP=${if (r.clip) 1 else 0}".padEnd(34) + "// АОН")
        lines.add("ATS0=${r.s0}".padEnd(34) + "// Автоответ")
        val ddetCmd = when {
            !r.ddetMode -> "AT+DDET=0"
            r.ddetReportMode > 0 -> "AT+DDET=1,${r.ddetInterval},${r.ddetReportMode}"
            else -> "AT+DDET=1"
        }
        lines.add(ddetCmd.padEnd(34) + "// Режим DTMF")
        lines.add("AT+CMEE=${r.cmee}".padEnd(34) + "// Формат ошибок")
        if (r.whitelistMode == 0) {
            lines.add("AT+CWHITELIST=0".padEnd(34) + "// Белый список выкл.")
        } else if (r.whitelist.isEmpty()) {
            lines.add("AT+CWHITELIST=${r.whitelistMode}".padEnd(34) + "// Белый список (пусто)")
        } else {
            r.whitelist.sortedBy { it.index }.forEach { entry ->
                lines.add(
                    "AT+CWHITELIST=${r.whitelistMode},${entry.index},\"${entry.number}\"".padEnd(34) +
                        "// Слот ${entry.index}"
                )
            }
        }
        lines.add("AT&W".padEnd(34) + "// Сохранить настройки")
        return lines.joinToString("\n")
    }

    fun rssiToDbm(rssi: Int): String {
        if (rssi == 99) return "нет сигнала"
        return "${-113 + rssi * 2} дБм"
    }

    fun simulateIncomingCall(allowed: Boolean) {
        if (!isConnected) {
            appendLog("ERR", "Порт закрыт — нажмите «Подключить»")
            return
        }
        val num = if (allowed) {
            ramState.whitelist.firstOrNull()?.number ?: "+79494407404"
        } else {
            "+79005551122"
        }
        val blocked = (ramState.whitelistMode == 1 || ramState.whitelistMode == 3) &&
            ramState.whitelist.none { it.number == num }
        if (blocked) {
            appendLog("SYS", "Входящий звонок с $num отклонён", "фильтр AT+CWHITELIST=${ramState.whitelistMode}")
            return
        }
        ramState.callerNumber = num
        ramState.inCall = ramState.s0 > 0
        appendLog("RX<", "RING", "входящий с $num")
        if (ramState.clip) {
            appendLog("RX<", "+CLIP: \"$num\",145,\"\",0,\"\",0", "АОН включён")
        }
        if (ramState.s0 > 0) {
            appendLog("SYS", "Автоответ через ${ramState.s0} гуд. — линия открыта")
        } else {
            appendLog("SYS", "Ожидается ATA (ATS0=0)")
        }
    }

    fun simulateDtmf(digit: String) {
        if (!isConnected) {
            appendLog("ERR", "Порт закрыт — нажмите «Подключить»")
            return
        }
        if (!ramState.inCall) {
            appendLog("SYS", "Нет активного вызова — сначала «Звонок (свой)» → ATA")
            return
        }
        if (!ramState.ddetMode) {
            appendLog("SYS", "Тон '$digit' проигнорирован (AT+DDET=0)")
            return
        }
        val line = if (ramState.ddetReportMode == 1) "+DTMF: $digit,1250" else "+DTMF: $digit"
        appendLog("RX<", line, "команда от телефона")
    }

    fun sendSms(number: String, body: String): ExecResult {
        if (!isConnected) {
            appendLog("ERR", "Порт закрыт — нажмите «Подключить»")
            return ExecResult(listOf("ERROR"), isError = true)
        }
        val cleanNum = number.trim()
        val cleanBody = body.trim()
        if (cleanNum.isEmpty() || cleanBody.isEmpty()) {
            return ExecResult(listOf(err("empty number or text", 304)), isError = true)
        }
        appendLog("TX>", "AT+CMGS=\"$cleanNum\"")
        appendLog("RX<", ">")
        appendLog("TX>", "$cleanBody [Ctrl+Z]")
        val nextIdx = (ramState.smsList.maxOfOrNull { it.index } ?: 0) + 1
        ramState.smsList.add(SmsEntry(nextIdx, "STO SENT", cleanNum, timeNow(), cleanBody))
        appendLog("RX<", "+CMGS: ${100 + nextIdx}", "SMS отправлено (эмуляция)")
        appendLog("RX<", ok())
        return ExecResult(listOf("+CMGS: ${100 + nextIdx}", ok()))
    }

    fun sendCommand(rawInput: String, syncHostBaudOnIpr: Boolean = false): ExecResult {
        val cmd = rawInput.trim()
        if (cmd.isEmpty()) return ExecResult(emptyList())

        if (!isConnected) {
            appendLog("ERR", "Порт закрыт — нажмите «Подключить»")
            return ExecResult(listOf("ERROR"), isError = true)
        }

        if (ramState.ipr != 0 && hostBaud != 0 && hostBaud != ramState.ipr && !syncHostBaudOnIpr) {
            appendLog("TX>", cmd)
            appendLog("ERR", "x@ (ошибка скорости)", "Хост: $hostBaud, модем: ${ramState.ipr}")
            return ExecResult(listOf("x@"), isError = true)
        }

        appendLog("TX>", cmd)
        if (ramState.echo) {
            appendLog("RX<", cmd, "эхо ATE1")
        }

        val res = executeInternal(cmd)
        res.responses.forEachIndexed { idx, line ->
            val note = if (idx == res.responses.lastIndex) res.note else null
            appendLog(if (res.isError) "ERR" else "RX<", line, note)
        }

        if (syncHostBaudOnIpr && !res.isError && cmd.uppercase(Locale.ROOT).startsWith("AT+IPR=")) {
            hostBaud = ramState.ipr
        }
        return res
    }

    private fun ok(verbose: Boolean = ramState.verbose): String = if (verbose) "OK" else "0"

    private fun err(reason: String, code: Int = 3): String = when (ramState.cmee) {
        2 -> "+CME ERROR: $reason"
        1 -> "+CME ERROR: $code"
        else -> if (ramState.verbose) "ERROR" else "4"
    }

    private fun executeInternal(cmd: String): ExecResult {
        val upper = cmd.uppercase(Locale.ROOT)
        val r = ramState

        if (!upper.startsWith("AT")) {
            return ExecResult(listOf(err("unknown command")), isError = true)
        }
        if (upper == "AT") return ExecResult(listOf(ok()))

        if (upper == "ATE0" || upper == "ATE") {
            r.echo = false
            return ExecResult(listOf(ok()), note = "Эхо выключено (ОЗУ)")
        }
        if (upper == "ATE1") {
            r.echo = true
            return ExecResult(listOf(ok()), note = "Эхо включено (ОЗУ)")
        }
        if (upper == "ATV0" || upper == "ATV") {
            r.verbose = false
            return ExecResult(listOf(ok(false)), note = "Числовые ответы")
        }
        if (upper == "ATV1") {
            r.verbose = true
            return ExecResult(listOf(ok(true)), note = "Полные ответы")
        }
        if (upper == "AT&W" || upper == "AT&W0") {
            nvramState = r.deepCopy()
            return ExecResult(listOf(ok()), note = "Сохранено в NVRAM")
        }
        if (upper == "AT&F" || upper == "AT&F0") {
            r.ipr = 0
            r.echo = true
            r.verbose = true
            r.cmee = 0
            r.clip = false
            r.s0 = 0
            r.ddetMode = false
            r.ddetReportMode = 0
            r.vtd = 1
            r.clvl = 50
            r.cmgf = 0
            r.cscs = "IRA"
            return ExecResult(listOf(ok()), note = "Сброс ОЗУ к заводским")
        }
        if (upper == "AT&V") {
            val lines = listOf(
                "ACTIVE PROFILE:",
                "E: ${if (r.echo) 1 else 0}  Q: 0  V: ${if (r.verbose) 1 else 0}  S0: ${r.s0.toString().padStart(3, '0')}",
                "+IPR: ${r.ipr}  +CMEE: ${r.cmee}  +CLIP: ${if (r.clip) 1 else 0}",
                "+DDET: ${if (r.ddetMode) 1 else 0},${r.ddetInterval},${r.ddetReportMode}  +VTD: ${r.vtd}",
                "+CLVL: ${r.clvl}  +CMIC: ${r.chfa},${r.cmic}  +CMGF: ${r.cmgf}  +CSCS: \"${r.cscs}\"",
                "+CWHITELIST: ${r.whitelistMode} (${r.whitelist.size}/30)",
                ok()
            )
            return ExecResult(lines)
        }
        if (upper == "ATI") return ExecResult(listOf("SIM800 R14.18", ok()))
        if (upper == "AT+CSQ") return ExecResult(listOf("+CSQ: ${r.rssi},${r.ber}", ok()), note = rssiToDbm(r.rssi))
        if (upper == "AT+CREG?") return ExecResult(listOf("+CREG: 0,1", ok()), note = "Домашняя сеть")
        if (upper == "AT+COPS?") return ExecResult(listOf("+COPS: 0,0,\"${r.operatorName}\"", ok()))
        if (upper == "AT+CBC") {
            val pct = min(100, max(0, ((r.voltageMv - 3400) / 8.0).roundToInt()))
            return ExecResult(listOf("+CBC: 0,$pct,${r.voltageMv}", ok()), note = "${String.format(Locale.US, "%.2f", r.voltageMv / 1000.0)} В")
        }
        if (upper == "AT+CFUN=1,1") {
            val savedFiles = r.fsFiles.map { it.copy() }.toMutableList()
            val totalFs = r.fsTotalBytes
            ramState = nvramState.deepCopy()
            ramState.fsFiles = savedFiles
            ramState.fsTotalBytes = totalFs
            ramState.playingFile = ""
            return ExecResult(
                listOf(ok(r.verbose), "RDY", "+CPIN: READY", "Call Ready", "SMS Ready"),
                note = "Перезагрузка: восстановлены данные AT&W; файлы C:\\User\\ сохранены"
            )
        }

        // AT+IPR
        if (upper == "AT+IPR?") return ExecResult(listOf("+IPR: ${r.ipr}", ok()))
        Regex("^AT\\+IPR=(\\d+)$").find(upper)?.let { m ->
            val v = m.groupValues[1].toInt()
            if (v !in BAUD_RATES) return ExecResult(listOf(err("invalid baud rate")), isError = true)
            r.ipr = v
            nvramState.ipr = v
            return ExecResult(listOf(ok()), note = "Скорость: ${if (v == 0) "Авто" else "$v бод"}")
        }

        // AT+CMEE
        if (upper == "AT+CMEE?") return ExecResult(listOf("+CMEE: ${r.cmee}", ok()))
        Regex("^AT\\+CMEE=([012])$").find(upper)?.let { m ->
            r.cmee = m.groupValues[1].toInt()
            return ExecResult(listOf(ok()))
        }

        // AT+CLIP
        if (upper == "AT+CLIP?") return ExecResult(listOf("+CLIP: ${if (r.clip) 1 else 0},1", ok()))
        Regex("^AT\\+CLIP=([01])$").find(upper)?.let { m ->
            r.clip = m.groupValues[1] == "1"
            return ExecResult(listOf(ok()))
        }

        // ATS0
        if (upper == "ATS0?") return ExecResult(listOf(r.s0.toString().padStart(3, '0'), ok()))
        Regex("^ATS0=(\\d+)$").find(upper)?.let { m ->
            val v = m.groupValues[1].toInt()
            if (v !in 0..255) return ExecResult(listOf(err("out of range")), isError = true)
            r.s0 = v
            return ExecResult(listOf(ok()))
        }

        // AT+DDET
        if (upper == "AT+DDET?") {
            return ExecResult(listOf("+DDET: ${if (r.ddetMode) 1 else 0},${r.ddetInterval},${r.ddetReportMode},0", ok()))
        }
        Regex("^AT\\+DDET=([01])(?:,(\\d+))?(?:,([01]))?$").find(upper)?.let { m ->
            r.ddetMode = m.groupValues[1] == "1"
            if (m.groupValues[2].isNotEmpty()) r.ddetInterval = min(1000, m.groupValues[2].toInt())
            if (m.groupValues[3].isNotEmpty()) r.ddetReportMode = m.groupValues[3].toInt()
            return ExecResult(listOf(ok()))
        }

        // AT+VTD
        if (upper == "AT+VTD?") return ExecResult(listOf("+VTD: ${r.vtd}", ok()))
        Regex("^AT\\+VTD=(\\d+)$").find(upper)?.let { m ->
            val v = m.groupValues[1].toInt()
            if (v !in 1..10) return ExecResult(listOf(err("out of range")), isError = true)
            r.vtd = v
            return ExecResult(listOf(ok()))
        }

        // Audio
        if (upper == "AT+CLVL?") return ExecResult(listOf("+CLVL: ${r.clvl}", ok()))
        Regex("^AT\\+CLVL=(\\d+)$").find(upper)?.let { m ->
            val v = m.groupValues[1].toInt()
            if (v !in 0..100) return ExecResult(listOf(err("out of range")), isError = true)
            r.clvl = v
            return ExecResult(listOf(ok()))
        }
        if (upper == "AT+CMIC?") return ExecResult(listOf("+CMIC: (0,${r.cmic}),(1,${r.cmic})", ok()))
        Regex("^AT\\+CMIC=([01]),(\\d+)$").find(upper)?.let { m ->
            val gain = m.groupValues[2].toInt()
            if (gain !in 0..15) return ExecResult(listOf(err("out of range")), isError = true)
            r.chfa = m.groupValues[1].toInt()
            r.cmic = gain
            nvramState.chfa = r.chfa
            nvramState.cmic = r.cmic
            return ExecResult(listOf(ok()))
        }
        if (upper == "AT+CHFA?") return ExecResult(listOf("+CHFA: ${r.chfa}", ok()))
        Regex("^AT\\+CHFA=([01])$").find(upper)?.let { m ->
            r.chfa = m.groupValues[1].toInt()
            nvramState.chfa = r.chfa
            return ExecResult(listOf(ok()))
        }
        if (upper == "AT+CMUT?") return ExecResult(listOf("+CMUT: ${if (r.cmut) 1 else 0}", ok()))
        Regex("^AT\\+CMUT=([01])$").find(upper)?.let { m ->
            r.cmut = m.groupValues[1] == "1"
            return ExecResult(listOf(ok()))
        }

        // SMS & USSD
        if (upper == "AT+CPMS?") {
            return ExecResult(listOf("+CPMS: \"SM\",${r.smsList.size},25,\"SM\",${r.smsList.size},25", ok()))
        }
        if (upper == "AT+CMGF?") return ExecResult(listOf("+CMGF: ${r.cmgf}", ok()))
        Regex("^AT\\+CMGF=([01])$").find(upper)?.let { m ->
            r.cmgf = m.groupValues[1].toInt()
            return ExecResult(listOf(ok()))
        }
        if (upper == "AT+CSCS?") return ExecResult(listOf("+CSCS: \"${r.cscs}\"", ok()))
        Regex("^AT\\+CSCS=\"(GSM|UCS2|IRA)\"$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            r.cscs = m.groupValues[1].uppercase(Locale.ROOT)
            return ExecResult(listOf(ok()))
        }
        if (upper == "AT+CNMI?") return ExecResult(listOf("+CNMI: ${r.cnmi}", ok()))
        Regex("^AT\\+CNMI=([0-9,]+)$").find(cmd)?.let { m ->
            r.cnmi = m.groupValues[1]
            return ExecResult(listOf(ok()))
        }
        if (upper.startsWith("AT+CMGL")) {
            val out = mutableListOf<String>()
            r.smsList.sortedBy { it.index }.forEach { sms ->
                out.add("+CMGL: ${sms.index},\"${sms.status}\",\"${sms.sender}\",\"\",\"${sms.timestamp}\"")
                out.add(sms.body)
            }
            out.add(ok())
            return ExecResult(out, note = "SMS в памяти: ${r.smsList.size}")
        }
        Regex("^AT\\+CMGR=(\\d+)$").find(upper)?.let { m ->
            val idx = m.groupValues[1].toInt()
            val sms = r.smsList.firstOrNull { it.index == idx }
                ?: return ExecResult(listOf(err("invalid index", 321)), isError = true)
            return ExecResult(
                listOf("+CMGR: \"${sms.status}\",\"${sms.sender}\",\"\",\"${sms.timestamp}\"", sms.body, ok())
            )
        }
        if (upper == "AT+CMGD=1,4") {
            val count = r.smsList.size
            r.smsList.clear()
            return ExecResult(listOf(ok()), note = "Удалено SMS: $count")
        }
        Regex("^AT\\+CMGD=(\\d+)(?:,\\d+)?$").find(upper)?.let { m ->
            val idx = m.groupValues[1].toInt()
            val removed = r.smsList.removeAll { it.index == idx }
            if (!removed) return ExecResult(listOf(err("invalid index", 321)), isError = true)
            return ExecResult(listOf(ok()), note = "SMS #$idx удалено")
        }
        if (upper.startsWith("AT+CUSD=")) {
            return ExecResult(listOf(ok(), "+CUSD: 0,\"Баланс: 245.50 руб. (эмуляция)\",15"))
        }

        // Call control
        if (upper == "ATA") {
            if (!r.inCall && r.callerNumber.isEmpty()) {
                return ExecResult(listOf("NO CARRIER"), isError = true)
            }
            r.inCall = true
            return ExecResult(listOf(ok()), note = "Вызов принят")
        }
        if (upper == "ATH" || upper == "AT+CHUP") {
            r.inCall = false
            r.callerNumber = ""
            return ExecResult(listOf(ok()), note = "Вызов завершён")
        }

        // AT+CWHITELIST (all 30 slots)
        if (upper == "AT+CWHITELIST?") {
            val out = if (r.whitelist.isEmpty()) {
                mutableListOf("+CWHITELIST: ${r.whitelistMode},0,\"\"")
            } else {
                r.whitelist.sortedBy { it.index }
                    .map { "+CWHITELIST: ${r.whitelistMode},${it.index},\"${it.number}\"" }
                    .toMutableList()
            }
            out.add(ok())
            return ExecResult(out)
        }
        Regex("^AT\\+CWHITELIST=([0123])$").find(upper)?.let { m ->
            r.whitelistMode = m.groupValues[1].toInt()
            nvramState.whitelistMode = r.whitelistMode
            return ExecResult(listOf(ok()), note = "Режим белого списка: ${r.whitelistMode}")
        }
        Regex("^AT\\+CWHITELIST=([0123]),(\\d+),\"([^\"]*)\"$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val mode = m.groupValues[1].toInt()
            val idx = m.groupValues[2].toInt()
            val num = m.groupValues[3].trim()
            if (idx !in 1..30) {
                return ExecResult(listOf(err("invalid index (1..30)", 21)), isError = true)
            }
            r.whitelistMode = mode
            r.whitelist.removeAll { it.index == idx }
            if (num.isNotEmpty()) {
                r.whitelist.add(WhitelistEntry(idx, num))
                r.whitelist.sortBy { it.index }
            }
            nvramState.whitelistMode = r.whitelistMode
            nvramState.whitelist = r.whitelist.map { it.copy() }.toMutableList()
            return ExecResult(
                listOf(ok()),
                note = if (num.isNotEmpty()) "Слот $idx: $num" else "Слот $idx очищен"
            )
        }

        // Filesystem & AMR
        if (upper == "AT+FSMEM") {
            val free = getFsFreeBytes()
            val used = getFsUsedBytes()
            return ExecResult(
                listOf("+FSMEM: C:${free}bytes", ok()),
                note = "Занято ${formatBytesShort(used)} из ${formatBytesShort(r.fsTotalBytes)}"
            )
        }
        if (upper.startsWith("AT+FSLS")) {
            val out = r.fsFiles.map { it.name }.toMutableList()
            out.add(ok())
            return ExecResult(out, note = "Файлов: ${r.fsFiles.size}")
        }
        Regex("^AT\\+FSFLSIZE=\"([^\"]+)\"$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, _) = normalizeAmrPath(m.groupValues[1])
            val found = r.fsFiles.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: return ExecResult(listOf(err("file not found")), isError = true)
            return ExecResult(listOf("+FSFLSIZE: ${found.sizeBytes}", ok()), note = formatBytesShort(found.sizeBytes))
        }
        Regex("^AT\\+FSCREATE=\"([^\"]+)\"$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, path) = normalizeAmrPath(m.groupValues[1])
            if (r.fsFiles.none { it.name.equals(name, ignoreCase = true) }) {
                r.fsFiles.add(AmrFileEntry(name, path, 0, false, "", ByteArray(0), timeNow()))
                nvramState.fsFiles = r.fsFiles.map { it.copy() }.toMutableList()
            }
            return ExecResult(listOf(ok()), note = "Файл $name создан")
        }
        Regex("^AT\\+FSWRITE=\"([^\"]+)\",([01]),(\\d+)(?:,(\\d+))?$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, path) = normalizeAmrPath(m.groupValues[1])
            val mode = m.groupValues[2].toInt()
            val size = m.groupValues[3].toInt()
            val existing = r.fsFiles.firstOrNull { it.name.equals(name, ignoreCase = true) }
            val baseSize = if (mode == 1 && existing != null) existing.sizeBytes else 0
            val otherUsed = r.fsFiles.filter { !it.name.equals(name, ignoreCase = true) }.sumOf { it.sizeBytes }
            if (otherUsed + baseSize + size > r.fsTotalBytes) {
                return ExecResult(listOf(err("not enough free space")), isError = true)
            }
            val bytes = makeSampleAmrBytes(max(6, baseSize + size))
            r.fsFiles.removeAll { it.name.equals(name, ignoreCase = true) }
            r.fsFiles.add(AmrFileEntry(name, path, baseSize + size, true, bytesToHexPreview(bytes), bytes, timeNow()))
            nvramState.fsFiles = r.fsFiles.map { it.copy() }.toMutableList()
            return ExecResult(listOf(">", ok()), note = "Записано ${formatBytesShort(size)}")
        }
        Regex("^AT\\+FSREAD=\"([^\"]+)\",([01]),(\\d+),(\\d+)$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, _) = normalizeAmrPath(m.groupValues[1])
            val size = m.groupValues[3].toInt()
            val found = r.fsFiles.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: return ExecResult(listOf(err("file not found")), isError = true)
            val readCount = min(size, found.sizeBytes)
            return ExecResult(listOf("[$readCount B] ${found.previewHex}", ok()), note = "Прочитано $readCount Б")
        }
        Regex("^AT\\+FSDEL=\"([^\"]+)\"$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, _) = normalizeAmrPath(m.groupValues[1])
            val removed = r.fsFiles.removeAll { it.name.equals(name, ignoreCase = true) }
            if (!removed) return ExecResult(listOf(err("file not found")), isError = true)
            if (r.playingFile.equals(name, ignoreCase = true)) r.playingFile = ""
            nvramState.fsFiles = r.fsFiles.map { it.copy() }.toMutableList()
            return ExecResult(listOf(ok()), note = "Свободно ${formatBytesShort(getFsFreeBytes())}")
        }
        if (upper == "AT+CPAMR" || upper == "AT+CPAMR=0") {
            r.playingFile = ""
            return ExecResult(listOf(ok()), note = "Воспроизведение остановлено")
        }
        Regex("^AT\\+CPAMR=\"([^\"]+)\"(?:,([01]))?$", RegexOption.IGNORE_CASE).find(cmd)?.let { m ->
            val (name, _) = normalizeAmrPath(m.groupValues[1])
            val found = r.fsFiles.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: return ExecResult(listOf(err("file not found")), isError = true)
            r.playingFile = found.name
            return ExecResult(listOf(ok()), note = "Играет ${found.name}")
        }

        return ExecResult(listOf(err("operation not supported", 4)), isError = true)
    }
}
