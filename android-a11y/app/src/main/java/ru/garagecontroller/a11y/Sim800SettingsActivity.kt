package ru.garagecontroller.a11y

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

    private enum class Tab { CORE, WHITELIST, AMR, TERMINAL }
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
    private lateinit var btnConnect: Button
    private lateinit var cbAutoAtw: CheckBox
    private lateinit var btnReadAll: Button
    private lateinit var btnSaveAll: Button
    private lateinit var llContent: LinearLayout

    private lateinit var tabCore: Button
    private lateinit var tabWhitelist: Button
    private lateinit var tabAmr: Button
    private lateinit var tabTerminal: Button

    private var activeTab: Tab = Tab.CORE
    private var wlFilter: WlFilter = WlFilter.ALL
    private val draft = DraftState()
    private val wlDrafts = mutableMapOf<Int, String>()
    private val rowMessages = mutableMapOf<String, RowMsg>()

    // AMR picker state
    private var pickedAmrName: String = ""
    private var pickedAmrBytes: ByteArray? = null
    private var amrNotice: RowMsg? = null
    private var lastReadPreview: Sim800Emulator.AmrFileEntry? = null
    private var suppressSpinnerCallbacks = false

    private val ports = listOf("Эмулятор UART", "USB-TTL CH340", "Bluetooth SPP")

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
        btnConnect = findViewById(R.id.btnSimConnect)
        cbAutoAtw = findViewById(R.id.cbSimAutoAtw)
        btnReadAll = findViewById(R.id.btnSimReadAll)
        btnSaveAll = findViewById(R.id.btnSimSaveAll)
        llContent = findViewById(R.id.llSimContent)

        tabCore = findViewById(R.id.tabSimCore)
        tabWhitelist = findViewById(R.id.tabSimWhitelist)
        tabAmr = findViewById(R.id.tabSimAmr)
        tabTerminal = findViewById(R.id.tabSimTerminal)

        findViewById<Button>(R.id.btnBackSim800).setOnClickListener { finish() }

        syncDraftsFromEmulator()
        setupConnectionControls()

        tabCore.setOnClickListener { switchTab(Tab.CORE) }
        tabWhitelist.setOnClickListener { switchTab(Tab.WHITELIST) }
        tabAmr.setOnClickListener { switchTab(Tab.AMR) }
        tabTerminal.setOnClickListener { switchTab(Tab.TERMINAL) }

        refreshHeaderAndTabs()
        renderActiveTab()
    }

    private fun setupConnectionControls() {
        suppressSpinnerCallbacks = true
        spPort.adapter = darkSpinnerAdapter(ports)
        spPort.setSelection(max(0, ports.indexOf(Sim800Emulator.selectedPort)))
        spPort.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!suppressSpinnerCallbacks) {
                    Sim800Emulator.selectedPort = ports[pos]
                    refreshHeaderAndTabs()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val baudLabels = Sim800Emulator.BAUD_RATES.map { if (it == 0) "Auto" else "$it бод" }
        spHostBaud.adapter = darkSpinnerAdapter(baudLabels)
        spHostBaud.setSelection(max(0, Sim800Emulator.BAUD_RATES.indexOf(Sim800Emulator.hostBaud)))
        spHostBaud.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!suppressSpinnerCallbacks) {
                    Sim800Emulator.hostBaud = Sim800Emulator.BAUD_RATES[pos]
                    refreshHeaderAndTabs()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        suppressSpinnerCallbacks = false

        cbAutoAtw.isChecked = Sim800Emulator.autoSaveNvram
        cbAutoAtw.setOnCheckedChangeListener { _, checked ->
            Sim800Emulator.autoSaveNvram = checked
        }

        btnConnect.setOnClickListener {
            Sim800Emulator.isConnected = !Sim800Emulator.isConnected
            if (Sim800Emulator.isConnected) {
                Sim800Emulator.appendLog("SYS", "Подключено: ${Sim800Emulator.selectedPort} (${Sim800Emulator.hostBaud} бод)")
            } else {
                Sim800Emulator.appendLog("SYS", "Порт отключён")
            }
            refreshHeaderAndTabs()
            renderActiveTab()
        }

        btnReadAll.setOnClickListener {
            val cmds = listOf(
                "AT", "ATI", "AT+CSQ", "AT+CREG?", "AT+CBC",
                "AT+IPR?", "AT+CLIP?", "ATS0?", "AT+DDET?", "AT+CMEE?",
                "AT+CLVL?", "AT+CMIC?", "AT+VTD?", "AT+CMGF?", "AT+CSCS?", "AT+CNMI?",
                "AT+CWHITELIST?", "AT+FSMEM", "AT+FSLS=${Sim800Emulator.FS_DIR}", "AT&V"
            )
            Sim800Emulator.appendLog("SYS", "Считывание всех параметров SIM800…")
            cmds.forEach { Sim800Emulator.sendCommand(it) }
            syncDraftsFromEmulator()
            val ts = Sim800Emulator.timeNow()
            listOf("ipr", "echo", "verbose", "clip", "s0", "ddet", "wlMode", "cmee", "clvl", "cmic", "vtd", "cmgf", "cscs", "cnmi")
                .forEach { rowMessages[it] = RowMsg("Считано · $ts", colorOk()) }
            refreshHeaderAndTabs()
            renderActiveTab()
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
                "AT+CNMI=${draft.cnmi.trim()}"
            )
            if (draft.whitelistMode == 0) {
                cmds.add("AT+CWHITELIST=0")
            } else {
                cmds.add("AT+CWHITELIST=${draft.whitelistMode}")
            }
            if (Sim800Emulator.autoSaveNvram) {
                cmds.add("AT&W")
            }
            Sim800Emulator.appendLog("SYS", "Запись всех настроек…")
            cmds.forEach {
                Sim800Emulator.sendCommand(it, syncHostBaudOnIpr = it.startsWith("AT+IPR="))
            }
            syncDraftsFromEmulator()
            val label = if (Sim800Emulator.autoSaveNvram) "Сохранено (AT&W)" else "В ОЗУ"
            val ts = Sim800Emulator.timeNow()
            listOf("ipr", "echo", "verbose", "clip", "s0", "ddet", "wlMode", "cmee", "clvl", "cmic", "vtd", "cmgf", "cscs", "cnmi")
                .forEach { rowMessages[it] = RowMsg("$label · $ts", colorOk()) }
            refreshHeaderAndTabs()
            renderActiveTab()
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
        val connText = if (Sim800Emulator.isConnected) "В сети (эмулятор)" else "Отключён"
        val unsavedText = if (Sim800Emulator.hasUnsavedProfileDiff()) " · не сохранено" else ""
        val volts = String.format("%.2f В", r.voltageMv / 1000.0)
        tvStatus.text = "$connText · ${r.ipr} бод · ${Sim800Emulator.rssiToDbm(r.rssi)} · $volts$unsavedText"

        btnConnect.text = if (Sim800Emulator.isConnected) "Откл." else "Подкл."
        spPort.isEnabled = !Sim800Emulator.isConnected

        val baudIdx = Sim800Emulator.BAUD_RATES.indexOf(Sim800Emulator.hostBaud)
        if (baudIdx >= 0 && spHostBaud.selectedItemPosition != baudIdx) {
            suppressSpinnerCallbacks = true
            spHostBaud.setSelection(baudIdx)
            suppressSpinnerCallbacks = false
        }

        if (Sim800Emulator.isBaudMismatch()) {
            tvBaudWarn.visibility = View.VISIBLE
            tvBaudWarn.text = "Несовпадение скорости: хост ${Sim800Emulator.hostBaud} бод, модем ${r.ipr} бод"
        } else {
            tvBaudWarn.visibility = View.GONE
        }

        tabWhitelist.text = "Список (${r.whitelist.size}/30)"
        tabAmr.text = "AMR (${r.fsFiles.size})"

        styleTabButton(tabCore, activeTab == Tab.CORE)
        styleTabButton(tabWhitelist, activeTab == Tab.WHITELIST)
        styleTabButton(tabAmr, activeTab == Tab.AMR)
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
            Tab.AMR -> renderAmrTab()
            Tab.TERMINAL -> renderTerminalTab()
        }
    }

    // ==================== CORE TAB ====================

    private fun renderCoreTab() {
        val r = Sim800Emulator.getRam()
        val n = Sim800Emulator.getNvram()

        // AT+IPR
        addParamCard(
            key = "ipr",
            title = "Скорость порта UART",
            definition = "Скорость обмена с модемом. Для стабильной работы с ПЛК задают 115200 бод.",
            cmdMeta = "AT+IPR · сохраняется сразу",
            currentText = if (r.ipr == 0) "Автоопределение" else "${r.ipr} бод",
            currentRaw = "AT+IPR=${r.ipr}",
            isRamUnsaved = false,
            readCmd = "AT+IPR?",
            writeCmd = { "AT+IPR=${draft.ipr}" },
            needsAtW = false,
            syncIpr = true,
            inputView = makeSpinner(
                options = Sim800Emulator.BAUD_RATES.map { if (it == 0) "0 — Авто" else "$it бод" },
                selectedIndex = max(0, Sim800Emulator.BAUD_RATES.indexOf(draft.ipr))
            ) { idx -> draft.ipr = Sim800Emulator.BAUD_RATES[idx] }
        )

        // ATE
        addParamCard(
            key = "echo",
            title = "Эхо команд в ответе",
            definition = "Повторять ли отправленную команду перед ответом. Для ПЛК обычно выключено (ATE0).",
            cmdMeta = "ATE · нужно AT&W",
            currentText = if (r.echo) "Включено" else "Выключено",
            currentRaw = if (r.echo) "ATE1" else "ATE0",
            isRamUnsaved = r.echo != n.echo,
            readCmd = "AT&V",
            writeCmd = { if (draft.echo) "ATE1" else "ATE0" },
            needsAtW = true,
            inputView = makeSpinner(
                options = listOf("Выключено (ATE0)", "Включено (ATE1)"),
                selectedIndex = if (draft.echo) 1 else 0
            ) { idx -> draft.echo = idx == 1 }
        )

        // ATV
        addParamCard(
            key = "verbose",
            title = "Формат ответов модема",
            definition = "Текстовые ответы (OK/ERROR) понятнее человеку; числовые (0/4) короче.",
            cmdMeta = "ATV · нужно AT&W",
            currentText = if (r.verbose) "Полные (текст)" else "Короткие (коды)",
            currentRaw = if (r.verbose) "ATV1" else "ATV0",
            isRamUnsaved = r.verbose != n.verbose,
            readCmd = "AT&V",
            writeCmd = { if (draft.verbose) "ATV1" else "ATV0" },
            needsAtW = true,
            inputView = makeSpinner(
                options = listOf("Полные (ATV1)", "Коды (ATV0)"),
                selectedIndex = if (draft.verbose) 0 else 1
            ) { idx -> draft.verbose = idx == 0 }
        )

        // AT+CLIP
        addParamCard(
            key = "clip",
            title = "Определитель номера (АОН)",
            definition = "Выводит номер звонящего (+CLIP) сразу после RING.",
            cmdMeta = "AT+CLIP · нужно AT&W",
            currentText = if (r.clip) "Включён" else "Выключен",
            currentRaw = "AT+CLIP=${if (r.clip) 1 else 0}",
            isRamUnsaved = r.clip != n.clip,
            readCmd = "AT+CLIP?",
            writeCmd = { "AT+CLIP=${if (draft.clip) 1 else 0}" },
            needsAtW = true,
            inputView = makeSpinner(
                options = listOf("Включён (1)", "Выключен (0)"),
                selectedIndex = if (draft.clip) 0 else 1
            ) { idx -> draft.clip = idx == 0 }
        )

        // ATS0
        addParamCard(
            key = "s0",
            title = "Автоответ на звонок",
            definition = "0 — автоответ выключен (трубку поднимает ПЛК командой ATA).",
            cmdMeta = "ATS0 · нужно AT&W",
            currentText = if (r.s0 == 0) "Выключен" else "Через ${r.s0} гуд.",
            currentRaw = "ATS0=${r.s0}",
            isRamUnsaved = r.s0 != n.s0,
            readCmd = "ATS0?",
            writeCmd = { "ATS0=${draft.s0}" },
            needsAtW = true,
            inputView = makeSpinner(
                options = Sim800Emulator.S0_VALUES.map { if (it == 0) "0 — Выключен" else "$it гуд." },
                selectedIndex = max(0, Sim800Emulator.S0_VALUES.indexOf(draft.s0))
            ) { idx -> draft.s0 = Sim800Emulator.S0_VALUES[idx] }
        )

        // AT+DDET
        val ddetOpts = listOf("Вкл — только символ", "Вкл — + длительность", "Выключено (0)")
        val ddetIdx = when {
            !draft.ddetMode -> 2
            draft.ddetReportMode == 1 -> 1
            else -> 0
        }
        addParamCard(
            key = "ddet",
            title = "Распознавание DTMF",
            definition = "Включает декодер тоновых цифр (+DTMF). На части прошивок хранится только в ОЗУ.",
            cmdMeta = "AT+DDET · ОЗУ",
            currentText = when {
                !r.ddetMode -> "Выключено"
                r.ddetReportMode == 1 -> "Вкл (+ длит.)"
                else -> "Вкл (символ)"
            },
            currentRaw = if (!r.ddetMode) "AT+DDET=0" else if (r.ddetReportMode > 0) "AT+DDET=1,0,${r.ddetReportMode}" else "AT+DDET=1",
            isRamUnsaved = r.ddetMode != n.ddetMode,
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

        // AT+CWHITELIST mode
        val wlOpts = listOf("0 — Выключен", "1 — Только звонки", "2 — Только SMS", "3 — Звонки и SMS")
        addParamCard(
            key = "wlMode",
            title = "Режим белого списка",
            definition = "Определяет, кого модем пропускает из 30 слотов вкладки «Список (30)».",
            cmdMeta = "AT+CWHITELIST · сразу",
            currentText = "${wlOpts[r.whitelistMode]} (${r.whitelist.size}/30)",
            currentRaw = "AT+CWHITELIST=${r.whitelistMode}",
            isRamUnsaved = false,
            readCmd = "AT+CWHITELIST?",
            writeCmd = { "AT+CWHITELIST=${draft.whitelistMode}" },
            needsAtW = false,
            inputView = makeSpinner(wlOpts, r.whitelistMode.coerceIn(0, 3)) { idx ->
                draft.whitelistMode = idx
            }
        )

        // AT+CMEE
        val cmeeOpts = listOf("0 — ERROR", "1 — Числовой код", "2 — Текст ошибки")
        addParamCard(
            key = "cmee",
            title = "Подробность ошибок",
            definition = "Удобнее всего режим 2 — понятный текст причины ошибки в терминале.",
            cmdMeta = "AT+CMEE · нужно AT&W",
            currentText = cmeeOpts[r.cmee.coerceIn(0, 2)],
            currentRaw = "AT+CMEE=${r.cmee}",
            isRamUnsaved = r.cmee != n.cmee,
            readCmd = "AT+CMEE?",
            writeCmd = { "AT+CMEE=${draft.cmee}" },
            needsAtW = true,
            inputView = makeSpinner(cmeeOpts, draft.cmee.coerceIn(0, 2)) { idx -> draft.cmee = idx }
        )

        // Audio & SMS parameters
        addParamCard(
            key = "clvl",
            title = "Громкость динамика",
            definition = "Уровень выходного аудиоканала (0–100).",
            cmdMeta = "AT+CLVL · нужно AT&W",
            currentText = "${r.clvl} / 100",
            currentRaw = "AT+CLVL=${r.clvl}",
            isRamUnsaved = r.clvl != n.clvl,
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
            definition = "Чувствительность входа канала 0 (0–15).",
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
            title = "Длительность исходящих DTMF",
            definition = "Длительность тона при отправке AT+VTS (шаг 100 мс).",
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

        addParamCard(
            key = "cmgf",
            title = "Формат SMS",
            definition = "1 — текстовый режим (удобен для отладки), 0 — бинарный PDU.",
            cmdMeta = "AT+CMGF · нужно AT&W",
            currentText = if (r.cmgf == 1) "Text (1)" else "PDU (0)",
            currentRaw = "AT+CMGF=${r.cmgf}",
            isRamUnsaved = r.cmgf != n.cmgf,
            readCmd = "AT+CMGF?",
            writeCmd = { "AT+CMGF=${draft.cmgf}" },
            needsAtW = true,
            inputView = makeSpinner(listOf("Text (1)", "PDU (0)"), if (draft.cmgf == 1) 0 else 1) { idx ->
                draft.cmgf = if (idx == 0) 1 else 0
            }
        )

        // Profile service actions
        val svcCard = makeCard()
        svcCard.addView(makeText("Профиль и перезагрузка", 13.5f, colorTextPrimary(), bold = true))
        val row1 = makeRow(topMarginDp = 8)
        row1.addView(makeSmallButton("AT&W (сохранить)", primary = true, weight = 1f) {
            Sim800Emulator.sendCommand("AT&W")
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        row1.addView(spacerHorizontal(6))
        row1.addView(makeSmallButton("AT&V (профиль)", weight = 1f) {
            Sim800Emulator.sendCommand("AT&V")
            syncDraftsFromEmulator()
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        svcCard.addView(row1)

        val row2 = makeRow(topMarginDp = 6)
        row2.addView(makeSmallButton("AT&F (сброс ОЗУ)", weight = 1f) {
            Sim800Emulator.sendCommand("AT&F")
            syncDraftsFromEmulator()
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        row2.addView(spacerHorizontal(6))
        row2.addView(makeSmallButton("Перезагрузить", danger = true, weight = 1f) {
            Sim800Emulator.sendCommand("AT+CFUN=1,1")
            syncDraftsFromEmulator()
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        svcCard.addView(row2)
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
        val card = makeCard()
        card.addView(makeText(title, 14.5f, colorTextPrimary(), bold = true))
        card.addView(makeText(definition, 12f, colorTextSecondary(), topMarginDp = 2))
        card.addView(makeText(cmdMeta, 11f, colorTextSecondary(), mono = true, topMarginDp = 3))

        val valueLine = makeRow(topMarginDp = 8)
        val lbl = makeText("Значение: ", 12f, colorTextSecondary())
        valueLine.addView(lbl)
        val valView = makeText("$currentText ($currentRaw)", 12.5f, colorTextPrimary(), mono = true, bold = true)
        valueLine.addView(valView)
        card.addView(valueLine)

        if (isRamUnsaved) {
            card.addView(makeText("В ОЗУ — не сохранено в память (нужно AT&W)", 11f, colorWarn(), topMarginDp = 2))
        }

        val newLabel = makeText("Новое значение:", 11.5f, colorTextSecondary(), topMarginDp = 8)
        card.addView(newLabel)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        lp.topMargin = dp(3)
        card.addView(inputView, lp)

        val actions = makeRow(topMarginDp = 8)
        actions.addView(makeSmallButton("Считать", weight = 1f) {
            val res = Sim800Emulator.sendCommand(readCmd)
            if (!res.isError) {
                syncDraftsFromEmulator()
                rowMessages[key] = RowMsg("Считано · ${Sim800Emulator.timeNow()}", colorOk())
            } else {
                rowMessages[key] = RowMsg("Ошибка чтения", colorDanger())
            }
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        actions.addView(spacerHorizontal(6))
        actions.addView(makeSmallButton("Сохранить", primary = true, weight = 1f) {
            val res = Sim800Emulator.sendCommand(writeCmd(), syncHostBaudOnIpr = syncIpr)
            if (!res.isError) {
                if (needsAtW && Sim800Emulator.autoSaveNvram) {
                    Sim800Emulator.sendCommand("AT&W")
                    rowMessages[key] = RowMsg("Сохранено (AT&W) · ${Sim800Emulator.timeNow()}", colorOk())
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
        })
        card.addView(actions)

        rowMessages[key]?.let { msg ->
            card.addView(makeText(msg.text, 11f, msg.color, topMarginDp = 4))
        }

        llContent.addView(card)
    }

    // ==================== WHITELIST 30 SLOTS TAB ====================

    private fun renderWhitelistTab() {
        val r = Sim800Emulator.getRam()
        val used = r.whitelist.size
        val free = 30 - used

        // Header card with summary, filters, and global buttons
        val topCard = makeCard()
        topCard.addView(makeText("Белый список (слоты 1–30)", 14.5f, colorTextPrimary(), bold = true))
        topCard.addView(makeText("Занято: $used из 30 · Свободно: $free · Режим AT+CWHITELIST=${r.whitelistMode}", 12f, colorTextSecondary(), topMarginDp = 3))

        val filterRow = makeRow(topMarginDp = 8)
        filterRow.addView(makeSmallButton("Все 30", primary = wlFilter == WlFilter.ALL, weight = 1f) {
            wlFilter = WlFilter.ALL; renderActiveTab()
        })
        filterRow.addView(spacerHorizontal(4))
        filterRow.addView(makeSmallButton("Занятые ($used)", primary = wlFilter == WlFilter.USED, weight = 1f) {
            wlFilter = WlFilter.USED; renderActiveTab()
        })
        filterRow.addView(spacerHorizontal(4))
        filterRow.addView(makeSmallButton("Свободн. ($free)", primary = wlFilter == WlFilter.EMPTY, weight = 1f) {
            wlFilter = WlFilter.EMPTY; renderActiveTab()
        })
        topCard.addView(filterRow)

        val batchRow = makeRow(topMarginDp = 8)
        batchRow.addView(makeSmallButton("Считать все 30", weight = 1f) {
            val res = Sim800Emulator.sendCommand("AT+CWHITELIST?")
            if (!res.isError) {
                syncDraftsFromEmulator()
                val ts = Sim800Emulator.timeNow()
                for (s in 1..30) rowMessages["wl-$s"] = RowMsg("Считано · $ts", colorOk())
            }
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        batchRow.addView(spacerHorizontal(6))
        batchRow.addView(makeSmallButton("Очистить все", danger = true, weight = 0.85f) {
            if (r.whitelist.isEmpty()) return@makeSmallButton
            AlertDialog.Builder(this)
                .setTitle("Очистить белый список?")
                .setMessage("Будут удалены все занятые слоты ($used шт.).")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить") { _, _ ->
                    val occupied = Sim800Emulator.getRam().whitelist.map { it.index }
                    occupied.forEach { slot ->
                        Sim800Emulator.sendCommand("AT+CWHITELIST=${Sim800Emulator.getRam().whitelistMode},$slot,\"\"")
                        wlDrafts[slot] = ""
                        rowMessages["wl-$slot"] = RowMsg("Удалён", colorOk())
                    }
                    syncDraftsFromEmulator()
                    refreshHeaderAndTabs()
                    renderActiveTab()
                }
                .show()
        })
        topCard.addView(batchRow)

        topCard.addView(makeSmallButton("Записать изменённые", primary = true, topMarginDp = 6) {
            val mode = if (r.whitelistMode == 0) 3 else r.whitelistMode
            var changed = 0
            for (slot in 1..30) {
                val cur = Sim800Emulator.getWhitelistNumber(slot)
                val dr = (wlDrafts[slot] ?: "").trim()
                if (dr != cur) {
                    val cmd = if (dr.isEmpty()) "AT+CWHITELIST=${r.whitelistMode},$slot,\"\"" else "AT+CWHITELIST=$mode,$slot,\"$dr\""
                    Sim800Emulator.sendCommand(cmd)
                    rowMessages["wl-$slot"] = RowMsg(if (dr.isEmpty()) "Очищен" else "Сохранено", colorOk())
                    changed++
                }
            }
            if (changed == 0) {
                Toast.makeText(this, "Нет изменённых слотов", Toast.LENGTH_SHORT).show()
            } else {
                syncDraftsFromEmulator()
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        })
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
            val emptyCard = makeCard()
            emptyCard.addView(makeText("Нет слотов для выбранного фильтра.", 12.5f, colorTextSecondary()))
            llContent.addView(emptyCard)
            return
        }

        slots.forEach { slot ->
            val currentNum = Sim800Emulator.getWhitelistNumber(slot)
            val card = makeCard(padDp = 10, bottomMarginDp = 6)

            val header = makeRow()
            header.addView(makeText("Слот ${slot.toString().padStart(2, '0')}", 13.5f, colorTextPrimary(), bold = true, mono = true, weight = 1f))
            header.addView(
                makeText(
                    currentNum.ifEmpty { "свободно" },
                    12.5f,
                    if (currentNum.isEmpty()) colorTextSecondary() else colorTextPrimary(),
                    mono = currentNum.isNotEmpty()
                )
            )
            card.addView(header)

            val input = makeTextInput(wlDrafts[slot] ?: currentNum, "+7949...") { txt ->
                wlDrafts[slot] = txt
            }
            input.inputType = InputType.TYPE_CLASS_PHONE
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
            lp.topMargin = dp(6)
            card.addView(input, lp)

            val btns = makeRow(topMarginDp = 6)
            btns.addView(makeSmallButton("Считать", weight = 1f) {
                val res = Sim800Emulator.sendCommand("AT+CWHITELIST?")
                if (!res.isError) {
                    val found = Sim800Emulator.getWhitelistNumber(slot)
                    wlDrafts[slot] = found
                    rowMessages["wl-$slot"] = RowMsg(if (found.isNotEmpty()) "Считано" else "Пусто", colorOk())
                }
                refreshHeaderAndTabs()
                renderActiveTab()
            })
            btns.addView(spacerHorizontal(4))
            btns.addView(makeSmallButton("Сохранить", primary = true, weight = 1f) {
                val value = (wlDrafts[slot] ?: "").trim()
                val mode = if (r.whitelistMode == 0) 3 else r.whitelistMode
                val cmd = if (value.isEmpty()) {
                    "AT+CWHITELIST=${r.whitelistMode},$slot,\"\""
                } else {
                    "AT+CWHITELIST=$mode,$slot,\"$value\""
                }
                val res = Sim800Emulator.sendCommand(cmd)
                if (!res.isError) {
                    syncDraftsFromEmulator()
                    rowMessages["wl-$slot"] = RowMsg(if (value.isEmpty()) "Очищен" else "Сохранено", colorOk())
                }
                refreshHeaderAndTabs()
                renderActiveTab()
            })
            btns.addView(spacerHorizontal(4))
            btns.addView(makeSmallButton("Удалить", danger = true, weight = 0.9f) {
                Sim800Emulator.sendCommand("AT+CWHITELIST=${r.whitelistMode},$slot,\"\"")
                wlDrafts[slot] = ""
                rowMessages["wl-$slot"] = RowMsg("Удалён", colorOk())
                refreshHeaderAndTabs()
                renderActiveTab()
            })
            card.addView(btns)

            rowMessages["wl-$slot"]?.let { msg ->
                card.addView(makeText(msg.text, 11f, msg.color, topMarginDp = 3))
            }
            llContent.addView(card)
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
                RowMsg("Заголовок #!AMR не найден. Для SIM800 нужен AMR-NB 8 кГц моно. Размер: ${Sim800Emulator.formatBytesShort(bytes.size)}", colorWarn())
            }
            renderActiveTab()
        }.onFailure {
            amrNotice = RowMsg("Не удалось прочитать файл: ${it.message}", colorDanger())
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

        // Memory card
        val memCard = makeCard()
        memCard.addView(makeText("Память модема (${Sim800Emulator.FS_DIR})", 14.5f, colorTextPrimary(), bold = true))
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = pct
        }
        val barLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10))
        barLp.topMargin = dp(8)
        memCard.addView(bar, barLp)
        memCard.addView(
            makeText(
                "Свободно: ${Sim800Emulator.formatBytesShort(free)} ($free Б) · Занято: ${Sim800Emulator.formatBytesShort(used)} ($pct%) · Всего: ${Sim800Emulator.formatBytesShort(r.fsTotalBytes)}",
                12f,
                colorTextSecondary(),
                topMarginDp = 6
            )
        )
        val memBtns = makeRow(topMarginDp = 8)
        memBtns.addView(makeSmallButton("Считать память", weight = 1f) {
            Sim800Emulator.sendCommand("AT+FSMEM")
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        memBtns.addView(spacerHorizontal(6))
        memBtns.addView(makeSmallButton("Обновить список", weight = 1f) {
            Sim800Emulator.sendCommand("AT+FSLS=${Sim800Emulator.FS_DIR}")
            refreshHeaderAndTabs()
            renderActiveTab()
        })
        memCard.addView(memBtns)
        llContent.addView(memCard)

        // Upload card
        val upCard = makeCard()
        upCard.addView(makeText("Загрузка AMR-файла", 14f, colorTextPrimary(), bold = true))
        upCard.addView(makeText("Формат для SIM800: AMR-NB (8 кГц, моно).", 11.5f, colorTextSecondary(), topMarginDp = 2))

        val nameInput = makeTextInput(pickedAmrName, "например: gate_open.amr") { txt ->
            pickedAmrName = txt
        }
        val nameLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        nameLp.topMargin = dp(8)
        upCard.addView(nameInput, nameLp)

        val upBtns = makeRow(topMarginDp = 8)
        upBtns.addView(makeSmallButton("Выбрать .amr", weight = 1f) {
            amrPicker.launch(arrayOf("audio/amr", "application/octet-stream", "*/*"))
        })
        upBtns.addView(spacerHorizontal(6))
        upBtns.addView(makeSmallButton("Загрузить в модем", primary = true, weight = 1f) {
            val bytes = pickedAmrBytes
            if (bytes == null) {
                amrNotice = RowMsg("Сначала выберите .amr файл с телефона.", colorDanger())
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

        amrNotice?.let { notice ->
            upCard.addView(makeText(notice.text, 11.5f, notice.color, topMarginDp = 6))
        }
        llContent.addView(upCard)

        // File list
        if (r.fsFiles.isEmpty()) {
            val emptyCard = makeCard()
            emptyCard.addView(makeText("В памяти модема нет файлов.", 12.5f, colorTextSecondary()))
            llContent.addView(emptyCard)
        } else {
            r.fsFiles.toList().forEach { file ->
                val isPlaying = r.playingFile == file.name
                val card = makeCard(padDp = 11, bottomMarginDp = 6)
                card.addView(makeText(file.name, 14f, colorTextPrimary(), bold = true, mono = true))
                val hdr = if (file.validHeader) "#!AMR OK" else "без #!AMR"
                card.addView(
                    makeText(
                        "${file.path} · ${Sim800Emulator.formatBytesShort(file.sizeBytes)} (${file.sizeBytes} Б) · $hdr",
                        11f,
                        colorTextSecondary(),
                        topMarginDp = 2
                    )
                )
                val row1 = makeRow(topMarginDp = 8)
                row1.addView(makeSmallButton("Считать", weight = 1f) {
                    val len = min(64, max(24, file.sizeBytes))
                    val res = Sim800Emulator.sendCommand("AT+FSREAD=\"${file.path}\",0,$len,0")
                    if (!res.isError) lastReadPreview = file
                    refreshHeaderAndTabs()
                    renderActiveTab()
                })
                row1.addView(spacerHorizontal(4))
                row1.addView(makeSmallButton("Размер", weight = 0.9f) {
                    Sim800Emulator.sendCommand("AT+FSFLSIZE=\"${file.path}\"")
                    Toast.makeText(this, "${file.name}: ${file.sizeBytes} Б", Toast.LENGTH_SHORT).show()
                })
                row1.addView(spacerHorizontal(4))
                row1.addView(makeSmallButton(if (isPlaying) "Стоп" else "Играть", primary = isPlaying, weight = 0.9f) {
                    if (isPlaying) Sim800Emulator.sendCommand("AT+CPAMR")
                    else Sim800Emulator.sendCommand("AT+CPAMR=\"${file.path}\",0")
                    refreshHeaderAndTabs()
                    renderActiveTab()
                })
                row1.addView(spacerHorizontal(4))
                row1.addView(makeSmallButton("Удалить", danger = true, weight = 0.9f) {
                    Sim800Emulator.sendCommand("AT+FSDEL=\"${file.path}\"")
                    if (lastReadPreview?.name == file.name) lastReadPreview = null
                    amrNotice = RowMsg("Удалён ${file.name}. Свободно: ${Sim800Emulator.formatBytesShort(Sim800Emulator.getFsFreeBytes())}", colorOk())
                    refreshHeaderAndTabs()
                    renderActiveTab()
                })
                card.addView(row1)
                llContent.addView(card)
            }
        }

        lastReadPreview?.let { preview ->
            val pCard = makeCard()
            pCard.addView(makeText("Прочитано: ${preview.path}", 12.5f, colorTextPrimary(), bold = true, mono = true))
            val hexView = makeText(preview.previewHex.ifEmpty { "— файл пустой —" }, 11f, colorTextPrimary(), mono = true, topMarginDp = 6)
            hexView.setBackgroundColor(colorBgDark())
            hexView.setPadding(dp(8), dp(8), dp(8), dp(8))
            hexView.setTextIsSelectable(true)
            pCard.addView(hexView)
            llContent.addView(pCard)
        }
    }

    // ==================== TERMINAL TAB ====================

    private fun renderTerminalTab() {
        val termCard = makeCard()
        val hdr = makeRow()
        hdr.addView(makeText("Журнал UART (TX/RX)", 14f, colorTextPrimary(), bold = true, weight = 1f))
        hdr.addView(makeSmallButton("Очистить", weight = 0f) {
            Sim800Emulator.clearLogs()
            renderActiveTab()
        })
        termCard.addView(hdr)

        val logText = Sim800Emulator.getLogs().joinToString("\n") { line ->
            val notePart = if (!line.note.isNullOrBlank()) "  (${line.note})" else ""
            "${line.timestamp} ${line.direction} ${line.text}$notePart"
        }.ifEmpty { "Журнал пуст." }

        val logView = makeText(logText, 11f, Color.parseColor("#CBD5E1"), mono = true, topMarginDp = 8)
        logView.setBackgroundColor(colorBgDark())
        logView.setPadding(dp(8), dp(8), dp(8), dp(8))
        logView.setTextIsSelectable(true)
        termCard.addView(logView)

        val input = makeTextInput("", "AT+CSQ, AT+DDET=1, AT+FSMEM…") {}
        input.typeface = Typeface.MONOSPACE
        val inputLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        inputLp.topMargin = dp(8)
        termCard.addView(input, inputLp)

        val sendBtn = makeSmallButton("Отправить AT-команду", primary = true, topMarginDp = 6) {
            val cmd = input.text.toString().trim()
            if (cmd.isNotEmpty()) {
                Sim800Emulator.sendCommand(cmd)
                syncDraftsFromEmulator()
                refreshHeaderAndTabs()
                renderActiveTab()
            }
        }
        termCard.addView(sendBtn)

        val q1 = makeRow(topMarginDp = 8)
        listOf("AT", "AT+CSQ", "AT+CBC", "AT+FSMEM").forEachIndexed { idx, cmd ->
            if (idx > 0) q1.addView(spacerHorizontal(4))
            q1.addView(makeSmallButton(cmd, weight = 1f) {
                Sim800Emulator.sendCommand(cmd)
                refreshHeaderAndTabs()
                renderActiveTab()
            })
        }
        termCard.addView(q1)

        val q2 = makeRow(topMarginDp = 4)
        listOf("AT+CREG?", "AT&V", "AT&W").forEachIndexed { idx, cmd ->
            if (idx > 0) q2.addView(spacerHorizontal(4))
            q2.addView(makeSmallButton(cmd, weight = 1f) {
                Sim800Emulator.sendCommand(cmd)
                syncDraftsFromEmulator()
                refreshHeaderAndTabs()
                renderActiveTab()
            })
        }
        termCard.addView(q2)
        llContent.addView(termCard)

        // Call & DTMF simulation card
        val simCard = makeCard()
        simCard.addView(makeText("Проверка звонка и DTMF (эмуляция)", 13.5f, colorTextPrimary(), bold = true))
        val s1 = makeRow(topMarginDp = 8)
        s1.addView(makeSmallButton("Звонок (свой)", weight = 1f) {
            Sim800Emulator.simulateIncomingCall(allowed = true); renderActiveTab()
        })
        s1.addView(spacerHorizontal(6))
        s1.addView(makeSmallButton("Звонок (чужой)", weight = 1f) {
            Sim800Emulator.simulateIncomingCall(allowed = false); renderActiveTab()
        })
        simCard.addView(s1)

        val s2 = makeRow(topMarginDp = 6)
        s2.addView(makeSmallButton("ATA", weight = 1f) {
            Sim800Emulator.sendCommand("ATA"); renderActiveTab()
        })
        s2.addView(spacerHorizontal(4))
        s2.addView(makeSmallButton("DTMF 5", primary = true, weight = 1f) {
            Sim800Emulator.simulateDtmf("5"); renderActiveTab()
        })
        s2.addView(spacerHorizontal(4))
        s2.addView(makeSmallButton("ATH", weight = 1f) {
            Sim800Emulator.sendCommand("ATH"); renderActiveTab()
        })
        simCard.addView(s2)
        llContent.addView(simCard)

        // Ready config script card
        val scriptCard = makeCard()
        val script = Sim800Emulator.buildConfigScript()
        val sHdr = makeRow()
        sHdr.addView(makeText("Готовый скрипт AT", 13.5f, colorTextPrimary(), bold = true, weight = 1f))
        sHdr.addView(makeSmallButton("Копировать", weight = 0f) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SIM800 AT Script", script))
            Toast.makeText(this, "Скрипт скопирован", Toast.LENGTH_SHORT).show()
        })
        scriptCard.addView(sHdr)

        val pre = makeText(script, 11f, colorTextPrimary(), mono = true, topMarginDp = 6)
        pre.setBackgroundColor(colorBgDark())
        pre.setPadding(dp(8), dp(8), dp(8), dp(8))
        pre.setTextIsSelectable(true)
        scriptCard.addView(pre)
        llContent.addView(scriptCard)
    }

    // ==================== UI HELPERS ====================

    private fun makeCard(padDp: Int = 12, bottomMarginDp: Int = 10): LinearLayout {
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
        weight: Float = 0f
    ): TextView {
        return TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (mono) typeface = Typeface.MONOSPACE
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = if (weight > 0f) {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
            } else {
                LinearLayout.LayoutParams(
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isSingleLine = true
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    onChanged(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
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
        onClick: () -> Unit
    ): MaterialButton {
        val styleAttr = if (primary || danger) 0 else com.google.android.material.R.attr.materialButtonOutlinedStyle
        val btn = if (styleAttr != 0) MaterialButton(this, null, styleAttr) else MaterialButton(this)
        return btn.apply {
            text = label
            isAllCaps = false
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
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
                weight > 0f -> LinearLayout.LayoutParams(0, dp(38), weight)
                else -> LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(38)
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
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                tv.setPadding(dp(8), dp(4), dp(8), dp(4))
                return tv
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getDropDownView(position, convertView, parent) as TextView
                tv.setBackgroundColor(colorElevated())
                tv.setTextColor(colorTextPrimary())
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                tv.setPadding(dp(12), dp(10), dp(12), dp(10))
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
