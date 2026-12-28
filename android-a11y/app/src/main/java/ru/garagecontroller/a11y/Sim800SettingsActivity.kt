package ru.garagecontroller.a11y

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import kotlin.math.max
import kotlin.math.min

class Sim800SettingsActivity : AppCompatActivity() {

    private enum class Tab { CORE, WHITELIST, SMS, AMR, REFERENCE, TERMINAL }
    private enum class WlFilter { ALL, USED, EMPTY }

    private data class DraftState(
        var ipr: Int = 115200,
        var echo: Boolean = false,
        var verbose: Boolean = true,
        var clip: Boolean = true,
        var s0: Int = 0,
        var ddetMode: Boolean = true,
        var ddetReportMode: Int = 0,
        var whitelistMode: Int = 3,
        var cmee: Int = 2,
        var clvl: Int = 60,
        var cmic: Int = 8,
        var vtd: Int = 3,
        var cmgf: Int = 1,
        var cscs: String = "GSM",
        var cnmi: String = "2,1,0,0,0"
    )

    private data class RowMsg(val text: String, val color: Int)

    private lateinit var tvStatus: TextView
    private lateinit var tvBaudWarn: TextView
    private lateinit var spPort: Spinner
    private lateinit var spHostBaud: Spinner
    private lateinit var btnRefreshUsb: Button
    private lateinit var btnConnect: Button
    private lateinit var cbAutoAtw: CheckBox
    private lateinit var btnReadAll: Button
    private lateinit var btnSaveAll: Button
    private lateinit var llContent: LinearLayout

    private lateinit var tabCore: Button
    private lateinit var tabWhitelist: Button
    private lateinit var tabSms: Button
    private lateinit var tabAmr: Button
    private lateinit var tabReference: Button
    private lateinit var tabTerminal: Button

    private lateinit var usbUart: UsbUartManager
    private var usbPorts: List<UsbUartManager.PortInfo> = emptyList()
    private var selectedPortIndex: Int = 0 // 0 = emulator, 1..N = real USB-OTG UART

    private var activeTab: Tab = Tab.CORE
    private var wlFilter: WlFilter = WlFilter.ALL
    private val draft = DraftState()
    private val wlDrafts = mutableMapOf<Int, String>()
    private val rowMessages = mutableMapOf<String, RowMsg>()

    // Real-mode parsed SMS & command cache
    private val realLogs = mutableListOf<Sim800Emulator.LogLine>()
    private var realSmsMemoryText = "Нажмите «Считать SMS»"
    private val realSmsList = mutableListOf<Sim800Emulator.SmsEntry>()
    private var smsRecipientDraft = "+79494407404"
    private var smsBodyDraft = "TEST STATUS"
    private var ussdDraft = "*100#"
    private var smsNotice: RowMsg? = null

    // Reference filter
    private var refCategory: String = "Все"
    private var refQuery: String = ""

    // Terminal input & history
    private var terminalInputDraft: String = ""
    private val terminalHistory = mutableListOf<String>()

    // AMR picker state
    private var pickedAmrName: String = ""
    private var pickedAmrBytes: ByteArray? = null
    private var amrNotice: RowMsg? = null
    private var lastReadPreview: Sim800Emulator.AmrFileEntry? = null
    private var suppressSpinnerCallbacks = false

    private val amrPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            handlePickedAmrUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sim800)

        tvStatus = findViewById(R.id.tvSim800Status)
        tvBaudWarn = findViewById(R.id.tvSimBaudWarn)
        spPort = findViewById(R.id.spSimPort)
        spHostBaud = findViewById(R.id.spSimHostBaud)
        btnRefreshUsb = findViewById(R.id.btnSimRefreshUsb)
        btnConnect = findViewById(R.id.btnSimConnect)
        cbAutoAtw = findViewById(R.id.cbSimAutoAtw)
        btnReadAll = findViewById(R.id.btnSimReadAll)
        btnSaveAll = findViewById(R.id.btnSimSaveAll)
        llContent = findViewById(R.id.llSimContent)

        tabCore = findViewById(R.id.tabSimCore)
        tabWhitelist = findViewById(R.id.tabSimWhitelist)
        tabSms = findViewById(R.id.tabSimSms)
        tabAmr = findViewById(R.id.tabSimAmr)
        tabReference = findViewById(R.id.tabSimReference)
        tabTerminal = findViewById(R.id.tabSimTerminal)

        usbUart = UsbUartManager(
            context = this,
            onStatus = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                refreshHeaderAndTabs()
                renderActiveTab()
            },
            onRawLine = { dir, text ->
                realLogs.add(Sim800Emulator.LogLine(Sim800Emulator.timeNow(), dir, text))
                if (realLogs.size > 240) realLogs.removeAt(0)
            }
        )
        usbUart.register()

        findViewById<Button>(R.id.btnBackSim800).setOnClickListener { finish() }

        syncDraftsFromEmulator()
        setupConnectionControls()

        tabCore.setOnClickListener { switchTab(Tab.CORE) }
        tabWhitelist.setOnClickListener { switchTab(Tab.WHITELIST) }
        tabSms.setOnClickListener { switchTab(Tab.SMS) }
        tabAmr.setOnClickListener { switchTab(Tab.AMR) }
        tabReference.setOnClickListener { switchTab(Tab.REFERENCE) }
        tabTerminal.setOnClickListener { switchTab(Tab.TERMINAL) }

        refreshHeaderAndTabs()
        renderActiveTab()
    }

    override fun onDestroy() {
        usbUart.unregister()
        super.onDestroy()
    }

    private fun isRealUsbSelected(): Boolean = selectedPortIndex > 0

    private fun isActiveConnected(): Boolean =
        if (isRealUsbSelected()) usbUart.isConnected else Sim800Emulator.isConnected

    private fun activeLogs(): List<Sim800Emulator.LogLine> =
        if (isRealUsbSelected()) realLogs else Sim800Emulator.getLogs()

    private fun executeAt(
        command: String,
        syncHostBaudOnIpr: Boolean = false,
        onDone: (lines: List<String>, isError: Boolean) -> Unit
    ) {
        if (isRealUsbSelected()) {
            usbUart.sendAtCommand(command) { lines, isErr ->
                if (!isErr) parseRealResponses(command, lines)
                onDone(lines, isErr)
            }
        } else {
            val res = Sim800Emulator.sendCommand(command, syncHostBaudOnIpr = syncHostBaudOnIpr)
            onDone(res.responses, res.isError)
        }
    }

    private fun executeSequence(commands: List<String>, onFinished: () -> Unit) {
        if (commands.isEmpty()) {
            onFinished()
            return
        }
        if (isRealUsbSelected()) {
            var idx = 0
            fun next() {
                if (idx >= commands.size) {
                    onFinished()
                    return
                }
                val cmd = commands[idx++]
                executeAt(cmd, syncHostBaudOnIpr = cmd.startsWith("AT+IPR=")) { _, _ -> next() }
            }
            next()
        } else {
            commands.forEach { Sim800Emulator.sendCommand(it, syncHostBaudOnIpr = it.startsWith("AT+IPR=")) }
            onFinished()
        }
    }

    private fun parseRealResponses(command: String, lines: List<String>) {
        val r = Sim800Emulator.getRam()
        val upper = command.uppercase()
        if (upper == "AT+CMGL=\"ALL\"" || upper.startsWith("AT+CMGL")) {
            realSmsList.clear()
            var i = 0
            while (i < lines.size) {
                val m = Regex("^\\+CMGL:\\s*(\\d+),\"([^\"]*)\",\"([^\"]*)\",\"[^\"]*\",\"([^\"]*)\"").find(lines[i])
                if (m != null) {
                    val body = if (i + 1 < lines.size && lines[i + 1] != "OK") lines[i + 1] else ""
                    realSmsList.add(
                        Sim800Emulator.SmsEntry(
                            m.groupValues[1].toInt(),
                            m.groupValues[2],
                            m.groupValues[3],
                            m.groupValues[4],
                            body
                        )
                    )
                    i += 2
                } else {
                    i++
                }
            }
        }
        lines.forEach { line ->
            Regex("^\\+IPR:\\s*(\\d+)").find(line)?.let { r.ipr = it.groupValues[1].toInt() }
            Regex("^\\+CLIP:\\s*([01])").find(line)?.let { r.clip = it.groupValues[1] == "1" }
            Regex("^\\+CMEE:\\s*([012])").find(line)?.let { r.cmee = it.groupValues[1].toInt() }
            Regex("^\\+DDET:\\s*([01])(?:,(\\d+))?(?:,([01]))?").find(line)?.let {
                r.ddetMode = it.groupValues[1] == "1"
                if (it.groupValues[3].isNotEmpty()) r.ddetReportMode = it.groupValues[3].toInt()
            }
            Regex("^\\+CLVL:\\s*(\\d+)").find(line)?.let { r.clvl = it.groupValues[1].toInt() }
            Regex("^\\+VTD:\\s*(\\d+)").find(line)?.let { r.vtd = it.groupValues[1].toInt() }
            Regex("^\\+CMGF:\\s*([01])").find(line)?.let { r.cmgf = it.groupValues[1].toInt() }
            Regex("^\\+CSCS:\\s*\"([^\"]+)\"").find(line)?.let { r.cscs = it.groupValues[1] }
            Regex("^\\+CNMI:\\s*([0-9,]+)").find(line)?.let { r.cnmi = it.groupValues[1] }
            Regex("^\\+CPMS:\\s*\"[^\"]*\",(\\d+),(\\d+)").find(line)?.let {
                realSmsMemoryText = "Занято ${it.groupValues[1]} из ${it.groupValues[2]}"
            }
            Regex("^\\+CMIC:\\s*\\(0,(\\d+)\\)").find(line)?.let { r.cmic = it.groupValues[1].toInt() }
            if (upper == "ATS0?" && Regex("^\\d{1,3}$").matches(line)) {
                r.s0 = line.toInt()
            }
            Regex("^\\+CWHITELIST:\\s*([0123]),(\\d+),\"([^\"]*)\"").find(line)?.let {
                r.whitelistMode = it.groupValues[1].toInt()
                val slot = it.groupValues[2].toInt()
                val num = it.groupValues[3]
                if (slot in 1..30) {
                    r.whitelist.removeAll { e -> e.index == slot }
                    if (num.isNotEmpty()) r.whitelist.add(Sim800Emulator.WhitelistEntry(slot, num))
                }
            }
        }
    }

    private fun refreshPortList() {
        usbPorts = usbUart.scanPorts()
        val labels = mutableListOf("Эмулятор SIM800")
        usbPorts.forEach { labels.add(it.label) }
        suppressSpinnerCallbacks = true
        spPort.adapter = darkSpinnerAdapter(labels)
        if (selectedPortIndex >= labels.size) selectedPortIndex = 0
        spPort.setSelection(selectedPortIndex)
        suppressSpinnerCallbacks = false
    }

    private fun setupConnectionControls() {
        refreshPortList()

        spPort.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!suppressSpinnerCallbacks) {
                    if (usbUart.isConnected && pos == 0) usbUart.close()
                    selectedPortIndex = pos
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnRefreshUsb.setOnClickListener {
            refreshPortList()
            val found = usbPorts.size
            Toast.makeText(
                this,
                if (found > 0) "Найдено USB-UART: $found" else "USB-OTG адаптеры не найдены",
                Toast.LENGTH_SHORT
            ).show()
            refreshHeaderAndTabs()
        }

        val baudLabels = Sim800Emulator.BAUD_RATES.map { if (it == 0) "Auto" else "$it" }
        suppressSpinnerCallbacks = true
        spHostBaud.adapter = darkSpinnerAdapter(baudLabels)
        spHostBaud.setSelection(max(0, Sim800Emulator.BAUD_RATES.indexOf(Sim800Emulator.hostBaud)))
        suppressSpinnerCallbacks = false
        spHostBaud.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!suppressSpinnerCallbacks) {
                    Sim800Emulator.hostBaud = Sim800Emulator.BAUD_RATES[pos]
                    refreshHeaderAndTabs()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        cbAutoAtw.isChecked = Sim800Emulator.autoSaveNvram
        cbAutoAtw.setOnCheckedChangeListener { _, checked ->
            Sim800Emulator.autoSaveNvram = checked
        }

        btnConnect.setOnClickListener {
            if (isRealUsbSelected()) {
                if (usbUart.isConnected) {
                    usbUart.close()
                } else {
                    val info = usbPorts.getOrNull(selectedPortIndex - 1)
                    if (info != null) {
                        usbUart.connect(info, Sim800Emulator.hostBaud)
                    } else {
                        Toast.makeText(this, "Адаптер не найден — нажмите ↻", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                Sim800Emulator.isConnected = !Sim800Emulator.isConnected
                Sim800Emulator.appendLog(
                    "SYS",
                    if (Sim800Emulator.isConnected) "Подключено: Эмулятор SIM800" else "Эмулятор отключён"
                )
            }
            refreshHeaderAndTabs()
            renderActiveTab()
        }

        btnReadAll.setOnClickListener {
            val cmds = listOf(
                "AT", "AT+CSQ", "AT+CREG?", "AT+CBC",
                "AT+IPR?", "AT+CLIP?", "ATS0?", "AT+DDET?", "AT+CMEE?",
                "AT+CLVL?", "AT+CMIC?", "AT+VTD?", "AT+CMGF?", "AT+CSCS?", "AT+CNMI?",
                "AT+CWHITELIST?", "AT+CPMS?", "AT+FSMEM", "AT+FSLS=${Sim800Emulator.FS_DIR}", "AT&V"
            )
            executeSequence(cmds) {
                syncDraftsFromEmulator()
                val ts = Sim800Emulator.timeNow()
                listOf("ipr", "echo", "verbose", "clip", "s0", "ddet", "wlMode", "cmee", "clvl", "cmic", "vtd", "cmgf", "cscs", "cnmi")
                    .forEach { rowMessages[it] = RowMsg("Считано · $ts", colorOk()) }
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        }

        btnSaveAll.setOnClickListener {
            val cmds = mutableListOf(
                "AT+IPR=${draft.ipr}",
                if (draft.echo) "ATE1" else "ATE0",
                if (draft.verbose) "ATV1" else "ATV0",
                "AT+CMEE=${draft.cmee}",
                "AT+CLIP=${if (draft.clip) 1 else 0}",
                "ATS0=${draft.s0}",
                when {
                    !draft.ddetMode -> "AT+DDET=0"
                    draft.ddetReportMode > 0 -> "AT+DDET=1,0,${draft.ddetReportMode}"
                    else -> "AT+DDET=1"
                },
                "AT+CLVL=${draft.clvl}",
                "AT+CMIC=0,${draft.cmic}",
                "AT+VTD=${draft.vtd}",
                "AT+CMGF=${draft.cmgf}",
                "AT+CSCS=\"${draft.cscs}\"",
                "AT+CNMI=${draft.cnmi.trim()}",
                if (draft.whitelistMode == 0) "AT+CWHITELIST=0" else "AT+CWHITELIST=${draft.whitelistMode}"
            )
            if (Sim800Emulator.autoSaveNvram) cmds.add("AT&W")
            executeSequence(cmds) {
                syncDraftsFromEmulator()
                val label = if (Sim800Emulator.autoSaveNvram) "Сохранено (AT&W)" else "В ОЗУ"
                val ts = Sim800Emulator.timeNow()
                listOf("ipr", "echo", "verbose", "clip", "s0", "ddet", "wlMode", "cmee", "clvl", "cmic", "vtd", "cmgf", "cscs", "cnmi")
                    .forEach { rowMessages[it] = RowMsg("$label · $ts", colorOk()) }
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        }
    }

    private fun syncDraftsFromEmulator() {
        val r = Sim800Emulator.getRam()
        draft.ipr = r.ipr
        draft.echo = r.echo
        draft.verbose = r.verbose
        draft.clip = r.clip
        draft.s0 = r.s0
        draft.ddetMode = r.ddetMode
        draft.ddetReportMode = r.ddetReportMode
        draft.whitelistMode = r.whitelistMode
        draft.cmee = r.cmee
        draft.clvl = r.clvl
        draft.cmic = r.cmic
        draft.vtd = r.vtd
        draft.cmgf = r.cmgf
        draft.cscs = r.cscs
        draft.cnmi = r.cnmi
        for (slot in 1..30) {
            wlDrafts[slot] = Sim800Emulator.getWhitelistNumber(slot)
        }
    }

    private fun switchTab(tab: Tab) {
        activeTab = tab
        refreshHeaderAndTabs()
        renderActiveTab()
    }

    private fun refreshHeaderAndTabs() {
        val r = Sim800Emulator.getRam()
        val connText = when {
            isRealUsbSelected() && usbUart.isConnected -> usbUart.connectedLabel
            isRealUsbSelected() -> "USB не подключён"
            Sim800Emulator.isConnected -> "Эмулятор · ${r.ipr} бод"
            else -> "Эмулятор откл."
        }
        val unsavedText = if (!isRealUsbSelected() && Sim800Emulator.hasUnsavedProfileDiff()) " · не сохр." else ""
        tvStatus.text = "$connText · ${Sim800Emulator.rssiToDbm(r.rssi)}$unsavedText"

        btnConnect.text = if (isActiveConnected()) "Откл." else "Подкл."
        spPort.isEnabled = !usbUart.isConnected

        val baudIdx = Sim800Emulator.BAUD_RATES.indexOf(Sim800Emulator.hostBaud)
        if (baudIdx >= 0 && spHostBaud.selectedItemPosition != baudIdx) {
            suppressSpinnerCallbacks = true
            spHostBaud.setSelection(baudIdx)
            suppressSpinnerCallbacks = false
        }

        if (!isRealUsbSelected() && Sim800Emulator.isBaudMismatch()) {
            tvBaudWarn.visibility = View.VISIBLE
            tvBaudWarn.text = "Разная скорость: хост ${Sim800Emulator.hostBaud}, модем ${r.ipr} бод"
        } else {
            tvBaudWarn.visibility = View.GONE
        }

        tabWhitelist.text = "Список (${r.whitelist.size}/30)"
        tabAmr.text = "AMR (${r.fsFiles.size})"

        styleTabButton(tabCore, activeTab == Tab.CORE)
        styleTabButton(tabWhitelist, activeTab == Tab.WHITELIST)
        styleTabButton(tabSms, activeTab == Tab.SMS)
        styleTabButton(tabAmr, activeTab == Tab.AMR)
        styleTabButton(tabReference, activeTab == Tab.REFERENCE)
        styleTabButton(tabTerminal, activeTab == Tab.TERMINAL)
    }

    private fun styleTabButton(btn: Button, selected: Boolean) {
        if (selected) {
            btn.backgroundTintList = ColorStateList.valueOf(colorAccent())
            btn.setTextColor(colorTextPrimary())
        } else {
            btn.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            btn.setTextColor(colorTextSecondary())
        }
    }

    private fun renderActiveTab() {
        llContent.removeAllViews()
        when (activeTab) {
            Tab.CORE -> renderCoreTab()
            Tab.WHITELIST -> renderWhitelistTab()
            Tab.SMS -> renderSmsTab()
            Tab.AMR -> renderAmrTab()
            Tab.REFERENCE -> renderReferenceTab()
            Tab.TERMINAL -> renderTerminalTab()
        }
    }

    // ==================== CORE TAB ====================

    private fun renderCoreTab() {
        val r = Sim800Emulator.getRam()
        val n = Sim800Emulator.getNvram()

        addParamCard(
            key = "ipr",
            title = "Скорость UART",
            definition = "Для стабильной связи с ПЛК задают 115200 бод.",
            cmdMeta = "AT+IPR · сразу",
            currentText = if (r.ipr == 0) "Авто" else "${r.ipr} бод",
            currentRaw = "AT+IPR=${r.ipr}",
            isRamUnsaved = false,
            readCmd = "AT+IPR?",
            writeCmd = { "AT+IPR=${draft.ipr}" },
            needsAtW = false,
            syncIpr = true,
            inputView = makeSpinner(
                Sim800Emulator.BAUD_RATES.map { if (it == 0) "0 — Авто" else "$it бод" },
                max(0, Sim800Emulator.BAUD_RATES.indexOf(draft.ipr))
            ) { idx -> draft.ipr = Sim800Emulator.BAUD_RATES[idx] }
        )

        addParamCard(
            key = "echo",
            title = "Эхо команд",
            definition = "Повторять ли команду в ответе. Для ПЛК выключают (ATE0).",
            cmdMeta = "ATE · AT&W",
            currentText = if (r.echo) "Включено" else "Выключено",
            currentRaw = if (r.echo) "ATE1" else "ATE0",
            isRamUnsaved = !isRealUsbSelected() && r.echo != n.echo,
            readCmd = "AT&V",
            writeCmd = { if (draft.echo) "ATE1" else "ATE0" },
            needsAtW = true,
            inputView = makeSpinner(
                listOf("Выключено (ATE0)", "Включено (ATE1)"),
                if (draft.echo) 1 else 0
            ) { idx -> draft.echo = idx == 1 }
        )

        addParamCard(
            key = "verbose",
            title = "Формат ответов",
            definition = "Полные текстовые ответы (OK/ERROR) или числовые коды (0/4).",
            cmdMeta = "ATV · AT&W",
            currentText = if (r.verbose) "Полные (текст)" else "Коды (0/4)",
            currentRaw = if (r.verbose) "ATV1" else "ATV0",
            isRamUnsaved = !isRealUsbSelected() && r.verbose != n.verbose,
            readCmd = "AT&V",
            writeCmd = { if (draft.verbose) "ATV1" else "ATV0" },
            needsAtW = true,
            inputView = makeSpinner(
                listOf("Полные (ATV1)", "Коды (ATV0)"),
                if (draft.verbose) 0 else 1
            ) { idx -> draft.verbose = idx == 0 }
        )

        addParamCard(
            key = "clip",
            title = "Определитель номера (АОН)",
            definition = "Выводит номер звонящего (+CLIP) после RING.",
            cmdMeta = "AT+CLIP · AT&W",
            currentText = if (r.clip) "Включён" else "Выключен",
            currentRaw = "AT+CLIP=${if (r.clip) 1 else 0}",
            isRamUnsaved = !isRealUsbSelected() && r.clip != n.clip,
            readCmd = "AT+CLIP?",
            writeCmd = { "AT+CLIP=${if (draft.clip) 1 else 0}" },
            needsAtW = true,
            inputView = makeSpinner(
                listOf("Включён (1)", "Выключен (0)"),
                if (draft.clip) 0 else 1
            ) { idx -> draft.clip = idx == 0 }
        )

        addParamCard(
            key = "s0",
            title = "Автоответ на звонок",
            definition = "0 — трубку поднимает ПЛК командой ATA.",
            cmdMeta = "ATS0 · AT&W",
            currentText = if (r.s0 == 0) "Выключен" else "${r.s0} гуд.",
            currentRaw = "ATS0=${r.s0}",
            isRamUnsaved = !isRealUsbSelected() && r.s0 != n.s0,
            readCmd = "ATS0?",
            writeCmd = { "ATS0=${draft.s0}" },
            needsAtW = true,
            inputView = makeSpinner(
                Sim800Emulator.S0_VALUES.map { if (it == 0) "0 — Выключен" else "$it гуд." },
                max(0, Sim800Emulator.S0_VALUES.indexOf(draft.s0))
            ) { idx -> draft.s0 = Sim800Emulator.S0_VALUES[idx] }
        )

        val ddetOpts = listOf("Вкл — символ", "Вкл — + длит.", "Выключено (0)")
        val ddetIdx = when {
            !draft.ddetMode -> 2
            draft.ddetReportMode == 1 -> 1
            else -> 0
        }
        addParamCard(
            key = "ddet",
            title = "Распознавание DTMF",
            definition = "Выводит +DTMF при нажатии цифр. На части прошивок в ОЗУ.",
            cmdMeta = "AT+DDET · ОЗУ",
            currentText = when {
                !r.ddetMode -> "Выключено"
                r.ddetReportMode == 1 -> "Вкл (+ длит.)"
                else -> "Вкл (символ)"
            },
            currentRaw = if (!r.ddetMode) "AT+DDET=0" else if (r.ddetReportMode > 0) "AT+DDET=1,0,${r.ddetReportMode}" else "AT+DDET=1",
            isRamUnsaved = !isRealUsbSelected() && r.ddetMode != n.ddetMode,
            readCmd = "AT+DDET?",
            writeCmd = {
                when {
                    !draft.ddetMode -> "AT+DDET=0"
                    draft.ddetReportMode > 0 -> "AT+DDET=1,0,${draft.ddetReportMode}"
                    else -> "AT+DDET=1"
                }
            },
            needsAtW = false,
            inputView = makeSpinner(ddetOpts, ddetIdx) { idx ->
                when (idx) {
                    0 -> { draft.ddetMode = true; draft.ddetReportMode = 0 }
                    1 -> { draft.ddetMode = true; draft.ddetReportMode = 1 }
                    else -> { draft.ddetMode = false }
                }
            }
        )

        val wlOpts = listOf("0 — Выключен", "1 — Звонки", "2 — SMS", "3 — Звонки и SMS")
        addParamCard(
            key = "wlMode",
            title = "Режим белого списка",
            definition = "Фильтр номеров из вкладки «Список (30)».",
            cmdMeta = "AT+CWHITELIST · сразу",
            currentText = "${wlOpts[r.whitelistMode.coerceIn(0, 3)]} (${r.whitelist.size}/30)",
            currentRaw = "AT+CWHITELIST=${r.whitelistMode}",
            isRamUnsaved = false,
            readCmd = "AT+CWHITELIST?",
            writeCmd = { "AT+CWHITELIST=${draft.whitelistMode}" },
            needsAtW = false,
            inputView = makeSpinner(wlOpts, r.whitelistMode.coerceIn(0, 3)) { idx ->
                draft.whitelistMode = idx
            }
        )

        val cmeeOpts = listOf("0 — ERROR", "1 — Код", "2 — Текст")
        addParamCard(
            key = "cmee",
            title = "Подробность ошибок",
            definition = "Режим 2 показывает причину ошибки текстом.",
            cmdMeta = "AT+CMEE · AT&W",
            currentText = cmeeOpts[r.cmee.coerceIn(0, 2)],
            currentRaw = "AT+CMEE=${r.cmee}",
            isRamUnsaved = !isRealUsbSelected() && r.cmee != n.cmee,
            readCmd = "AT+CMEE?",
            writeCmd = { "AT+CMEE=${draft.cmee}" },
            needsAtW = true,
            inputView = makeSpinner(cmeeOpts, draft.cmee.coerceIn(0, 2)) { idx -> draft.cmee = idx }
        )

        addParamCard(
            key = "clvl",
            title = "Громкость динамика",
            definition = "Уровень выхода аудио (0–100).",
            cmdMeta = "AT+CLVL · AT&W",
            currentText = "${r.clvl} / 100",
            currentRaw = "AT+CLVL=${r.clvl}",
            isRamUnsaved = !isRealUsbSelected() && r.clvl != n.clvl,
            readCmd = "AT+CLVL?",
            writeCmd = { "AT+CLVL=${draft.clvl.coerceIn(0, 100)}" },
            needsAtW = true,
            inputView = makeNumberInput(draft.clvl.toString()) { txt ->
                draft.clvl = txt.toIntOrNull()?.coerceIn(0, 100) ?: draft.clvl
            }
        )

        addParamCard(
            key = "cmic",
            title = "Усиление микрофона",
            definition = "Чувствительность канала 0 (0–15).",
            cmdMeta = "AT+CMIC · сразу",
            currentText = "${r.cmic} / 15",
            currentRaw = "AT+CMIC=0,${r.cmic}",
            isRamUnsaved = false,
            readCmd = "AT+CMIC?",
            writeCmd = { "AT+CMIC=0,${draft.cmic.coerceIn(0, 15)}" },
            needsAtW = false,
            inputView = makeNumberInput(draft.cmic.toString()) { txt ->
                draft.cmic = txt.toIntOrNull()?.coerceIn(0, 15) ?: draft.cmic
            }
        )

        addParamCard(
            key = "vtd",
            title = "Длительность исх. DTMF",
            definition = "Длительность тона AT+VTS (шаг 100 мс).",
            cmdMeta = "AT+VTD · ОЗУ",
            currentText = "${r.vtd * 100} мс",
            currentRaw = "AT+VTD=${r.vtd}",
            isRamUnsaved = false,
            readCmd = "AT+VTD?",
            writeCmd = { "AT+VTD=${draft.vtd}" },
            needsAtW = false,
            inputView = makeSpinner(
                Sim800Emulator.VTD_VALUES.map { "$it (${it * 100} мс)" },
                max(0, Sim800Emulator.VTD_VALUES.indexOf(draft.vtd))
            ) { idx -> draft.vtd = Sim800Emulator.VTD_VALUES[idx] }
        )

        val svcCard = makeCard(padDp = 8, bottomMarginDp = 6)
        svcCard.addView(makeText("Профиль и перезагрузка", 12.5f, colorTextPrimary(), bold = true))
        val row1 = makeRow(topMarginDp = 6)
        row1.addView(makeSmallButton("AT&W", primary = true, weight = 1f) {
            executeAt("AT&W") { _, _ -> refreshHeaderAndTabs(); renderActiveTab() }
        })
        row1.addView(spacerHorizontal(4))
        row1.addView(makeSmallButton("AT&V", weight = 1f) {
            executeAt("AT&V") { _, _ -> syncDraftsFromEmulator(); refreshHeaderAndTabs(); renderActiveTab() }
        })
        row1.addView(spacerHorizontal(4))
        row1.addView(makeSmallButton("AT&F", weight = 1f) {
            executeAt("AT&F") { _, _ -> syncDraftsFromEmulator(); refreshHeaderAndTabs(); renderActiveTab() }
        })
        row1.addView(spacerHorizontal(4))
        row1.addView(makeSmallButton("Сброс", danger = true, weight = 1f) {
            executeAt("AT+CFUN=1,1") { _, _ -> syncDraftsFromEmulator(); refreshHeaderAndTabs(); renderActiveTab() }
        })
        svcCard.addView(row1)
        llContent.addView(svcCard)
    }

    private fun addParamCard(
        key: String,
        title: String,
        definition: String,
        cmdMeta: String,
        currentText: String,
        currentRaw: String,
        isRamUnsaved: Boolean,
        readCmd: String,
        writeCmd: () -> String,
        needsAtW: Boolean,
        syncIpr: Boolean = false,
        inputView: View
    ) {
        val card = makeCard(padDp = 8, bottomMarginDp = 6)

        val headRow = makeRow()
        headRow.addView(makeText(title, 13f, colorTextPrimary(), bold = true, weight = 1f))
        headRow.addView(makeText(cmdMeta, 10.5f, colorTextSecondary(), mono = true, wrapWidth = true))
        card.addView(headRow)

        card.addView(makeText(definition, 11f, colorTextSecondary(), topMarginDp = 1))

        // FIXED: wrapWidth = true on label so value is NOT pushed off-screen!
        val valueLine = makeRow(topMarginDp = 4)
        valueLine.addView(makeText("Значение: ", 11.5f, colorTextSecondary(), wrapWidth = true))
        valueLine.addView(makeText("$currentText · $currentRaw", 12f, colorTextPrimary(), mono = true, bold = true, weight = 1f))
        card.addView(valueLine)

        if (isRamUnsaved) {
            card.addView(makeText("В ОЗУ — не сохранено (AT&W)", 10.5f, colorWarn(), topMarginDp = 1))
        }

        // Compact inline row: New value input + Read + Save
        val ctrlRow = makeRow(topMarginDp = 5)
        inputView.layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.3f)
        ctrlRow.addView(inputView)
        ctrlRow.addView(spacerHorizontal(4))
        ctrlRow.addView(makeSmallButton("Считать", weight = 0.72f, heightDp = 32) {
            executeAt(readCmd) { lines, isErr ->
                if (!isErr) {
                    syncDraftsFromEmulator()
                    val preview = lines.firstOrNull { it != "OK" && it != "0" }.orEmpty()
                    rowMessages[key] = RowMsg("Считано: ${preview.ifEmpty { "OK" }}", colorOk())
                } else {
                    rowMessages[key] = RowMsg("Ошибка чтения", colorDanger())
                }
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        })
        ctrlRow.addView(spacerHorizontal(4))
        ctrlRow.addView(makeSmallButton("Сохр.", primary = true, weight = 0.65f, heightDp = 32) {
            executeAt(writeCmd(), syncHostBaudOnIpr = syncIpr) { _, isErr ->
                if (!isErr) {
                    if (needsAtW && Sim800Emulator.autoSaveNvram) {
                        executeAt("AT&W") { _, _ ->
                            rowMessages[key] = RowMsg("Сохранено (AT&W) · ${Sim800Emulator.timeNow()}", colorOk())
                            syncDraftsFromEmulator()
                            refreshHeaderAndTabs()
                            renderActiveTab()
                        }
                        return@executeAt
                    } else if (needsAtW) {
                        rowMessages[key] = RowMsg("В ОЗУ (нужно AT&W)", colorWarn())
                    } else {
                        rowMessages[key] = RowMsg("Сохранено · ${Sim800Emulator.timeNow()}", colorOk())
                    }
                    syncDraftsFromEmulator()
                } else {
                    rowMessages[key] = RowMsg("Ошибка записи", colorDanger())
                }
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        })
        card.addView(ctrlRow)

        rowMessages[key]?.let { msg ->
            card.addView(makeText(msg.text, 10.5f, msg.color, topMarginDp = 3))
        }

        llContent.addView(card)
    }

    // ==================== WHITELIST 30 SLOTS TAB ====================

    private fun renderWhitelistTab() {
        val r = Sim800Emulator.getRam()
        val used = r.whitelist.size
        val free = 30 - used

        val topCard = makeCard(padDp = 8, bottomMarginDp = 6)
        topCard.addView(makeText("Белый список (1–30): занято $used, свободно $free", 13f, colorTextPrimary(), bold = true))

        val filterRow = makeRow(topMarginDp = 6)
        filterRow.addView(makeSmallButton("Все 30", primary = wlFilter == WlFilter.ALL, weight = 1f, heightDp = 32) {
            wlFilter = WlFilter.ALL; renderActiveTab()
        })
        filterRow.addView(spacerHorizontal(4))
        filterRow.addView(makeSmallButton("Занят. ($used)", primary = wlFilter == WlFilter.USED, weight = 1f, heightDp = 32) {
            wlFilter = WlFilter.USED; renderActiveTab()
        })
        filterRow.addView(spacerHorizontal(4))
        filterRow.addView(makeSmallButton("Своб. ($free)", primary = wlFilter == WlFilter.EMPTY, weight = 1f, heightDp = 32) {
            wlFilter = WlFilter.EMPTY; renderActiveTab()
        })
        topCard.addView(filterRow)

        val batchRow = makeRow(topMarginDp = 5)
        batchRow.addView(makeSmallButton("Считать все", weight = 1f, heightDp = 32) {
            executeAt("AT+CWHITELIST?") { _, isErr ->
                if (!isErr) {
                    syncDraftsFromEmulator()
                    val ts = Sim800Emulator.timeNow()
                    for (s in 1..30) {
                        val n = Sim800Emulator.getWhitelistNumber(s)
                        rowMessages["wl-$s"] = RowMsg(if (n.isNotEmpty()) "Считано: $n" else "Пусто · $ts", colorOk())
                    }
                }
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        })
        batchRow.addView(spacerHorizontal(4))
        batchRow.addView(makeSmallButton("Запис. измен.", primary = true, weight = 1f, heightDp = 32) {
            val mode = if (r.whitelistMode == 0) 3 else r.whitelistMode
            val cmds = mutableListOf<String>()
            val slotsChanged = mutableListOf<Int>()
            for (slot in 1..30) {
                val cur = Sim800Emulator.getWhitelistNumber(slot)
                val dr = (wlDrafts[slot] ?: "").trim()
                if (dr != cur) {
                    slotsChanged.add(slot)
                    cmds.add(if (dr.isEmpty()) "AT+CWHITELIST=${r.whitelistMode},$slot,\"\"" else "AT+CWHITELIST=$mode,$slot,\"$dr\"")
                }
            }
            if (cmds.isEmpty()) {
                Toast.makeText(this, "Изменённых слотов нет", Toast.LENGTH_SHORT).show()
                return@makeSmallButton
            }
            executeSequence(cmds) {
                slotsChanged.forEach { slot ->
                    rowMessages["wl-$slot"] = RowMsg("Сохранено", colorOk())
                }
                syncDraftsFromEmulator()
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        })
        batchRow.addView(spacerHorizontal(4))
        batchRow.addView(makeSmallButton("Очистить", danger = true, weight = 0.78f, heightDp = 32) {
            if (r.whitelist.isEmpty()) return@makeSmallButton
            AlertDialog.Builder(this)
                .setTitle("Очистить белый список?")
                .setMessage("Будут удалены все занятые слоты ($used шт.).")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить") { _, _ ->
                    val cmds = Sim800Emulator.getRam().whitelist.map {
                        "AT+CWHITELIST=${Sim800Emulator.getRam().whitelistMode},${it.index},\"\""
                    }
                    executeSequence(cmds) {
                        for (s in 1..30) wlDrafts[s] = ""
                        syncDraftsFromEmulator()
                        refreshHeaderAndTabs()
                        renderActiveTab()
                    }
                }
                .show()
        })
        topCard.addView(batchRow)
        llContent.addView(topCard)

        val slots = (1..30).filter { slot ->
            val hasNum = Sim800Emulator.getWhitelistNumber(slot).isNotEmpty()
            when (wlFilter) {
                WlFilter.ALL -> true
                WlFilter.USED -> hasNum
                WlFilter.EMPTY -> !hasNum
            }
        }

        if (slots.isEmpty()) {
            val emptyCard = makeCard(padDp = 8)
            emptyCard.addView(makeText("Нет слотов для выбранного фильтра.", 12f, colorTextSecondary()))
            llContent.addView(emptyCard)
            return
        }

        slots.forEach { slot ->
            val currentNum = Sim800Emulator.getWhitelistNumber(slot)
            val card = makeCard(padDp = 7, bottomMarginDp = 4)

            val header = makeRow()
            header.addView(makeText("Слот ${slot.toString().padStart(2, '0')}: ", 12f, colorTextSecondary(), mono = true, wrapWidth = true))
            header.addView(
                makeText(
                    currentNum.ifEmpty { "свободно" },
                    12f,
                    if (currentNum.isEmpty()) colorTextSecondary() else colorTextPrimary(),
                    bold = currentNum.isNotEmpty(),
                    mono = currentNum.isNotEmpty(),
                    weight = 1f
                )
            )
            card.addView(header)

            val row = makeRow(topMarginDp = 4)
            val input = makeTextInput(wlDrafts[slot] ?: currentNum, "+7949...") { txt ->
                wlDrafts[slot] = txt
            }
            input.inputType = InputType.TYPE_CLASS_PHONE
            input.layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.3f)
            row.addView(input)
            row.addView(spacerHorizontal(3))
            row.addView(makeSmallButton("Чит.", weight = 0.55f, heightDp = 32) {
                executeAt("AT+CWHITELIST?") { _, isErr ->
                    if (!isErr) {
                        val found = Sim800Emulator.getWhitelistNumber(slot)
                        wlDrafts[slot] = found
                        rowMessages["wl-$slot"] = RowMsg(if (found.isNotEmpty()) "Считано: $found" else "Пусто", colorOk())
                    }
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
            })
            row.addView(spacerHorizontal(3))
            row.addView(makeSmallButton("Сохр.", primary = true, weight = 0.58f, heightDp = 32) {
                val value = (wlDrafts[slot] ?: "").trim()
                val mode = if (r.whitelistMode == 0) 3 else r.whitelistMode
                val cmd = if (value.isEmpty()) "AT+CWHITELIST=${r.whitelistMode},$slot,\"\"" else "AT+CWHITELIST=$mode,$slot,\"$value\""
                executeAt(cmd) { _, isErr ->
                    if (!isErr) {
                        syncDraftsFromEmulator()
                        rowMessages["wl-$slot"] = RowMsg(if (value.isEmpty()) "Очищен" else "Сохранено", colorOk())
                    }
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
            })
            row.addView(spacerHorizontal(3))
            row.addView(makeSmallButton("×", danger = true, weight = 0.34f, heightDp = 32) {
                executeAt("AT+CWHITELIST=${r.whitelistMode},$slot,\"\"") { _, _ ->
                    wlDrafts[slot] = ""
                    syncDraftsFromEmulator()
                    rowMessages["wl-$slot"] = RowMsg("Удалён", colorOk())
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
            })
            card.addView(row)

            rowMessages["wl-$slot"]?.let { msg ->
                card.addView(makeText(msg.text, 10.5f, msg.color, topMarginDp = 2))
            }
            llContent.addView(card)
        }
    }

    // ==================== SMS & USSD TAB ====================

    private fun renderSmsTab() {
        val r = Sim800Emulator.getRam()
        val smsList = if (isRealUsbSelected()) realSmsList else r.smsList

        // SMS Settings compact cards
        addParamCard(
            key = "cmgf",
            title = "Формат SMS",
            definition = "1 — Text (текстовый), 0 — PDU.",
            cmdMeta = "AT+CMGF · AT&W",
            currentText = if (r.cmgf == 1) "Text (1)" else "PDU (0)",
            currentRaw = "AT+CMGF=${r.cmgf}",
            isRamUnsaved = false,
            readCmd = "AT+CMGF?",
            writeCmd = { "AT+CMGF=${draft.cmgf}" },
            needsAtW = true,
            inputView = makeSpinner(listOf("Text (1)", "PDU (0)"), if (draft.cmgf == 1) 0 else 1) { idx ->
                draft.cmgf = if (idx == 0) 1 else 0
            }
        )

        addParamCard(
            key = "cscs",
            title = "Кодировка SMS",
            definition = "GSM — стандарт, UCS2 — кириллица, IRA — ASCII.",
            cmdMeta = "AT+CSCS · AT&W",
            currentText = r.cscs,
            currentRaw = "AT+CSCS=\"${r.cscs}\"",
            isRamUnsaved = false,
            readCmd = "AT+CSCS?",
            writeCmd = { "AT+CSCS=\"${draft.cscs}\"" },
            needsAtW = true,
            inputView = makeSpinner(
                Sim800Emulator.CSCS_VALUES,
                max(0, Sim800Emulator.CSCS_VALUES.indexOf(draft.cscs))
            ) { idx -> draft.cscs = Sim800Emulator.CSCS_VALUES[idx] }
        )

        addParamCard(
            key = "cnmi",
            title = "Уведомления о SMS",
            definition = "2,1,0,0,0 выводит +CMTI при приходе нового SMS.",
            cmdMeta = "AT+CNMI · AT&W",
            currentText = r.cnmi,
            currentRaw = "AT+CNMI=${r.cnmi}",
            isRamUnsaved = false,
            readCmd = "AT+CNMI?",
            writeCmd = { "AT+CNMI=${draft.cnmi.trim()}" },
            needsAtW = true,
            inputView = makeTextInput(draft.cnmi, "2,1,0,0,0") { txt -> draft.cnmi = txt }
        )

        // Send SMS card
        val sendCard = makeCard(padDp = 8, bottomMarginDp = 6)
        sendCard.addView(makeText("Отправка SMS (AT+CMGS)", 13f, colorTextPrimary(), bold = true))
        val numInput = makeTextInput(smsRecipientDraft, "+79494407404") { smsRecipientDraft = it }
        numInput.inputType = InputType.TYPE_CLASS_PHONE
        sendCard.addView(numInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)).apply { topMargin = dp(5) })

        val msgInput = makeTextInput(smsBodyDraft, "Текст сообщения…") { smsBodyDraft = it }
        sendCard.addView(msgInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)).apply { topMargin = dp(5) })

        sendCard.addView(makeSmallButton("Отправить SMS", primary = true, topMarginDp = 6, heightDp = 34) {
            val num = smsRecipientDraft.trim()
            val body = smsBodyDraft.trim()
            if (num.isEmpty() || body.isEmpty()) {
                smsNotice = RowMsg("Укажите номер и текст сообщения", colorDanger())
                renderActiveTab()
                return@makeSmallButton
            }
            if (isRealUsbSelected()) {
                usbUart.sendSms(num, body) { _, isErr ->
                    smsNotice = RowMsg(if (isErr) "Ошибка отправки SMS" else "SMS отправлено через USB-UART", if (isErr) colorDanger() else colorOk())
                    renderActiveTab()
                }
            } else {
                val res = Sim800Emulator.sendSms(num, body)
                smsNotice = RowMsg(if (res.isError) "Ошибка отправки" else "SMS отправлено (эмуляция)", if (res.isError) colorDanger() else colorOk())
                renderActiveTab()
            }
        })
        smsNotice?.let { sendCard.addView(makeText(it.text, 11f, it.color, topMarginDp = 4)) }
        llContent.addView(sendCard)

        // USSD card
        val ussdCard = makeCard(padDp = 8, bottomMarginDp = 6)
        ussdCard.addView(makeText("USSD-запрос (баланс / статус)", 13f, colorTextPrimary(), bold = true))
        val ussdRow = makeRow(topMarginDp = 5)
        val ussdInput = makeTextInput(ussdDraft, "*100#") { ussdDraft = it }
        ussdInput.layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.3f)
        ussdRow.addView(ussdInput)
        ussdRow.addView(spacerHorizontal(4))
        ussdRow.addView(makeSmallButton("Запрос", primary = true, weight = 0.7f, heightDp = 32) {
            executeAt("AT+CUSD=1,\"${ussdDraft.trim()}\"") { lines, isErr ->
                val resp = lines.firstOrNull { it.startsWith("+CUSD:") } ?: lines.firstOrNull().orEmpty()
                smsNotice = RowMsg(if (isErr) "Ошибка USSD" else resp.ifEmpty { "OK" }, if (isErr) colorDanger() else colorOk())
                renderActiveTab()
            }
        })
        ussdCard.addView(ussdRow)
        llContent.addView(ussdCard)

        // SMS List card
        val listCard = makeCard(padDp = 8, bottomMarginDp = 6)
        val memLabel = if (isRealUsbSelected()) realSmsMemoryText else "В памяти: ${smsList.size} из 25"
        listCard.addView(makeText("Сообщения SMS ($memLabel)", 13f, colorTextPrimary(), bold = true))
        val lBtns = makeRow(topMarginDp = 6)
        lBtns.addView(makeSmallButton("Память", weight = 0.8f, heightDp = 32) {
            executeAt("AT+CPMS?") { _, _ -> renderActiveTab() }
        })
        lBtns.addView(spacerHorizontal(4))
        lBtns.addView(makeSmallButton("Считать SMS", primary = true, weight = 1f, heightDp = 32) {
            executeAt("AT+CMGL=\"ALL\"") { _, _ -> renderActiveTab() }
        })
        lBtns.addView(spacerHorizontal(4))
        lBtns.addView(makeSmallButton("Удалить все", danger = true, weight = 0.9f, heightDp = 32) {
            executeAt("AT+CMGD=1,4") { _, _ ->
                if (isRealUsbSelected()) realSmsList.clear()
                renderActiveTab()
            }
        })
        listCard.addView(lBtns)
        llContent.addView(listCard)

        if (smsList.isEmpty()) {
            val emptyCard = makeCard(padDp = 8)
            emptyCard.addView(makeText("Сообщений нет. Нажмите «Считать SMS».", 11.5f, colorTextSecondary()))
            llContent.addView(emptyCard)
        } else {
            smsList.toList().forEach { sms ->
                val card = makeCard(padDp = 8, bottomMarginDp = 5)
                val hdr = makeRow()
                hdr.addView(makeText("#${sms.index} · ${sms.sender}", 12.5f, colorTextPrimary(), bold = true, weight = 1f))
                hdr.addView(makeText(sms.status, 10.5f, colorTextSecondary(), wrapWidth = true))
                card.addView(hdr)
                card.addView(makeText(sms.body, 12f, colorTextPrimary(), topMarginDp = 3))
                val act = makeRow(topMarginDp = 5)
                act.addView(makeText(sms.timestamp, 10.5f, colorTextSecondary(), mono = true, weight = 1f))
                act.addView(makeSmallButton("Читать", weight = 0f, heightDp = 30) {
                    executeAt("AT+CMGR=${sms.index}") { _, _ -> renderActiveTab() }
                })
                act.addView(spacerHorizontal(4))
                act.addView(makeSmallButton("Удалить", danger = true, weight = 0f, heightDp = 30) {
                    executeAt("AT+CMGD=${sms.index}") { _, isErr ->
                        if (!isErr && isRealUsbSelected()) realSmsList.removeAll { it.index == sms.index }
                        renderActiveTab()
                    }
                })
                card.addView(act)
                llContent.addView(card)
            }
        }
    }

    // ==================== AMR FILES TAB ====================

    private fun handlePickedAmrUri(uri: Uri) {
        runCatching {
            val fileName = resolveFileName(uri) ?: "voice.amr"
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            pickedAmrName = Sim800Emulator.normalizeAmrPath(fileName).first
            pickedAmrBytes = bytes
            val okHeader = Sim800Emulator.hasAmrHeader(bytes)
            amrNotice = if (okHeader) {
                RowMsg("Выбран: $pickedAmrName (${Sim800Emulator.formatBytesShort(bytes.size)}, #!AMR OK)", colorOk())
            } else {
                RowMsg("Без #!AMR заголовка. Нужен AMR-NB 8 кГц моно (${Sim800Emulator.formatBytesShort(bytes.size)})", colorWarn())
            }
            renderActiveTab()
        }.onFailure {
            amrNotice = RowMsg("Ошибка чтения файла: ${it.message}", colorDanger())
            renderActiveTab()
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun renderAmrTab() {
        val r = Sim800Emulator.getRam()
        val used = Sim800Emulator.getFsUsedBytes()
        val free = Sim800Emulator.getFsFreeBytes()
        val pct = min(100, (used * 100) / max(1, r.fsTotalBytes))

        val memCard = makeCard(padDp = 8, bottomMarginDp = 6)
        memCard.addView(makeText("Память модема (${Sim800Emulator.FS_DIR})", 13f, colorTextPrimary(), bold = true))
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = pct
        }
        memCard.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(6) })
        memCard.addView(
            makeText(
                "Свободно: ${Sim800Emulator.formatBytesShort(free)} ($free Б) · Занято: ${Sim800Emulator.formatBytesShort(used)} ($pct%)",
                11.5f, colorTextSecondary(), topMarginDp = 4
            )
        )
        val memBtns = makeRow(topMarginDp = 6)
        memBtns.addView(makeSmallButton("Считать память", weight = 1f, heightDp = 32) {
            executeAt("AT+FSMEM") { lines, _ ->
                val resp = lines.firstOrNull { it.startsWith("+FSMEM:") }.orEmpty()
                if (resp.isNotEmpty()) amrNotice = RowMsg(resp, colorOk())
                refreshHeaderAndTabs(); renderActiveTab()
            }
        })
        memBtns.addView(spacerHorizontal(4))
        memBtns.addView(makeSmallButton("Список файлов", weight = 1f, heightDp = 32) {
            executeAt("AT+FSLS=${Sim800Emulator.FS_DIR}") { _, _ -> refreshHeaderAndTabs(); renderActiveTab() }
        })
        memCard.addView(memBtns)
        llContent.addView(memCard)

        val upCard = makeCard(padDp = 8, bottomMarginDp = 6)
        upCard.addView(makeText("Загрузка AMR (8 кГц, моно)", 13f, colorTextPrimary(), bold = true))
        val nameInput = makeTextInput(pickedAmrName, "например: gate_open.amr") { pickedAmrName = it }
        upCard.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)).apply { topMargin = dp(5) })

        val upBtns = makeRow(topMarginDp = 6)
        upBtns.addView(makeSmallButton("Выбрать .amr", weight = 1f, heightDp = 32) {
            amrPicker.launch(arrayOf("audio/amr", "application/octet-stream", "*/*"))
        })
        upBtns.addView(spacerHorizontal(4))
        upBtns.addView(makeSmallButton("Загрузить", primary = true, weight = 1f, heightDp = 32) {
            val bytes = pickedAmrBytes
            if (bytes == null) {
                amrNotice = RowMsg("Сначала выберите .amr файл.", colorDanger())
                renderActiveTab()
                return@makeSmallButton
            }
            val (ok, msg) = Sim800Emulator.storeRealAmrBytes(pickedAmrName.ifBlank { "voice.amr" }, bytes)
            amrNotice = RowMsg(msg, if (ok) colorOk() else colorDanger())
            if (ok) {
                lastReadPreview = Sim800Emulator.getRam().fsFiles.lastOrNull()
                pickedAmrBytes = null
                pickedAmrName = ""
            }
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        upCard.addView(upBtns)
        amrNotice?.let { upCard.addView(makeText(it.text, 11f, it.color, topMarginDp = 4)) }
        llContent.addView(upCard)

        r.fsFiles.toList().forEach { file ->
            val isPlaying = r.playingFile == file.name
            val card = makeCard(padDp = 8, bottomMarginDp = 5)
            val hdr = makeRow()
            hdr.addView(makeText(file.name, 12.5f, colorTextPrimary(), bold = true, mono = true, weight = 1f))
            hdr.addView(makeText(Sim800Emulator.formatBytesShort(file.sizeBytes), 11.5f, colorTextSecondary(), mono = true, wrapWidth = true))
            card.addView(hdr)
            val row1 = makeRow(topMarginDp = 5)
            row1.addView(makeSmallButton("Считать", weight = 1f, heightDp = 32) {
                executeAt("AT+FSREAD=\"${file.path}\",0,${min(64, max(24, file.sizeBytes))},0") { _, isErr ->
                    if (!isErr) lastReadPreview = file
                    refreshHeaderAndTabs(); renderActiveTab()
                }
            })
            row1.addView(spacerHorizontal(3))
            row1.addView(makeSmallButton("Размер", weight = 0.85f, heightDp = 32) {
                executeAt("AT+FSFLSIZE=\"${file.path}\"") { _, _ ->
                    Toast.makeText(this, "${file.name}: ${file.sizeBytes} Б", Toast.LENGTH_SHORT).show()
                }
            })
            row1.addView(spacerHorizontal(3))
            row1.addView(makeSmallButton(if (isPlaying) "Стоп" else "Играть", primary = isPlaying, weight = 0.85f, heightDp = 32) {
                executeAt(if (isPlaying) "AT+CPAMR" else "AT+CPAMR=\"${file.path}\",0") { _, _ ->
                    refreshHeaderAndTabs(); renderActiveTab()
                }
            })
            row1.addView(spacerHorizontal(3))
            row1.addView(makeSmallButton("×", danger = true, weight = 0.4f, heightDp = 32) {
                executeAt("AT+FSDEL=\"${file.path}\"") { _, _ ->
                    if (lastReadPreview?.name == file.name) lastReadPreview = null
                    refreshHeaderAndTabs(); renderActiveTab()
                }
            })
            card.addView(row1)
            llContent.addView(card)
        }

        lastReadPreview?.let { preview ->
            val pCard = makeCard(padDp = 8)
            pCard.addView(makeText("Прочитано: ${preview.path}", 11.5f, colorTextPrimary(), bold = true, mono = true))
            val hexView = makeText(preview.previewHex.ifEmpty { "— пустой файл —" }, 10.5f, colorTextPrimary(), mono = true, topMarginDp = 4)
            hexView.setBackgroundColor(colorBgDark())
            hexView.setPadding(dp(6), dp(6), dp(6), dp(6))
            hexView.setTextIsSelectable(true)
            pCard.addView(hexView)
            llContent.addView(pCard)
        }
    }

    // ==================== COMMAND REFERENCE TAB ====================

    private fun renderReferenceTab() {
        val filterCard = makeCard(padDp = 8, bottomMarginDp = 6)
        filterCard.addView(makeText("Справочник AT-команд SIM800", 13f, colorTextPrimary(), bold = true))

        val searchInput = makeTextInput(refQuery, "Поиск: DTMF, SMS, CSQ, AMR…") { txt ->
            refQuery = txt
        }
        val fRow = makeRow(topMarginDp = 5)
        searchInput.layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.3f)
        fRow.addView(searchInput)
        fRow.addView(spacerHorizontal(4))
        fRow.addView(makeSmallButton("Найти", primary = true, weight = 0.55f, heightDp = 32) {
            renderActiveTab()
        })
        filterCard.addView(fRow)

        val catSpinner = makeSpinner(
            Sim800CommandCatalog.CATEGORIES,
            max(0, Sim800CommandCatalog.CATEGORIES.indexOf(refCategory))
        ) { idx ->
            val chosen = Sim800CommandCatalog.CATEGORIES[idx]
            if (chosen != refCategory) {
                refCategory = chosen
                renderActiveTab()
            }
        }
        filterCard.addView(catSpinner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)).apply { topMargin = dp(5) })
        llContent.addView(filterCard)

        val q = refQuery.trim().lowercase()
        val items = Sim800CommandCatalog.COMMANDS.filter { doc ->
            val matchCat = refCategory == "Все" || doc.category == refCategory
            val matchQ = q.isEmpty() ||
                doc.command.lowercase().contains(q) ||
                doc.title.lowercase().contains(q) ||
                doc.description.lowercase().contains(q)
            matchCat && matchQ
        }

        if (items.isEmpty()) {
            val emptyCard = makeCard(padDp = 8)
            emptyCard.addView(makeText("Команды не найдены.", 12f, colorTextSecondary()))
            llContent.addView(emptyCard)
            return
        }

        items.forEach { doc ->
            val card = makeCard(padDp = 8, bottomMarginDp = 5)
            val hdr = makeRow()
            hdr.addView(makeText(doc.command, 12.5f, colorTextPrimary(), bold = true, mono = true, weight = 1f))
            hdr.addView(makeText(doc.memory, 10.5f, colorTextSecondary(), wrapWidth = true))
            card.addView(hdr)
            card.addView(makeText(doc.title, 12f, colorTextPrimary(), bold = true, topMarginDp = 2))
            card.addView(makeText(doc.description, 11f, colorTextSecondary(), topMarginDp = 1))
            val foot = makeRow(topMarginDp = 4)
            foot.addView(makeText(doc.example, 10.5f, colorTextSecondary(), mono = true, weight = 1f))
            foot.addView(makeSmallButton("Отправить", primary = true, weight = 0f, heightDp = 30) {
                executeAt(doc.example) { lines, isErr ->
                    syncDraftsFromEmulator()
                    val preview = lines.firstOrNull { it != "OK" && it != "0" }.orEmpty()
                    Toast.makeText(
                        this,
                        "${doc.example} → ${if (isErr) "Ошибка" else preview.ifEmpty { "OK" }}",
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshHeaderAndTabs()
                }
            })
            card.addView(foot)
            llContent.addView(card)
        }
    }

    // ==================== TERMINAL TAB ====================

    private fun renderTerminalTab() {
        val termCard = makeCard(padDp = 8, bottomMarginDp = 6)
        val hdr = makeRow()
        hdr.addView(makeText("Терминал UART (TX/RX)", 13f, colorTextPrimary(), bold = true, weight = 1f))
        hdr.addView(makeSmallButton("Очистить", weight = 0f, heightDp = 30) {
            if (isRealUsbSelected()) realLogs.clear() else Sim800Emulator.clearLogs()
            renderActiveTab()
        })
        termCard.addView(hdr)

        // Prominent manual AT command input with border
        termCard.addView(makeText("Ручной ввод AT-команды:", 11f, colorTextSecondary(), topMarginDp = 6))
        val cmdRow = makeRow(topMarginDp = 3)
        val input = makeTextInput(terminalInputDraft, "AT+CSQ, AT+DDET=1, AT+FSMEM…") {
            terminalInputDraft = it
        }
        input.typeface = Typeface.MONOSPACE
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.background = GradientDrawable().apply {
            setColor(Color.parseColor("#0F172A"))
            setStroke(dp(1), Color.parseColor("#3B82F6"))
            cornerRadius = dp(6).toFloat()
        }
        val sendNow: () -> Unit = {
            val cmd = input.text.toString().trim()
            if (cmd.isNotEmpty()) {
                terminalHistory.remove(cmd)
                terminalHistory.add(0, cmd)
                if (terminalHistory.size > 6) terminalHistory.removeAt(terminalHistory.lastIndex)
                terminalInputDraft = ""
                executeAt(cmd) { _, _ ->
                    syncDraftsFromEmulator()
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
            }
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendNow(); true
            } else false
        }
        cmdRow.addView(input, LinearLayout.LayoutParams(0, dp(36), 1.4f))
        cmdRow.addView(spacerHorizontal(5))
        cmdRow.addView(makeSmallButton("Отпр.", primary = true, weight = 0.52f, heightDp = 36) { sendNow() })
        termCard.addView(cmdRow)

        if (terminalHistory.isNotEmpty()) {
            val hRow = makeRow(topMarginDp = 4)
            terminalHistory.take(4).forEachIndexed { idx, oldCmd ->
                if (idx > 0) hRow.addView(spacerHorizontal(3))
                hRow.addView(makeSmallButton(oldCmd, weight = 1f, heightDp = 28) {
                    terminalInputDraft = oldCmd
                    renderActiveTab()
                })
            }
            termCard.addView(hRow)
        }

        val logText = activeLogs().joinToString("\n") { line ->
            val notePart = if (!line.note.isNullOrBlank()) "  (${line.note})" else ""
            "${line.timestamp} ${line.direction} ${line.text}$notePart"
        }.ifEmpty { "Журнал пуст. Введите AT-команду выше." }

        val logView = makeText(logText, 10.5f, Color.parseColor("#CBD5E1"), mono = true, topMarginDp = 6)
        logView.setBackgroundColor(colorBgDark())
        logView.setPadding(dp(7), dp(7), dp(7), dp(7))
        logView.setTextIsSelectable(true)
        termCard.addView(logView)

        val q1 = makeRow(topMarginDp = 6)
        listOf("AT", "AT+CSQ", "AT+CBC", "AT+FSMEM").forEachIndexed { idx, cmd ->
            if (idx > 0) q1.addView(spacerHorizontal(3))
            q1.addView(makeSmallButton(cmd, weight = 1f, heightDp = 30) {
                executeAt(cmd) { _, _ -> refreshHeaderAndTabs(); renderActiveTab() }
            })
        }
        termCard.addView(q1)

        val q2 = makeRow(topMarginDp = 4)
        listOf("AT+CREG?", "AT+CPMS?", "AT&V", "AT&W").forEachIndexed { idx, cmd ->
            if (idx > 0) q2.addView(spacerHorizontal(3))
            q2.addView(makeSmallButton(cmd, weight = 1f, heightDp = 30) {
                executeAt(cmd) { _, _ -> syncDraftsFromEmulator(); refreshHeaderAndTabs(); renderActiveTab() }
            })
        }
        termCard.addView(q2)
        llContent.addView(termCard)

        if (!isRealUsbSelected()) {
            val simCard = makeCard(padDp = 8, bottomMarginDp = 6)
            simCard.addView(makeText("Проверка звонка и DTMF (эмуляция)", 12.5f, colorTextPrimary(), bold = true))
            val s1 = makeRow(topMarginDp = 5)
            s1.addView(makeSmallButton("Звонок (свой)", weight = 1f, heightDp = 32) {
                Sim800Emulator.simulateIncomingCall(true); renderActiveTab()
            })
            s1.addView(spacerHorizontal(4))
            s1.addView(makeSmallButton("Звонок (чужой)", weight = 1f, heightDp = 32) {
                Sim800Emulator.simulateIncomingCall(false); renderActiveTab()
            })
            simCard.addView(s1)

            val s2 = makeRow(topMarginDp = 4)
            s2.addView(makeSmallButton("ATA", weight = 1f, heightDp = 30) {
                Sim800Emulator.sendCommand("ATA"); renderActiveTab()
            })
            s2.addView(spacerHorizontal(4))
            s2.addView(makeSmallButton("DTMF 5", primary = true, weight = 1f, heightDp = 30) {
                Sim800Emulator.simulateDtmf("5"); renderActiveTab()
            })
            s2.addView(spacerHorizontal(4))
            s2.addView(makeSmallButton("ATH", weight = 1f, heightDp = 30) {
                Sim800Emulator.sendCommand("ATH"); renderActiveTab()
            })
            simCard.addView(s2)
            llContent.addView(simCard)
        }

        val scriptCard = makeCard(padDp = 8)
        val script = Sim800Emulator.buildConfigScript()
        val sHdr = makeRow()
        sHdr.addView(makeText("Готовый скрипт AT", 12.5f, colorTextPrimary(), bold = true, weight = 1f))
        sHdr.addView(makeSmallButton("Копировать", weight = 0f, heightDp = 30) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SIM800 AT Script", script))
            Toast.makeText(this, "Скрипт скопирован", Toast.LENGTH_SHORT).show()
        })
        scriptCard.addView(sHdr)
        val pre = makeText(script, 10.5f, colorTextPrimary(), mono = true, topMarginDp = 5)
        pre.setBackgroundColor(colorBgDark())
        pre.setPadding(dp(7), dp(7), dp(7), dp(7))
        pre.setTextIsSelectable(true)
        scriptCard.addView(pre)
        llContent.addView(scriptCard)
    }

    // ==================== UI HELPERS ====================

    private fun makeCard(padDp: Int = 8, bottomMarginDp: Int = 6): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorSurface())
            setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottomMarginDp) }
        }
    }

    private fun makeRow(topMarginDp: Int = 0): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(topMarginDp) }
        }
    }

    private fun makeText(
        text: String,
        sizeSp: Float,
        color: Int,
        bold: Boolean = false,
        mono: Boolean = false,
        topMarginDp: Int = 0,
        weight: Float = 0f,
        wrapWidth: Boolean = false
    ): TextView {
        return TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (mono) typeface = Typeface.MONOSPACE
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = when {
                weight > 0f -> LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
                wrapWidth -> LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(topMarginDp) }
                else -> LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(topMarginDp) }
            }
        }
    }

    private fun makeSpinner(
        options: List<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit
    ): Spinner {
        return Spinner(this).apply {
            setBackgroundColor(colorElevated())
            adapter = darkSpinnerAdapter(options)
            setSelection(selectedIndex.coerceIn(0, max(0, options.lastIndex)))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    onSelected(pos)
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }

    private fun makeTextInput(
        initial: String,
        hint: String,
        onChanged: (String) -> Unit
    ): EditText {
        return EditText(this).apply {
            setText(initial)
            this.hint = hint
            setHintTextColor(colorTextSecondary())
            setTextColor(colorTextPrimary())
            setBackgroundColor(colorElevated())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    onChanged(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
    }

    private fun makeNumberInput(initial: String, onChanged: (String) -> Unit): EditText {
        return makeTextInput(initial, "0", onChanged).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            typeface = Typeface.MONOSPACE
        }
    }

    private fun makeSmallButton(
        label: String,
        primary: Boolean = false,
        danger: Boolean = false,
        weight: Float = 0f,
        topMarginDp: Int = 0,
        heightDp: Int = 34,
        onClick: () -> Unit
    ): MaterialButton {
        val styleAttr = if (primary || danger) 0 else com.google.android.material.R.attr.materialButtonOutlinedStyle
        val btn = if (styleAttr != 0) MaterialButton(this, null, styleAttr) else MaterialButton(this)
        return btn.apply {
            text = label
            isAllCaps = false
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(6), dp(0), dp(6), dp(0))
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            when {
                danger -> {
                    backgroundTintList = ColorStateList.valueOf(colorDanger())
                    setTextColor(colorTextPrimary())
                }
                primary -> {
                    backgroundTintList = ColorStateList.valueOf(colorAccent())
                    setTextColor(colorTextPrimary())
                }
                else -> {
                    setTextColor(colorTextPrimary())
                }
            }
            layoutParams = when {
                weight > 0f -> LinearLayout.LayoutParams(0, dp(heightDp), weight)
                else -> LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(heightDp)
                ).apply { topMargin = dp(topMarginDp) }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun darkSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                tv.setTextColor(colorTextPrimary())
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                tv.setPadding(dp(6), dp(2), dp(6), dp(2))
                tv.maxLines = 1
                return tv
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getDropDownView(position, convertView, parent) as TextView
                tv.setBackgroundColor(colorElevated())
                tv.setTextColor(colorTextPrimary())
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                tv.setPadding(dp(10), dp(8), dp(10), dp(8))
                return tv
            }
        }.apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun spacerHorizontal(widthDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun colorBgDark() = ContextCompat.getColor(this, R.color.bg_dark)
    private fun colorSurface() = ContextCompat.getColor(this, R.color.surface_dark)
    private fun colorElevated() = ContextCompat.getColor(this, R.color.surface_elevated)
    private fun colorTextPrimary() = ContextCompat.getColor(this, R.color.text_primary)
    private fun colorTextSecondary() = ContextCompat.getColor(this, R.color.text_secondary)
    private fun colorAccent() = ContextCompat.getColor(this, R.color.accent_blue)
    private fun colorOk() = ContextCompat.getColor(this, R.color.status_ok)
    private fun colorWarn() = ContextCompat.getColor(this, R.color.status_warn)
    private fun colorDanger() = ContextCompat.getColor(this, R.color.danger_red)
}
