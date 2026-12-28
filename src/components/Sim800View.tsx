import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  FileAudio,
  HardDrive,
  PhoneIncoming,
  PhoneOff,
  Play,
  Plug,
  RotateCcw,
  Save,
  Search,
  Send,
  Square,
  Trash2,
  Unplug,
  Upload,
} from 'lucide-react';
import {
  BAUD_RATES,
  CATEGORY_LABELS,
  SIM800_COMMANDS,
  SIM800_FS_DIR,
  buildApplySequence,
  buildConfigScript,
  bytesToHexPreview,
  cloneModemState,
  createInitialModemState,
  executeAtCommand,
  formatBytes,
  formatBytesShort,
  formatTimeNow,
  getFsFreeBytes,
  getFsUsedBytes,
  hasAmrHeader,
  normalizeAmrPath,
  rssiToDbm,
  type AmrFileEntry,
  type Sim800Category,
  type Sim800State,
  type UartLogLine,
} from '../data/sim800Data';

type ConfigSubTab = 'core' | 'whitelist' | 'amr' | 'audio' | 'reference';
type WhitelistFilter = 'all' | 'used' | 'empty';

const WHITELIST_SLOTS = Array.from({ length: 30 }, (_, i) => i + 1);

type ParamKey =
  | 'ipr'
  | 'echo'
  | 'verbose'
  | 'clip'
  | 's0'
  | 'ddet'
  | 'whitelistMode'
  | 'cmee'
  | 'clvl'
  | 'cmic'
  | 'chfa'
  | 'cmut'
  | 'vtd'
  | 'cmgf'
  | 'cscs'
  | 'cnmi';

interface DraftValues {
  ipr: number;
  echo: boolean;
  verbose: boolean;
  clip: boolean;
  s0: number;
  ddetMode: boolean;
  ddetReportMode: 0 | 1;
  whitelistMode: 0 | 1 | 2 | 3;
  cmee: 0 | 1 | 2;
  clvl: number;
  cmic: number;
  chfa: 0 | 1;
  cmut: boolean;
  vtd: number;
  cmgf: 0 | 1;
  cscs: 'GSM' | 'UCS2' | 'IRA';
  cnmi: string;
}

interface RowFeedback {
  kind: 'read' | 'saved' | 'ram' | 'error';
  text: string;
}

interface ParamRowDef {
  key: ParamKey;
  title: string;
  definition: string;
  commandLabel: string;
  memoryLabel: string;
  needsAtW: boolean;
  currentText: string;
  currentRaw: string;
  isDirtyDraft: boolean;
  isRamUnsaved: boolean;
  readCommand: string;
  buildWriteCommand: () => string;
  renderInput: () => React.ReactNode;
}

const PORTS = ['USB-TTL CH340', '/dev/ttyUSB0', 'COM3', 'Bluetooth SPP'] as const;

const WHITELIST_MODE_LABELS: Record<0 | 1 | 2 | 3, string> = {
  0: 'Выключен',
  1: 'Только звонки',
  2: 'Только SMS',
  3: 'Звонки и SMS',
};

const CMEE_LABELS: Record<0 | 1 | 2, string> = {
  0: 'Простые (ERROR)',
  1: 'Числовой код',
  2: 'Подробный текст',
};

function makeLogId(): string {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

function stateToDraft(s: Sim800State): DraftValues {
  return {
    ipr: s.ipr,
    echo: s.echo,
    verbose: s.verbose,
    clip: s.clip,
    s0: s.s0,
    ddetMode: s.ddetMode,
    ddetReportMode: s.ddetReportMode,
    whitelistMode: s.whitelistMode,
    cmee: s.cmee,
    clvl: s.clvl,
    cmic: s.cmic,
    chfa: s.chfa,
    cmut: s.cmut,
    vtd: s.vtd,
    cmgf: s.cmgf,
    cscs: s.cscs,
    cnmi: s.cnmi,
  };
}

function hasUnsavedProfileDiff(ram: Sim800State, nvram: Sim800State): boolean {
  return (
    ram.echo !== nvram.echo ||
    ram.verbose !== nvram.verbose ||
    ram.cmee !== nvram.cmee ||
    ram.flowControl !== nvram.flowControl ||
    ram.clip !== nvram.clip ||
    ram.clir !== nvram.clir ||
    ram.s0 !== nvram.s0 ||
    ram.ddetMode !== nvram.ddetMode ||
    ram.ddetInterval !== nvram.ddetInterval ||
    ram.ddetReportMode !== nvram.ddetReportMode ||
    ram.vtd !== nvram.vtd ||
    ram.colp !== nvram.colp ||
    ram.clvl !== nvram.clvl ||
    ram.cmgf !== nvram.cmgf ||
    ram.cscs !== nvram.cscs ||
    ram.cnmi !== nvram.cnmi ||
    ram.cmut !== nvram.cmut
  );
}

export function Sim800View() {
  const [selectedPort, setSelectedPort] = useState<string>(PORTS[0]);
  const [hostBaud, setHostBaud] = useState<number>(115200);
  const [isConnected, setIsConnected] = useState<boolean>(true);
  const [autoSaveNvram, setAutoSaveNvram] = useState<boolean>(true);
  const [showCrlf, setShowCrlf] = useState<boolean>(false);

  // Live modem RAM state vs saved NVRAM snapshot
  const [modem, setModem] = useState<Sim800State>(() => createInitialModemState());
  const [nvram, setNvram] = useState<Sim800State>(() => createInitialModemState());
  const [draft, setDraft] = useState<DraftValues>(() => stateToDraft(createInitialModemState()));
  const [whitelistDrafts, setWhitelistDrafts] = useState<Record<number, string>>({
    1: '+79494407404',
  });
  const [rowFeedback, setRowFeedback] = useState<Record<string, RowFeedback>>({});

  const modemRef = useRef<Sim800State>(modem);
  const nvramRef = useRef<Sim800State>(nvram);

  const [subTab, setSubTab] = useState<ConfigSubTab>('core');
  const [isBatchRunning, setIsBatchRunning] = useState<boolean>(false);

  // Whitelist 30-slot filter & inline confirm
  const [whitelistFilter, setWhitelistFilter] = useState<WhitelistFilter>('all');
  const [confirmClearAllWl, setConfirmClearAllWl] = useState<boolean>(false);

  // AMR files upload & read preview
  const [selectedAmrFile, setSelectedAmrFile] = useState<{
    bytes: Uint8Array;
    originalName: string;
    sizeBytes: number;
    validHeader: boolean;
    previewHex: string;
  } | null>(null);
  const [amrTargetName, setAmrTargetName] = useState<string>('');
  const [amrNotice, setAmrNotice] = useState<{ kind: 'ok' | 'error' | 'warn'; text: string } | null>(
    null
  );
  const [readAmrPreview, setReadAmrPreview] = useState<AmrFileEntry | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // AT Reference filter
  const [refCategory, setRefCategory] = useState<Sim800Category | 'all'>('all');
  const [refQuery, setRefQuery] = useState<string>('');

  // Console & manual AT input
  const [logs, setLogs] = useState<UartLogLine[]>(() => [
    {
      id: makeLogId(),
      timestamp: formatTimeNow(),
      direction: 'event',
      text: 'Эмулятор SIM800 готов. Загружены ваши настройки (115200, ATE0, ATV1, CLIP=1, S0=0, DDET=1, CWHITELIST=3).',
    },
  ]);
  const [commandInput, setCommandInput] = useState<string>('');
  const [history, setHistory] = useState<string[]>([]);
  const [historyIdx, setHistoryIdx] = useState<number>(-1);
  const [copiedScript, setCopiedScript] = useState<boolean>(false);

  const consoleEndRef = useRef<HTMLDivElement | null>(null);
  const timersRef = useRef<number[]>([]);

  useEffect(() => {
    modemRef.current = modem;
  }, [modem]);

  useEffect(() => {
    nvramRef.current = nvram;
  }, [nvram]);

  useEffect(() => {
    consoleEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [logs]);

  useEffect(() => {
    return () => {
      timersRef.current.forEach((id) => window.clearTimeout(id));
      timersRef.current = [];
    };
  }, []);

  const isDirtyNvram = useMemo(() => hasUnsavedProfileDiff(modem, nvram), [modem, nvram]);
  const baudMismatch = isConnected && modem.ipr !== 0 && hostBaud !== 0 && hostBaud !== modem.ipr;
  const configScript = useMemo(() => buildConfigScript(modem), [modem]);

  const setFeedback = (key: string, feedback: RowFeedback) => {
    setRowFeedback((prev) => ({ ...prev, [key]: feedback }));
  };

  const appendLines = (entries: Omit<UartLogLine, 'id' | 'timestamp'>[]) => {
    const ts = formatTimeNow();
    setLogs((prev) =>
      [
        ...prev,
        ...entries.map((entry) => ({
          ...entry,
          id: makeLogId(),
          timestamp: ts,
        })),
      ].slice(-220)
    );
  };

  const syncDraftsFromState = (s: Sim800State) => {
    setDraft(stateToDraft(s));
    const map: Record<number, string> = {};
    s.whitelist.forEach((entry) => {
      map[entry.index] = entry.number;
    });
    setWhitelistDrafts(map);
  };

  const sendSingleCommand = (
    rawCmd: string,
    options?: { syncHostBaudOnIpr?: boolean; syncDraftsAfter?: boolean }
  ): { ok: boolean; state: Sim800State } => {
    const trimmed = rawCmd.trim();
    if (!trimmed) return { ok: false, state: modemRef.current };

    if (!isConnected) {
      appendLines([{ direction: 'error', text: 'Порт закрыт — нажмите «Подключить»' }]);
      return { ok: false, state: modemRef.current };
    }

    const currentModem = modemRef.current;
    const currentNvram = nvramRef.current;

    if (
      currentModem.ipr !== 0 &&
      hostBaud !== 0 &&
      hostBaud !== currentModem.ipr &&
      !options?.syncHostBaudOnIpr
    ) {
      appendLines([
        { direction: 'tx', text: trimmed },
        {
          direction: 'error',
          text: 'x@ (ошибка скорости UART)',
          note: `Хост: ${hostBaud} бод, модем: ${currentModem.ipr} бод`,
        },
      ]);
      return { ok: false, state: currentModem };
    }

    const res = executeAtCommand(trimmed, currentModem, currentNvram);
    modemRef.current = res.nextState;
    nvramRef.current = res.nextNvram;
    setModem(res.nextState);
    setNvram(res.nextNvram);

    const outEntries: Omit<UartLogLine, 'id' | 'timestamp'>[] = [
      { direction: 'tx', text: trimmed },
    ];

    if (currentModem.echo) {
      outEntries.push({
        direction: 'rx',
        text: trimmed,
        note: 'эхо (ATE1)',
      });
    }

    res.responses.forEach((line, idx) => {
      outEntries.push({
        direction: res.isError ? 'error' : 'rx',
        text: line,
        note: idx === res.responses.length - 1 ? res.note : undefined,
      });
    });

    appendLines(outEntries);

    if (options?.syncHostBaudOnIpr && res.nextState.ipr !== hostBaud && !res.isError) {
      setHostBaud(res.nextState.ipr);
    }

    if (options?.syncDraftsAfter && !res.isError) {
      syncDraftsFromState(res.nextState);
    }

    return { ok: !res.isError, state: res.nextState };
  };

  const handleReadParam = (row: ParamRowDef) => {
    const result = sendSingleCommand(row.readCommand);
    if (!result.ok) {
      setFeedback(row.key, { kind: 'error', text: 'Ошибка чтения' });
      return;
    }

    const s = result.state;
    setDraft((prev) => {
      switch (row.key) {
        case 'ipr':
          return { ...prev, ipr: s.ipr };
        case 'echo':
          return { ...prev, echo: s.echo };
        case 'verbose':
          return { ...prev, verbose: s.verbose };
        case 'clip':
          return { ...prev, clip: s.clip };
        case 's0':
          return { ...prev, s0: s.s0 };
        case 'ddet':
          return { ...prev, ddetMode: s.ddetMode, ddetReportMode: s.ddetReportMode };
        case 'whitelistMode':
          return { ...prev, whitelistMode: s.whitelistMode };
        case 'cmee':
          return { ...prev, cmee: s.cmee };
        case 'clvl':
          return { ...prev, clvl: s.clvl };
        case 'cmic':
          return { ...prev, cmic: s.cmic };
        case 'chfa':
          return { ...prev, chfa: s.chfa };
        case 'cmut':
          return { ...prev, cmut: s.cmut };
        case 'vtd':
          return { ...prev, vtd: s.vtd };
        case 'cmgf':
          return { ...prev, cmgf: s.cmgf };
        case 'cscs':
          return { ...prev, cscs: s.cscs };
        case 'cnmi':
          return { ...prev, cnmi: s.cnmi };
      }
    });

    if (row.key === 'whitelistMode') {
      const map: Record<number, string> = {};
      s.whitelist.forEach((entry) => {
        map[entry.index] = entry.number;
      });
      setWhitelistDrafts(map);
    }

    setFeedback(row.key, { kind: 'read', text: `Считано · ${formatTimeNow()}` });
  };

  const handleSaveParam = (row: ParamRowDef) => {
    const cmd = row.buildWriteCommand();
    const res = sendSingleCommand(cmd, { syncHostBaudOnIpr: row.key === 'ipr' });
    if (!res.ok) {
      setFeedback(row.key, { kind: 'error', text: 'Ошибка записи' });
      return;
    }

    if (row.needsAtW && autoSaveNvram) {
      const saveRes = sendSingleCommand('AT&W');
      if (saveRes.ok) {
        setFeedback(row.key, { kind: 'saved', text: `Сохранено (AT&W) · ${formatTimeNow()}` });
      } else {
        setFeedback(row.key, { kind: 'error', text: 'Не удалось выполнить AT&W' });
      }
    } else if (row.needsAtW) {
      setFeedback(row.key, { kind: 'ram', text: 'Записано в ОЗУ (нужно AT&W)' });
    } else {
      setFeedback(row.key, {
        kind: 'saved',
        text: `${row.memoryLabel === 'ОЗУ' ? 'Применено (ОЗУ)' : 'Сохранено'} · ${formatTimeNow()}`,
      });
    }
  };

  const runSequence = (
    commands: string[],
    label: string,
    options?: { syncIpr?: boolean; syncDraftsAtEnd?: boolean; feedbackText?: string }
  ) => {
    if (!isConnected) {
      appendLines([{ direction: 'error', text: 'Порт закрыт — нажмите «Подключить»' }]);
      return;
    }
    if (isBatchRunning) return;

    setIsBatchRunning(true);
    appendLines([{ direction: 'event', text: label }]);

    commands.forEach((cmd, idx) => {
      const id = window.setTimeout(() => {
        const res = sendSingleCommand(cmd, {
          syncHostBaudOnIpr: Boolean(options?.syncIpr && cmd.toUpperCase().startsWith('AT+IPR=')),
        });
        if (idx === commands.length - 1) {
          setIsBatchRunning(false);
          if (options?.syncDraftsAtEnd && res.ok) {
            syncDraftsFromState(res.state);
          }
          if (options?.feedbackText) {
            const ts = formatTimeNow();
            const updates: Record<string, RowFeedback> = {};
            const allKeys: ParamKey[] = [
              'ipr',
              'echo',
              'verbose',
              'clip',
              's0',
              'ddet',
              'whitelistMode',
              'cmee',
              'clvl',
              'cmic',
              'chfa',
              'cmut',
              'vtd',
              'cmgf',
              'cscs',
              'cnmi',
            ];
            allKeys.forEach((k) => {
              updates[k] = {
                kind: options.feedbackText!.includes('Считано') ? 'read' : 'saved',
                text: `${options.feedbackText} · ${ts}`,
              };
            });
            setRowFeedback(updates);
          }
        }
      }, idx * 120);
      timersRef.current.push(id);
    });
  };

  const handleReadAll = () => {
    runSequence(
      [
        'AT',
        'ATI',
        'AT+CSQ',
        'AT+CREG?',
        'AT+COPS?',
        'AT+CBC',
        'AT+IPR?',
        'AT+CLIP?',
        'ATS0?',
        'AT+DDET?',
        'AT+CMEE?',
        'AT+CLVL?',
        'AT+CMIC?',
        'AT+CHFA?',
        'AT+CMUT?',
        'AT+VTD?',
        'AT+CMGF?',
        'AT+CSCS?',
        'AT+CNMI?',
        'AT+CWHITELIST?',
        'AT&V',
      ],
      'Считывание всех параметров из SIM800…',
      { syncDraftsAtEnd: true, feedbackText: 'Считано' }
    );
  };

  const handleSaveAll = () => {
    const targetState: Sim800State = {
      ...cloneModemState(modemRef.current),
      ipr: draft.ipr,
      echo: draft.echo,
      verbose: draft.verbose,
      clip: draft.clip,
      s0: draft.s0,
      ddetMode: draft.ddetMode,
      ddetReportMode: draft.ddetReportMode,
      whitelistMode: draft.whitelistMode,
      cmee: draft.cmee,
      clvl: draft.clvl,
      cmic: draft.cmic,
      chfa: draft.chfa,
      cmut: draft.cmut,
      vtd: draft.vtd,
      cmgf: draft.cmgf,
      cscs: draft.cscs,
      cnmi: draft.cnmi,
    };

    const cmds = buildApplySequence(targetState);
    // Add extra settings covered in Audio & SMS tab before final AT&W
    const atwIndex = cmds.lastIndexOf('AT&W');
    const extras = [
      `AT+CHFA=${draft.chfa}`,
      `AT+CMUT=${draft.cmut ? 1 : 0}`,
      `AT+CSCS="${draft.cscs}"`,
      `AT+CNMI=${draft.cnmi}`,
    ];
    if (atwIndex >= 0) {
      cmds.splice(atwIndex, 0, ...extras);
      if (!autoSaveNvram) {
        cmds.pop();
      }
    }

    runSequence(
      cmds,
      autoSaveNvram
        ? 'Запись всех параметров и сохранение в память (AT&W)…'
        : 'Запись всех параметров в ОЗУ модема…',
      {
        syncIpr: true,
        syncDraftsAtEnd: true,
        feedbackText: autoSaveNvram ? 'Сохранено (AT&W)' : 'В ОЗУ',
      }
    );
  };

  const handleManualSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = commandInput.trim();
    if (!trimmed) return;
    const res = sendSingleCommand(trimmed);
    if (res.ok) {
      syncDraftsFromState(res.state);
    }
    setHistory((prev) => [trimmed, ...prev.filter((item) => item !== trimmed)].slice(0, 30));
    setHistoryIdx(-1);
    setCommandInput('');
  };

  const handleInputKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      if (history.length === 0) return;
      const nextIdx = Math.min(history.length - 1, historyIdx + 1);
      setHistoryIdx(nextIdx);
      setCommandInput(history[nextIdx]);
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      if (historyIdx <= 0) {
        setHistoryIdx(-1);
        setCommandInput('');
      } else {
        const nextIdx = historyIdx - 1;
        setHistoryIdx(nextIdx);
        setCommandInput(history[nextIdx]);
      }
    }
  };

  const handleCopyScript = async () => {
    try {
      await navigator.clipboard.writeText(configScript);
      setCopiedScript(true);
      window.setTimeout(() => setCopiedScript(false), 1800);
    } catch {
      appendLines([{ direction: 'error', text: 'Не удалось скопировать в буфер обмена' }]);
    }
  };

  const handleToggleConnection = () => {
    if (isConnected) {
      timersRef.current.forEach((id) => window.clearTimeout(id));
      timersRef.current = [];
      setIsBatchRunning(false);
      setIsConnected(false);
      appendLines([{ direction: 'event', text: `Порт ${selectedPort} отключён` }]);
    } else {
      setIsConnected(true);
      appendLines([
        {
          direction: 'event',
          text: `Подключено к ${selectedPort} (${hostBaud === 0 ? 'авто' : hostBaud} бод, 8N1)`,
        },
      ]);
    }
  };

  const handleReadWhitelistSlot = (idx: number) => {
    const res = sendSingleCommand('AT+CWHITELIST?');
    if (res.ok) {
      const found = res.state.whitelist.find((e) => e.index === idx);
      setWhitelistDrafts((prev) => ({ ...prev, [idx]: found?.number ?? '' }));
      setFeedback(`wl-${idx}`, {
        kind: 'read',
        text: found ? `Считано · ${formatTimeNow()}` : `Пусто · ${formatTimeNow()}`,
      });
    } else {
      setFeedback(`wl-${idx}`, { kind: 'error', text: 'Ошибка чтения' });
    }
  };

  const handleReadAllWhitelist = () => {
    const res = sendSingleCommand('AT+CWHITELIST?', { syncDraftsAfter: true });
    if (res.ok) {
      const ts = formatTimeNow();
      setRowFeedback((prev) => {
        const next = { ...prev };
        WHITELIST_SLOTS.forEach((slot) => {
          next[`wl-${slot}`] = { kind: 'read', text: `Считано · ${ts}` };
        });
        return next;
      });
    }
  };

  const handleSaveWhitelistSlot = (idx: number) => {
    const value = (whitelistDrafts[idx] ?? '').trim();
    const modeToUse = modem.whitelistMode === 0 ? 3 : modem.whitelistMode;
    if (!value) {
      // Empty value deletes slot
      const res = sendSingleCommand(`AT+CWHITELIST=${modem.whitelistMode},${idx},""`);
      if (res.ok) {
        syncDraftsFromState(res.state);
        setFeedback(`wl-${idx}`, { kind: 'saved', text: `Очищен · ${formatTimeNow()}` });
      } else {
        setFeedback(`wl-${idx}`, { kind: 'error', text: 'Ошибка очистки' });
      }
      return;
    }
    const res = sendSingleCommand(`AT+CWHITELIST=${modeToUse},${idx},"${value}"`);
    if (res.ok) {
      syncDraftsFromState(res.state);
      setFeedback(`wl-${idx}`, { kind: 'saved', text: `Сохранено · ${formatTimeNow()}` });
    } else {
      setFeedback(`wl-${idx}`, { kind: 'error', text: 'Ошибка записи' });
    }
  };

  const handleSaveChangedWhitelist = () => {
    const modeToUse = modem.whitelistMode === 0 ? 3 : modem.whitelistMode;
    const cmds: string[] = [];
    const changedSlots: number[] = [];

    WHITELIST_SLOTS.forEach((slot) => {
      const currentNum = modem.whitelist.find((e) => e.index === slot)?.number ?? '';
      const draftNum = (whitelistDrafts[slot] ?? '').trim();
      if (draftNum !== currentNum) {
        changedSlots.push(slot);
        cmds.push(
          draftNum
            ? `AT+CWHITELIST=${modeToUse},${slot},"${draftNum}"`
            : `AT+CWHITELIST=${modem.whitelistMode},${slot},""`
        );
      }
    });

    if (cmds.length === 0) {
      appendLines([{ direction: 'event', text: 'Изменённых слотов белого списка нет' }]);
      return;
    }

    runSequence(
      cmds,
      `Запись изменённых слотов белого списка (${changedSlots.length} шт.)…`,
      { syncDraftsAtEnd: true }
    );
    const ts = formatTimeNow();
    setRowFeedback((prev) => {
      const next = { ...prev };
      changedSlots.forEach((slot) => {
        next[`wl-${slot}`] = { kind: 'saved', text: `Сохранено · ${ts}` };
      });
      return next;
    });
  };

  const handleDeleteWhitelistSlot = (idx: number) => {
    const res = sendSingleCommand(`AT+CWHITELIST=${modem.whitelistMode},${idx},""`);
    if (res.ok) {
      syncDraftsFromState(res.state);
      setWhitelistDrafts((prev) => ({ ...prev, [idx]: '' }));
      setFeedback(`wl-${idx}`, { kind: 'saved', text: `Удалён · ${formatTimeNow()}` });
    }
  };

  const handleClearAllWhitelist = () => {
    const occupied = modem.whitelist.map((e) => e.index);
    if (occupied.length === 0) {
      setConfirmClearAllWl(false);
      return;
    }
    const cmds = occupied.map((slot) => `AT+CWHITELIST=${modem.whitelistMode},${slot},""`);
    setConfirmClearAllWl(false);
    runSequence(cmds, `Очистка всех занятых слотов белого списка (${occupied.length} шт.)…`, {
      syncDraftsAtEnd: true,
    });
    const ts = formatTimeNow();
    setRowFeedback((prev) => {
      const next = { ...prev };
      occupied.forEach((slot) => {
        next[`wl-${slot}`] = { kind: 'saved', text: `Удалён · ${ts}` };
      });
      return next;
    });
  };

  // AMR file handlers
  const handleSelectAmrFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const buf = await file.arrayBuffer();
      const bytes = new Uint8Array(buf);
      const validHeader = hasAmrHeader(bytes);
      setSelectedAmrFile({
        bytes,
        originalName: file.name,
        sizeBytes: bytes.length,
        validHeader,
        previewHex: bytesToHexPreview(bytes),
      });
      setAmrTargetName(normalizeAmrPath(file.name).name);
      setAmrNotice(
        validHeader
          ? {
              kind: 'ok',
              text: `Файл готов к загрузке (${formatBytes(bytes.length)}, заголовок #!AMR найден).`,
            }
          : {
              kind: 'warn',
              text: `Заголовок #!AMR не найден. Для SIM800 нужен AMR-NB (8 кГц, моно). Размер: ${formatBytes(bytes.length)}.`,
            }
      );
    } catch {
      setAmrNotice({ kind: 'error', text: 'Не удалось прочитать выбранный файл.' });
    }
  };

  const handleUploadAmr = (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedAmrFile) {
      setAmrNotice({ kind: 'error', text: 'Сначала выберите .amr файл с компьютера.' });
      return;
    }
    if (!isConnected) {
      setAmrNotice({ kind: 'error', text: 'Порт отключён — нажмите «Подключить».' });
      return;
    }

    const target = normalizeAmrPath(amrTargetName || selectedAmrFile.originalName);
    const otherUsed = getFsUsedBytes(
      modemRef.current.fsFiles.filter((f) => f.name.toLowerCase() !== target.name.toLowerCase())
    );
    const availableForTarget = Math.max(0, modemRef.current.fsTotalBytes - otherUsed);

    if (selectedAmrFile.sizeBytes > availableForTarget) {
      setAmrNotice({
        kind: 'error',
        text: `Недостаточно места: файл ${formatBytesShort(selectedAmrFile.sizeBytes)}, доступно ${formatBytesShort(availableForTarget)}.`,
      });
      appendLines([
        {
          direction: 'error',
          text: `AT+FSWRITE="${target.path}" отклонён: недостаточно места во флэш-памяти`,
        },
      ]);
      return;
    }

    const createRes = sendSingleCommand(`AT+FSCREATE="${target.path}"`);
    if (!createRes.ok) {
      setAmrNotice({ kind: 'error', text: 'Ошибка создания файла в модеме.' });
      return;
    }
    const writeRes = sendSingleCommand(
      `AT+FSWRITE="${target.path}",0,${selectedAmrFile.sizeBytes},10`
    );
    if (!writeRes.ok) {
      setAmrNotice({ kind: 'error', text: 'Ошибка записи файла в модем.' });
      return;
    }

    // Store real uploaded bytes, header status, and preview inside emulator flash
    const entry: AmrFileEntry = {
      name: target.name,
      path: target.path,
      sizeBytes: selectedAmrFile.sizeBytes,
      validHeader: selectedAmrFile.validHeader,
      previewHex: selectedAmrFile.previewHex,
      rawBytes: selectedAmrFile.bytes,
      updatedAt: formatTimeNow(),
    };
    const nextState = cloneModemState(modemRef.current);
    nextState.fsFiles = [
      ...nextState.fsFiles.filter((f) => f.name.toLowerCase() !== target.name.toLowerCase()),
      entry,
    ];
    const nextNvram = cloneModemState(nvramRef.current);
    nextNvram.fsFiles = nextState.fsFiles.map((f) => ({ ...f }));
    modemRef.current = nextState;
    nvramRef.current = nextNvram;
    setModem(nextState);
    setNvram(nextNvram);

    setReadAmrPreview(entry);
    setAmrNotice({
      kind: 'ok',
      text: `Загружено: ${target.name} (${formatBytesShort(entry.sizeBytes)}). Свободно: ${formatBytesShort(getFsFreeBytes(nextState))}.`,
    });
    setSelectedAmrFile(null);
    setAmrTargetName('');
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const handleReadAmrFile = (file: AmrFileEntry) => {
    const readLen = Math.min(64, Math.max(24, file.sizeBytes));
    const res = sendSingleCommand(`AT+FSREAD="${file.path}",0,${readLen},0`);
    if (res.ok) {
      setReadAmrPreview(file);
      setFeedback(`amr-${file.name}`, { kind: 'read', text: `Считано · ${formatTimeNow()}` });
    } else {
      setFeedback(`amr-${file.name}`, { kind: 'error', text: 'Ошибка чтения' });
    }
  };

  const handleCheckAmrSize = (file: AmrFileEntry) => {
    const res = sendSingleCommand(`AT+FSFLSIZE="${file.path}"`);
    if (res.ok) {
      setFeedback(`amr-${file.name}`, {
        kind: 'read',
        text: `${file.sizeBytes} Б · ${formatTimeNow()}`,
      });
    }
  };

  const handleDownloadAmrFile = (file: AmrFileEntry) => {
    if (!file.rawBytes || file.rawBytes.length === 0) {
      setAmrNotice({ kind: 'error', text: 'Нет бинарных данных для скачивания.' });
      return;
    }
    const copy = new Uint8Array(file.rawBytes.byteLength);
    copy.set(file.rawBytes);
    const blob = new Blob([copy], { type: 'audio/amr' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = file.name;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  };

  const handleTogglePlayAmr = (file: AmrFileEntry) => {
    if (modem.playingFile === file.name) {
      sendSingleCommand('AT+CPAMR');
    } else {
      sendSingleCommand(`AT+CPAMR="${file.path}",0`);
    }
  };

  const handleDeleteAmrFile = (file: AmrFileEntry) => {
    const res = sendSingleCommand(`AT+FSDEL="${file.path}"`);
    if (res.ok) {
      if (readAmrPreview?.name === file.name) setReadAmrPreview(null);
      setAmrNotice({
        kind: 'ok',
        text: `Удалён файл ${file.name}. Свободно: ${formatBytesShort(getFsFreeBytes(res.state))}.`,
      });
    }
  };

  const handleSimulateIncomingCall = (allowed: boolean) => {
    if (!isConnected) {
      appendLines([{ direction: 'error', text: 'Порт закрыт — нажмите «Подключить»' }]);
      return;
    }
    const number = allowed ? modem.whitelist[0]?.number || '+79494407404' : '+79005551122';

    const blockedByWhitelist =
      modem.whitelistMode === 1 || modem.whitelistMode === 3
        ? !modem.whitelist.some((entry) => entry.number === number)
        : false;

    if (blockedByWhitelist) {
      appendLines([
        {
          direction: 'event',
          text: `Входящий звонок с ${number} отклонён модемом`,
          note: `фильтр AT+CWHITELIST=${modem.whitelistMode}`,
        },
      ]);
      return;
    }

    const updated = cloneModemState(modemRef.current);
    updated.callerNumber = number;
    updated.inCall = modem.s0 > 0;
    modemRef.current = updated;
    setModem(updated);

    const lines: Omit<UartLogLine, 'id' | 'timestamp'>[] = [
      { direction: 'rx', text: 'RING', note: `входящий с ${number}` },
    ];
    if (modem.clip) {
      lines.push({
        direction: 'rx',
        text: `+CLIP: "${number}",145,"",0,"",0`,
        note: 'АОН включён',
      });
    }
    if (modem.s0 > 0) {
      lines.push({
        direction: 'event',
        text: `Автоответ через ${modem.s0} гуд. (ATS0=${modem.s0}) — линия открыта`,
      });
    } else {
      lines.push({
        direction: 'event',
        text: 'Ожидается команда ATA (ATS0=0 — автоответ выключен)',
      });
    }
    appendLines(lines);
  };

  const handleSimulateDtmf = (digit: string) => {
    if (!isConnected) {
      appendLines([{ direction: 'error', text: 'Порт закрыт — нажмите «Подключить»' }]);
      return;
    }
    if (!modem.inCall) {
      appendLines([
        {
          direction: 'event',
          text: 'Нет активного вызова — сначала нажмите «Звонок из списка» → «ATA»',
        },
      ]);
      return;
    }
    if (!modem.ddetMode) {
      appendLines([
        {
          direction: 'event',
          text: `Тон '${digit}' проигнорирован: декодер выключен (AT+DDET=0)`,
        },
      ]);
      return;
    }
    const text = modem.ddetReportMode === 1 ? `+DTMF: ${digit},1250` : `+DTMF: ${digit}`;
    appendLines([
      {
        direction: 'rx',
        text,
        note: 'получена команда от телефона (1250 мс)',
      },
    ]);
  };

  const filteredCommands = useMemo(() => {
    const q = refQuery.trim().toLowerCase();
    return SIM800_COMMANDS.filter((item) => {
      if (refCategory !== 'all' && item.category !== refCategory) return false;
      if (!q) return true;
      return (
        item.command.toLowerCase().includes(q) ||
        item.example.toLowerCase().includes(q) ||
        item.title.toLowerCase().includes(q) ||
        item.description.toLowerCase().includes(q)
      );
    });
  }, [refCategory, refQuery]);

  const inputClass =
    'w-full rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-2 text-xs text-[#0F172A] focus:border-[#1D4ED8] focus:outline-none focus:ring-2 focus:ring-[#1D4ED8]/15';

  const coreRows: ParamRowDef[] = [
    {
      key: 'ipr',
      title: 'Скорость порта UART',
      definition:
        'Скорость обмена между контроллером (ПЛК) и модемом. Для стабильной связи рекомендуется фиксированная 115200 бод.',
      commandLabel: 'AT+IPR',
      memoryLabel: 'сразу в память',
      needsAtW: false,
      currentText: modem.ipr === 0 ? 'Автоопределение' : `${modem.ipr} бод`,
      currentRaw: `AT+IPR=${modem.ipr}`,
      isDirtyDraft: draft.ipr !== modem.ipr,
      isRamUnsaved: false,
      readCommand: 'AT+IPR?',
      buildWriteCommand: () => `AT+IPR=${draft.ipr}`,
      renderInput: () => (
        <select
          value={draft.ipr}
          onChange={(e) => setDraft((prev) => ({ ...prev, ipr: Number(e.target.value) }))}
          className={`${inputClass} font-mono tabular-nums`}
        >
          {BAUD_RATES.map((rate) => (
            <option key={rate} value={rate}>
              {rate === 0 ? '0 — Авто' : `${rate} бод`}
            </option>
          ))}
        </select>
      ),
    },
    {
      key: 'echo',
      title: 'Эхо команд в ответе',
      definition:
        'Повторяет ли модем отправленную команду перед ответом. Для ПЛК выключают (ATE0), для ручной отладки иногда включают.',
      commandLabel: 'ATE',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.echo ? 'Включено' : 'Выключено',
      currentRaw: modem.echo ? 'ATE1' : 'ATE0',
      isDirtyDraft: draft.echo !== modem.echo,
      isRamUnsaved: modem.echo !== nvram.echo,
      readCommand: 'AT&V',
      buildWriteCommand: () => (draft.echo ? 'ATE1' : 'ATE0'),
      renderInput: () => (
        <select
          value={draft.echo ? '1' : '0'}
          onChange={(e) => setDraft((prev) => ({ ...prev, echo: e.target.value === '1' }))}
          className={inputClass}
        >
          <option value="0">Выключено (ATE0)</option>
          <option value="1">Включено (ATE1)</option>
        </select>
      ),
    },
    {
      key: 'verbose',
      title: 'Формат ответов модема',
      definition:
        'Текстовые ответы (OK, ERROR, RING) легче читать человеку и отлаживать; числовые коды (0, 4, 2) короче.',
      commandLabel: 'ATV',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.verbose ? 'Полные (текст)' : 'Короткие (коды)',
      currentRaw: modem.verbose ? 'ATV1' : 'ATV0',
      isDirtyDraft: draft.verbose !== modem.verbose,
      isRamUnsaved: modem.verbose !== nvram.verbose,
      readCommand: 'AT&V',
      buildWriteCommand: () => (draft.verbose ? 'ATV1' : 'ATV0'),
      renderInput: () => (
        <select
          value={draft.verbose ? '1' : '0'}
          onChange={(e) => setDraft((prev) => ({ ...prev, verbose: e.target.value === '1' }))}
          className={inputClass}
        >
          <option value="1">Полные (ATV1)</option>
          <option value="0">Коды (ATV0)</option>
        </select>
      ),
    },
    {
      key: 'clip',
      title: 'Определитель номера (АОН)',
      definition:
        'Выводит номер звонящего в строке +CLIP сразу после RING. Нужен контроллеру для проверки доступа по номеру.',
      commandLabel: 'AT+CLIP',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.clip ? 'Включён' : 'Выключен',
      currentRaw: `AT+CLIP=${modem.clip ? 1 : 0}`,
      isDirtyDraft: draft.clip !== modem.clip,
      isRamUnsaved: modem.clip !== nvram.clip,
      readCommand: 'AT+CLIP?',
      buildWriteCommand: () => `AT+CLIP=${draft.clip ? 1 : 0}`,
      renderInput: () => (
        <select
          value={draft.clip ? '1' : '0'}
          onChange={(e) => setDraft((prev) => ({ ...prev, clip: e.target.value === '1' }))}
          className={inputClass}
        >
          <option value="1">Включён (1)</option>
          <option value="0">Выключен (0)</option>
        </select>
      ),
    },
    {
      key: 's0',
      title: 'Автоответ на звонок',
      definition:
        'Количество гудков до автоматического поднятия трубки. При 0 трубку поднимает только ПЛК командой ATA.',
      commandLabel: 'ATS0',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.s0 === 0 ? 'Выключен' : `Через ${modem.s0} гуд.`,
      currentRaw: `ATS0=${modem.s0}`,
      isDirtyDraft: draft.s0 !== modem.s0,
      isRamUnsaved: modem.s0 !== nvram.s0,
      readCommand: 'ATS0?',
      buildWriteCommand: () => `ATS0=${draft.s0}`,
      renderInput: () => (
        <select
          value={draft.s0}
          onChange={(e) => setDraft((prev) => ({ ...prev, s0: Number(e.target.value) }))}
          className={`${inputClass} tabular-nums`}
        >
          <option value={0}>0 — Выключен (ATA)</option>
          {[1, 2, 3, 4, 5].map((n) => (
            <option key={n} value={n}>
              {n} {n === 1 ? 'гудок' : n < 5 ? 'гудка' : 'гудков'}
            </option>
          ))}
        </select>
      ),
    },
    {
      key: 'ddet',
      title: 'Распознавание DTMF',
      definition:
        'Включает декодирование нажатых на телефоне цифр во время звонка (+DTMF: <символ>). На части прошивок живёт только в ОЗУ.',
      commandLabel: 'AT+DDET',
      memoryLabel: 'ОЗУ',
      needsAtW: false,
      currentText: modem.ddetMode
        ? modem.ddetReportMode === 1
          ? 'Вкл (+ длительность)'
          : 'Вкл (только символ)'
        : 'Выключено',
      currentRaw: modem.ddetMode
        ? modem.ddetReportMode > 0
          ? `AT+DDET=1,${modem.ddetInterval},${modem.ddetReportMode}`
          : 'AT+DDET=1'
        : 'AT+DDET=0',
      isDirtyDraft:
        draft.ddetMode !== modem.ddetMode || draft.ddetReportMode !== modem.ddetReportMode,
      isRamUnsaved: modem.ddetMode !== nvram.ddetMode,
      readCommand: 'AT+DDET?',
      buildWriteCommand: () =>
        draft.ddetMode
          ? draft.ddetReportMode > 0 || modem.ddetInterval > 0
            ? `AT+DDET=1,${modem.ddetInterval},${draft.ddetReportMode}`
            : 'AT+DDET=1'
          : 'AT+DDET=0',
      renderInput: () => (
        <select
          value={draft.ddetMode ? (draft.ddetReportMode === 1 ? '1-1' : '1-0') : '0'}
          onChange={(e) => {
            const v = e.target.value;
            if (v === '0') setDraft((prev) => ({ ...prev, ddetMode: false }));
            else if (v === '1-1')
              setDraft((prev) => ({ ...prev, ddetMode: true, ddetReportMode: 1 }));
            else setDraft((prev) => ({ ...prev, ddetMode: true, ddetReportMode: 0 }));
          }}
          className={inputClass}
        >
          <option value="1-0">Вкл — только символ</option>
          <option value="1-1">Вкл — символ и длит.</option>
          <option value="0">Выключено (0)</option>
        </select>
      ),
    },
    {
      key: 'whitelistMode',
      title: 'Фильтр белого списка',
      definition:
        'Определяет, кого модем пропускает из списка разрешённых номеров (слоты 1–30 на вкладке «Белый список»).',
      commandLabel: 'AT+CWHITELIST',
      memoryLabel: 'сразу в память',
      needsAtW: false,
      currentText: `${WHITELIST_MODE_LABELS[modem.whitelistMode]} (${modem.whitelist.length} ном.)`,
      currentRaw: `AT+CWHITELIST=${modem.whitelistMode}`,
      isDirtyDraft: draft.whitelistMode !== modem.whitelistMode,
      isRamUnsaved: false,
      readCommand: 'AT+CWHITELIST?',
      buildWriteCommand: () => `AT+CWHITELIST=${draft.whitelistMode}`,
      renderInput: () => (
        <select
          value={draft.whitelistMode}
          onChange={(e) =>
            setDraft((prev) => ({
              ...prev,
              whitelistMode: Number(e.target.value) as 0 | 1 | 2 | 3,
            }))
          }
          className={inputClass}
        >
          <option value={0}>0 — Выключен</option>
          <option value={1}>1 — Только звонки</option>
          <option value={2}>2 — Только SMS</option>
          <option value={3}>3 — Звонки и SMS</option>
        </select>
      ),
    },
    {
      key: 'cmee',
      title: 'Подробность ошибок',
      definition:
        'Указывает, как модем сообщает о проблемах: кратко ERROR, числовым кодом или понятным текстом.',
      commandLabel: 'AT+CMEE',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: CMEE_LABELS[modem.cmee],
      currentRaw: `AT+CMEE=${modem.cmee}`,
      isDirtyDraft: draft.cmee !== modem.cmee,
      isRamUnsaved: modem.cmee !== nvram.cmee,
      readCommand: 'AT+CMEE?',
      buildWriteCommand: () => `AT+CMEE=${draft.cmee}`,
      renderInput: () => (
        <select
          value={draft.cmee}
          onChange={(e) =>
            setDraft((prev) => ({ ...prev, cmee: Number(e.target.value) as 0 | 1 | 2 }))
          }
          className={inputClass}
        >
          <option value={0}>0 — Простые (ERROR)</option>
          <option value={1}>1 — Числовой код</option>
          <option value={2}>2 — Подробный текст</option>
        </select>
      ),
    },
  ];

  const audioRows: ParamRowDef[] = [
    {
      key: 'clvl',
      title: 'Громкость динамика',
      definition:
        'Уровень звука на выходе модема (0–100). Влияет на разборчивость голосового меню и надёжность прохождения тонов.',
      commandLabel: 'AT+CLVL',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: `${modem.clvl} из 100`,
      currentRaw: `AT+CLVL=${modem.clvl}`,
      isDirtyDraft: draft.clvl !== modem.clvl,
      isRamUnsaved: modem.clvl !== nvram.clvl,
      readCommand: 'AT+CLVL?',
      buildWriteCommand: () => `AT+CLVL=${Math.max(0, Math.min(100, Number(draft.clvl) || 0))}`,
      renderInput: () => (
        <input
          type="number"
          min={0}
          max={100}
          value={draft.clvl}
          onChange={(e) => setDraft((prev) => ({ ...prev, clvl: Number(e.target.value) }))}
          className={`${inputClass} font-mono tabular-nums`}
        />
      ),
    },
    {
      key: 'cmic',
      title: 'Усиление микрофона',
      definition:
        'Чувствительность микрофонного входа (0–15). Слишком высокое значение вызывает перегруз и искажения голоса.',
      commandLabel: 'AT+CMIC',
      memoryLabel: 'сразу в память',
      needsAtW: false,
      currentText: `${modem.cmic} из 15`,
      currentRaw: `AT+CMIC=${modem.chfa},${modem.cmic}`,
      isDirtyDraft: draft.cmic !== modem.cmic,
      isRamUnsaved: false,
      readCommand: 'AT+CMIC?',
      buildWriteCommand: () =>
        `AT+CMIC=${draft.chfa},${Math.max(0, Math.min(15, Number(draft.cmic) || 0))}`,
      renderInput: () => (
        <input
          type="number"
          min={0}
          max={15}
          value={draft.cmic}
          onChange={(e) => setDraft((prev) => ({ ...prev, cmic: Number(e.target.value) }))}
          className={`${inputClass} font-mono tabular-nums`}
        />
      ),
    },
    {
      key: 'chfa',
      title: 'Аудиоканал',
      definition:
        'Выбор между основным (0) и вспомогательным (1) аудиоинтерфейсом платы модема.',
      commandLabel: 'AT+CHFA',
      memoryLabel: 'сразу в память',
      needsAtW: false,
      currentText: modem.chfa === 0 ? 'Основной (0)' : 'Вспомогательный (1)',
      currentRaw: `AT+CHFA=${modem.chfa}`,
      isDirtyDraft: draft.chfa !== modem.chfa,
      isRamUnsaved: false,
      readCommand: 'AT+CHFA?',
      buildWriteCommand: () => `AT+CHFA=${draft.chfa}`,
      renderInput: () => (
        <select
          value={draft.chfa}
          onChange={(e) => setDraft((prev) => ({ ...prev, chfa: Number(e.target.value) as 0 | 1 }))}
          className={inputClass}
        >
          <option value={0}>0 — Основной</option>
          <option value={1}>1 — Вспомогательный</option>
        </select>
      ),
    },
    {
      key: 'cmut',
      title: 'Отключение микрофона',
      definition: 'Временно глушит передачу звука с микрофона во время разговора.',
      commandLabel: 'AT+CMUT',
      memoryLabel: 'ОЗУ',
      needsAtW: false,
      currentText: modem.cmut ? 'Заглушён' : 'Включён',
      currentRaw: `AT+CMUT=${modem.cmut ? 1 : 0}`,
      isDirtyDraft: draft.cmut !== modem.cmut,
      isRamUnsaved: false,
      readCommand: 'AT+CMUT?',
      buildWriteCommand: () => `AT+CMUT=${draft.cmut ? 1 : 0}`,
      renderInput: () => (
        <select
          value={draft.cmut ? '1' : '0'}
          onChange={(e) => setDraft((prev) => ({ ...prev, cmut: e.target.value === '1' }))}
          className={inputClass}
        >
          <option value="0">Включён (0)</option>
          <option value="1">Заглушён (1)</option>
        </select>
      ),
    },
    {
      key: 'vtd',
      title: 'Длительность исходящих DTMF',
      definition:
        'Длительность тона, который отправляет сам модем командой AT+VTS. Единица равна 100 мс (1–10).',
      commandLabel: 'AT+VTD',
      memoryLabel: 'ОЗУ',
      needsAtW: false,
      currentText: `${modem.vtd * 100} мс`,
      currentRaw: `AT+VTD=${modem.vtd}`,
      isDirtyDraft: draft.vtd !== modem.vtd,
      isRamUnsaved: false,
      readCommand: 'AT+VTD?',
      buildWriteCommand: () => `AT+VTD=${draft.vtd}`,
      renderInput: () => (
        <select
          value={draft.vtd}
          onChange={(e) => setDraft((prev) => ({ ...prev, vtd: Number(e.target.value) }))}
          className={`${inputClass} tabular-nums`}
        >
          {[1, 2, 3, 5, 8, 10].map((v) => (
            <option key={v} value={v}>
              {v} ({v * 100} мс)
            </option>
          ))}
        </select>
      ),
    },
    {
      key: 'cmgf',
      title: 'Формат SMS',
      definition:
        'Текстовый режим (1) удобен для чтения и отладки, PDU (0) используется для компактной бинарной передачи.',
      commandLabel: 'AT+CMGF',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.cmgf === 1 ? 'Текстовый (Text)' : 'Бинарный (PDU)',
      currentRaw: `AT+CMGF=${modem.cmgf}`,
      isDirtyDraft: draft.cmgf !== modem.cmgf,
      isRamUnsaved: modem.cmgf !== nvram.cmgf,
      readCommand: 'AT+CMGF?',
      buildWriteCommand: () => `AT+CMGF=${draft.cmgf}`,
      renderInput: () => (
        <select
          value={draft.cmgf}
          onChange={(e) => setDraft((prev) => ({ ...prev, cmgf: Number(e.target.value) as 0 | 1 }))}
          className={inputClass}
        >
          <option value={1}>1 — Текст (Text)</option>
          <option value={0}>0 — Бинарный (PDU)</option>
        </select>
      ),
    },
    {
      key: 'cscs',
      title: 'Кодировка текста SMS и USSD',
      definition:
        'Набор символов для текстовых сообщений и USSD-ответов (GSM — стандарт, UCS2 — кириллица).',
      commandLabel: 'AT+CSCS',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.cscs,
      currentRaw: `AT+CSCS="${modem.cscs}"`,
      isDirtyDraft: draft.cscs !== modem.cscs,
      isRamUnsaved: modem.cscs !== nvram.cscs,
      readCommand: 'AT+CSCS?',
      buildWriteCommand: () => `AT+CSCS="${draft.cscs}"`,
      renderInput: () => (
        <select
          value={draft.cscs}
          onChange={(e) =>
            setDraft((prev) => ({ ...prev, cscs: e.target.value as 'GSM' | 'UCS2' | 'IRA' }))
          }
          className={`${inputClass} font-mono`}
        >
          <option value="GSM">GSM</option>
          <option value="UCS2">UCS2</option>
          <option value="IRA">IRA</option>
        </select>
      ),
    },
    {
      key: 'cnmi',
      title: 'Уведомления о новых SMS',
      definition:
        'Определяет, как модем сообщает в UART о пришедшем SMS (обычно 2,1,0,0,0 — выводить +CMTI).',
      commandLabel: 'AT+CNMI',
      memoryLabel: 'AT&W',
      needsAtW: true,
      currentText: modem.cnmi,
      currentRaw: `AT+CNMI=${modem.cnmi}`,
      isDirtyDraft: draft.cnmi !== modem.cnmi,
      isRamUnsaved: modem.cnmi !== nvram.cnmi,
      readCommand: 'AT+CNMI?',
      buildWriteCommand: () => `AT+CNMI=${draft.cnmi.trim()}`,
      renderInput: () => (
        <input
          type="text"
          value={draft.cnmi}
          onChange={(e) => setDraft((prev) => ({ ...prev, cnmi: e.target.value }))}
          placeholder="2,1,0,0,0"
          className={`${inputClass} font-mono tabular-nums`}
        />
      ),
    },
  ];

  const renderParamTable = (rows: ParamRowDef[]) => (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[760px] border-collapse text-left">
        <thead>
          <tr className="border-b border-[#E2E8F0] text-xs font-medium text-[#64748B]">
            <th className="py-3 pr-5 font-medium">Название и описание</th>
            <th className="w-[180px] py-3 pr-5 font-medium">Значение</th>
            <th className="w-[210px] py-3 pr-5 font-medium">Новое значение</th>
            <th className="w-[230px] py-3 text-right font-medium">Действия</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[#F1F5F9]">
          {rows.map((row) => {
            const fb = rowFeedback[row.key];
            return (
              <tr key={row.key} className="align-top transition-colors hover:bg-[#F8FAFC]/70">
                {/* 1. Name & definition */}
                <td className="py-4 pr-5">
                  <div className="text-sm font-semibold text-[#0F172A]">{row.title}</div>
                  <p className="mt-1 max-w-md text-xs leading-relaxed text-[#475569]">
                    {row.definition}
                  </p>
                  <div className="mt-1.5 flex flex-wrap items-center gap-1.5 text-[11px] text-[#64748B]">
                    <span className="font-mono text-[#334155]">{row.commandLabel}</span>
                    <span aria-hidden="true">·</span>
                    <span>Память: {row.memoryLabel}</span>
                  </div>
                </td>

                {/* 2. Current value */}
                <td className="py-4 pr-5">
                  <div className="text-sm font-medium tabular-nums text-[#0F172A]">
                    {row.currentText}
                  </div>
                  <div className="mt-1 font-mono text-[11px] tabular-nums text-[#64748B]">
                    {row.currentRaw}
                  </div>
                  {row.isRamUnsaved && (
                    <div className="mt-1 text-[11px] font-medium text-[#B45309]">
                      В ОЗУ — не в памяти
                    </div>
                  )}
                  {!row.isRamUnsaved && row.isDirtyDraft && (
                    <div className="mt-1 text-[11px] font-medium text-[#1D4ED8]">
                      Есть несохранённый выбор
                    </div>
                  )}
                </td>

                {/* 3. New value control */}
                <td className="py-4 pr-5">{row.renderInput()}</td>

                {/* 4. Read & Save */}
                <td className="py-4 text-right">
                  <div className="inline-flex items-center justify-end gap-2">
                    <button
                      type="button"
                      disabled={!isConnected || isBatchRunning}
                      onClick={() => handleReadParam(row)}
                      className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F1F5F9] disabled:opacity-50"
                    >
                      <Download className="h-3.5 w-3.5 text-[#475569]" aria-hidden="true" />
                      <span>Считать</span>
                    </button>
                    <button
                      type="button"
                      disabled={!isConnected || isBatchRunning}
                      onClick={() => handleSaveParam(row)}
                      className={`inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors disabled:opacity-50 ${
                        row.isDirtyDraft
                          ? 'bg-[#1D4ED8] text-white hover:bg-[#1E40AF]'
                          : 'bg-[#0F172A] text-white hover:bg-[#1E293B]'
                      }`}
                    >
                      <Save className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Сохранить</span>
                    </button>
                  </div>
                  {fb && (
                    <div
                      className={`mt-1.5 text-[11px] tabular-nums ${
                        fb.kind === 'error'
                          ? 'text-[#B91C1C]'
                          : fb.kind === 'ram'
                            ? 'text-[#B45309]'
                            : fb.kind === 'saved'
                              ? 'text-[#15803D]'
                              : 'text-[#475569]'
                      }`}
                    >
                      {fb.text}
                    </div>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );

  const formatLine = (line: UartLogLine) =>
    showCrlf && line.direction !== 'event' ? `${line.text}\\r\\n` : line.text;

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6">
      {/* Header */}
      <div className="mb-6 flex flex-col gap-3 border-b border-[#E2E8F0] pb-6 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#0F172A] sm:text-[28px]">
            Настройки SIM800 по UART
          </h1>
          <p className="mt-1.5 max-w-2xl text-sm leading-relaxed text-[#475569]">
            Удобное управление модемом без ручного ввода AT-команд: для каждого
            параметра видны описание, текущее значение, поле для нового значения и
            кнопки «Считать» и «Сохранить».
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs text-[#475569] tabular-nums">
          <span className={isConnected ? 'font-medium text-[#15803D]' : 'font-medium text-[#B91C1C]'}>
            {isConnected ? 'Порт подключён' : 'Порт отключён'}
          </span>
          <span aria-hidden="true">·</span>
          <span>{modem.operator}</span>
          <span aria-hidden="true">·</span>
          <span>Сигнал {rssiToDbm(modem.rssi)}</span>
          <span aria-hidden="true">·</span>
          <span>{(modem.voltageMv / 1000).toFixed(2)} В</span>
        </div>
      </div>

      {/* UART Connection Toolbar */}
      <section className="mb-6 flex flex-wrap items-center justify-between gap-4 rounded-xl border border-[#E2E8F0] bg-white p-4">
        <div className="flex flex-wrap items-center gap-3">
          <label className="flex items-center gap-2 text-xs font-medium text-[#475569]">
            <span className="whitespace-nowrap">Порт</span>
            <select
              value={selectedPort}
              onChange={(e) => setSelectedPort(e.target.value)}
              disabled={isConnected}
              className="rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-2 font-mono text-xs text-[#0F172A] disabled:bg-[#F8FAFC] disabled:text-[#64748B]"
            >
              {PORTS.map((port) => (
                <option key={port} value={port}>
                  {port}
                </option>
              ))}
            </select>
          </label>

          <label className="flex items-center gap-2 text-xs font-medium text-[#475569]">
            <span className="whitespace-nowrap">Скорость</span>
            <select
              value={hostBaud}
              onChange={(e) => setHostBaud(Number(e.target.value))}
              className="rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-2 font-mono text-xs tabular-nums text-[#0F172A]"
            >
              {BAUD_RATES.map((rate) => (
                <option key={rate} value={rate}>
                  {rate === 0 ? 'Auto' : `${rate} бод`}
                </option>
              ))}
            </select>
          </label>

          <button
            type="button"
            onClick={handleToggleConnection}
            className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border px-3.5 py-2 text-xs font-semibold transition-colors ${
              isConnected
                ? 'border-[#CBD5E1] bg-white text-[#0F172A] hover:bg-[#F8FAFC]'
                : 'border-[#1D4ED8] bg-[#1D4ED8] text-white hover:bg-[#1E40AF]'
            }`}
          >
            {isConnected ? (
              <>
                <Unplug className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Отключить</span>
              </>
            ) : (
              <>
                <Plug className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Подключить</span>
              </>
            )}
          </button>

          {baudMismatch && (
            <span className="text-xs font-medium text-[#B45309]">
              Разная скорость: модем на {modem.ipr} бод
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 text-xs text-[#334155]">
            <input
              type="checkbox"
              checked={autoSaveNvram}
              onChange={(e) => setAutoSaveNvram(e.target.checked)}
              className="h-4 w-4 accent-[#1D4ED8]"
            />
            <span className="whitespace-nowrap">Сразу сохранять в память (AT&amp;W)</span>
          </label>

          <button
            type="button"
            disabled={!isConnected || isBatchRunning}
            onClick={handleReadAll}
            className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3.5 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-50"
          >
            <Download className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Считать всё</span>
          </button>

          <button
            type="button"
            disabled={!isConnected || isBatchRunning}
            onClick={handleSaveAll}
            className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg bg-[#0F172A] px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#1E293B] disabled:opacity-50"
          >
            <Save className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Сохранить всё</span>
          </button>
        </div>
      </section>

      {/* Full-width friendly parameter table */}
      <section className="mb-6 rounded-xl border border-[#E2E8F0] bg-white">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#E2E8F0] px-5 pt-3">
          <div className="flex flex-wrap items-center gap-1">
            {(
              [
                { id: 'core', label: 'Основные (8)' },
                { id: 'whitelist', label: `Белый список (${modem.whitelist.length}/30)` },
                { id: 'amr', label: `AMR-файлы (${modem.fsFiles.length})` },
                { id: 'audio', label: 'Аудио, DTMF и SMS (8)' },
                { id: 'reference', label: `Справочник AT (${SIM800_COMMANDS.length})` },
              ] as { id: ConfigSubTab; label: string }[]
            ).map((tab) => {
              const active = subTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setSubTab(tab.id)}
                  className={`shrink-0 whitespace-nowrap border-b-2 px-3 py-2.5 text-xs font-semibold transition-colors ${
                    active
                      ? 'border-[#1D4ED8] text-[#0F172A]'
                      : 'border-transparent text-[#64748B] hover:text-[#0F172A]'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          <div className="pb-2.5 text-xs text-[#475569]">
            {isDirtyNvram ? (
              <span className="font-medium text-[#B45309]">
                Есть несохранённые изменения в ОЗУ
              </span>
            ) : (
              <span>Память модема синхронизирована</span>
            )}
          </div>
        </div>

        <div className="px-5 py-4">
          {subTab === 'core' && (
            <>
              {renderParamTable(coreRows)}

              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-[#E2E8F0] pt-4">
                <div className="text-xs text-[#64748B]">
                  Служебные действия с профилем модема:
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    disabled={!isConnected}
                    onClick={() => sendSingleCommand('AT&W')}
                    className="whitespace-nowrap rounded-lg bg-[#1D4ED8] px-3.5 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#1E40AF] disabled:opacity-50"
                  >
                    Записать профиль в память (AT&amp;W)
                  </button>
                  <button
                    type="button"
                    disabled={!isConnected}
                    onClick={() => sendSingleCommand('AT&V', { syncDraftsAfter: true })}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC] disabled:opacity-50"
                  >
                    Показать профиль (AT&amp;V)
                  </button>
                  <button
                    type="button"
                    disabled={!isConnected}
                    onClick={() => sendSingleCommand('AT&F', { syncDraftsAfter: true })}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#475569] hover:text-[#0F172A] disabled:opacity-50"
                  >
                    Сброс ОЗУ (AT&amp;F)
                  </button>
                  <button
                    type="button"
                    disabled={!isConnected}
                    onClick={() => sendSingleCommand('AT+CFUN=1,1', { syncDraftsAfter: true })}
                    className="whitespace-nowrap rounded-lg border border-[#FECACA] bg-[#FEF2F2] px-3 py-2 text-xs font-medium text-[#B91C1C] hover:bg-[#FEE2E2] disabled:opacity-50"
                  >
                    Перезагрузить модем
                  </button>
                </div>
              </div>
            </>
          )}

          {subTab === 'whitelist' && (() => {
            const usedCount = modem.whitelist.length;
            const freeCount = 30 - usedCount;
            const changedCount = WHITELIST_SLOTS.filter((slot) => {
              const currentNum = modem.whitelist.find((e) => e.index === slot)?.number ?? '';
              return (whitelistDrafts[slot] ?? '').trim() !== currentNum;
            }).length;

            const visibleSlots = WHITELIST_SLOTS.filter((slot) => {
              const occupied = modem.whitelist.some((e) => e.index === slot);
              if (whitelistFilter === 'used') return occupied;
              if (whitelistFilter === 'empty') return !occupied;
              return true;
            });

            return (
              <div className="space-y-5">
                {/* Filter mode row in exact same style */}
                {renderParamTable(coreRows.filter((r) => r.key === 'whitelistMode'))}

                <div className="border-t border-[#E2E8F0] pt-4">
                  <div className="flex flex-wrap items-end justify-between gap-4">
                    <div>
                      <h2 className="text-sm font-semibold text-[#0F172A]">
                        Все слоты белого списка (1–30)
                      </h2>
                      <p className="mt-1 text-xs text-[#64748B] tabular-nums">
                        Занято: {usedCount} из 30
                        <span aria-hidden="true"> · </span>
                        Свободно: {freeCount}
                        {changedCount > 0 && (
                          <>
                            <span aria-hidden="true"> · </span>
                            <span className="font-medium text-[#1D4ED8]">
                              Изменено черновиков: {changedCount}
                            </span>
                          </>
                        )}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-2">
                      {/* Segmented filter */}
                      <div className="inline-flex rounded-lg bg-[#F1F5F9] p-1">
                        {(
                          [
                            { id: 'all', label: 'Все 30' },
                            { id: 'used', label: `Занятые (${usedCount})` },
                            { id: 'empty', label: `Свободные (${freeCount})` },
                          ] as { id: WhitelistFilter; label: string }[]
                        ).map((opt) => (
                          <button
                            key={opt.id}
                            type="button"
                            onClick={() => setWhitelistFilter(opt.id)}
                            className={`whitespace-nowrap rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${
                              whitelistFilter === opt.id
                                ? 'bg-white text-[#0F172A] shadow-sm'
                                : 'text-[#64748B] hover:text-[#0F172A]'
                            }`}
                          >
                            {opt.label}
                          </button>
                        ))}
                      </div>

                      <button
                        type="button"
                        disabled={!isConnected || isBatchRunning}
                        onClick={handleReadAllWhitelist}
                        className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-1.5 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC] disabled:opacity-50"
                      >
                        <Download className="h-3.5 w-3.5 text-[#475569]" aria-hidden="true" />
                        <span>Считать все 30</span>
                      </button>

                      <button
                        type="button"
                        disabled={!isConnected || isBatchRunning || changedCount === 0}
                        onClick={handleSaveChangedWhitelist}
                        className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg bg-[#1D4ED8] px-3 py-1.5 text-xs font-semibold text-white hover:bg-[#1E40AF] disabled:opacity-50"
                      >
                        <Save className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>Записать изменённые</span>
                      </button>

                      {!confirmClearAllWl ? (
                        <button
                          type="button"
                          disabled={!isConnected || isBatchRunning || usedCount === 0}
                          onClick={() => setConfirmClearAllWl(true)}
                          className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#FECACA] bg-white px-3 py-1.5 text-xs font-medium text-[#B91C1C] hover:bg-[#FEF2F2] disabled:opacity-50"
                        >
                          <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>Очистить все</span>
                        </button>
                      ) : (
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={handleClearAllWhitelist}
                            className="whitespace-nowrap rounded-lg bg-[#B91C1C] px-2.5 py-1.5 text-xs font-semibold text-white hover:bg-[#991B1B]"
                          >
                            Подтвердить ({usedCount})
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmClearAllWl(false)}
                            className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#475569]"
                          >
                            Отмена
                          </button>
                        </div>
                      )}
                    </div>
                  </div>

                  <div className="code-scroll mt-3 max-h-[460px] overflow-auto border-y border-[#E2E8F0]">
                    <table className="w-full min-w-[700px] border-collapse text-left">
                      <thead className="sticky top-0 z-10 bg-white">
                        <tr className="border-b border-[#E2E8F0] text-xs font-medium text-[#64748B]">
                          <th className="w-20 py-2.5 pr-4 font-medium">Слот</th>
                          <th className="w-48 py-2.5 pr-4 font-medium">Текущий номер</th>
                          <th className="py-2.5 pr-4 font-medium">Новый номер</th>
                          <th className="w-64 py-2.5 text-right font-medium">Действия</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[#F1F5F9]">
                        {visibleSlots.length === 0 ? (
                          <tr>
                            <td colSpan={4} className="py-8 text-center text-xs text-[#64748B]">
                              Нет слотов для выбранного фильтра.
                            </td>
                          </tr>
                        ) : (
                          visibleSlots.map((slot) => {
                            const entry = modem.whitelist.find((e) => e.index === slot);
                            const currentNum = entry?.number ?? '';
                            const draftNum = whitelistDrafts[slot] ?? currentNum;
                            const dirty = draftNum.trim() !== currentNum;
                            const fb = rowFeedback[`wl-${slot}`];
                            return (
                              <tr key={slot} className="align-top hover:bg-[#F8FAFC]/70">
                                <td className="py-2.5 pr-4 font-mono text-sm tabular-nums text-[#0F172A]">
                                  {String(slot).padStart(2, '0')}
                                </td>
                                <td className="py-2.5 pr-4">
                                  {currentNum ? (
                                    <div className="font-mono text-sm tabular-nums text-[#0F172A]">
                                      {currentNum}
                                    </div>
                                  ) : (
                                    <div className="text-xs text-[#94A3B8]">свободно</div>
                                  )}
                                  <div className="mt-0.5 font-mono text-[11px] text-[#64748B]">
                                    AT+CWHITELIST={modem.whitelistMode},{slot}
                                  </div>
                                </td>
                                <td className="py-2.5 pr-4">
                                  <input
                                    type="text"
                                    placeholder="+7…"
                                    value={draftNum}
                                    onChange={(e) =>
                                      setWhitelistDrafts((prev) => ({
                                        ...prev,
                                        [slot]: e.target.value,
                                      }))
                                    }
                                    className={`${inputClass} max-w-[240px] font-mono tabular-nums`}
                                  />
                                </td>
                                <td className="py-2.5 text-right">
                                  <div className="inline-flex items-center justify-end gap-2">
                                    <button
                                      type="button"
                                      disabled={!isConnected || isBatchRunning}
                                      onClick={() => handleReadWhitelistSlot(slot)}
                                      className="inline-flex shrink-0 items-center gap-1 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#0F172A] hover:bg-[#F1F5F9] disabled:opacity-50"
                                    >
                                      <Download
                                        className="h-3.5 w-3.5 text-[#475569]"
                                        aria-hidden="true"
                                      />
                                      <span>Считать</span>
                                    </button>
                                    <button
                                      type="button"
                                      disabled={!isConnected || isBatchRunning}
                                      onClick={() => handleSaveWhitelistSlot(slot)}
                                      className={`inline-flex shrink-0 items-center gap-1 whitespace-nowrap rounded-lg px-2.5 py-1.5 text-xs font-semibold disabled:opacity-50 ${
                                        dirty
                                          ? 'bg-[#1D4ED8] text-white hover:bg-[#1E40AF]'
                                          : 'bg-[#0F172A] text-white hover:bg-[#1E293B]'
                                      }`}
                                    >
                                      <Save className="h-3.5 w-3.5" aria-hidden="true" />
                                      <span>Сохранить</span>
                                    </button>
                                    <button
                                      type="button"
                                      disabled={!isConnected || isBatchRunning || !currentNum}
                                      onClick={() => handleDeleteWhitelistSlot(slot)}
                                      aria-label={`Удалить слот ${slot}`}
                                      className="inline-flex shrink-0 items-center rounded-lg border border-[#FECACA] bg-white p-1.5 text-[#B91C1C] hover:bg-[#FEF2F2] disabled:opacity-40"
                                    >
                                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                                    </button>
                                  </div>
                                  {fb && (
                                    <div
                                      className={`mt-1 text-[11px] tabular-nums ${
                                        fb.kind === 'error'
                                          ? 'text-[#B91C1C]'
                                          : fb.kind === 'saved'
                                            ? 'text-[#15803D]'
                                            : 'text-[#475569]'
                                      }`}
                                    >
                                      {fb.text}
                                    </div>
                                  )}
                                </td>
                              </tr>
                            );
                          })
                        )}
                      </tbody>
                    </table>
                  </div>
                </div>
              </div>
            );
          })()}

          {subTab === 'amr' && (() => {
            const usedBytes = getFsUsedBytes(modem.fsFiles);
            const freeBytes = getFsFreeBytes(modem);
            const usedPct = Math.min(100, Math.round((usedBytes / modem.fsTotalBytes) * 100));
            const targetPreview = selectedAmrFile
              ? normalizeAmrPath(amrTargetName || selectedAmrFile.originalName)
              : null;
            const otherUsed = targetPreview
              ? getFsUsedBytes(
                  modem.fsFiles.filter(
                    (f) => f.name.toLowerCase() !== targetPreview.name.toLowerCase()
                  )
                )
              : usedBytes;
            const freeAfterUpload = selectedAmrFile
              ? modem.fsTotalBytes - (otherUsed + selectedAmrFile.sizeBytes)
              : freeBytes;

            return (
              <div className="space-y-6">
                {/* Storage capacity overview */}
                <div className="flex flex-col gap-4 border-b border-[#E2E8F0] pb-5 lg:flex-row lg:items-center lg:justify-between">
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2 text-sm font-semibold text-[#0F172A]">
                      <HardDrive className="h-4 w-4 text-[#475569]" aria-hidden="true" />
                      <span>Память модема ({SIM800_FS_DIR})</span>
                    </div>
                    <div className="mt-2 h-2.5 w-full max-w-xl overflow-hidden rounded-full bg-[#E2E8F0]">
                      <div
                        className={`h-full transition-transform duration-200 ${
                          usedPct >= 85 ? 'bg-[#B91C1C]' : 'bg-[#1D4ED8]'
                        }`}
                        style={{ width: `${usedPct}%` }}
                      />
                    </div>
                    <div className="mt-2 flex flex-wrap items-center gap-2 text-xs tabular-nums text-[#475569]">
                      <span className="font-medium text-[#0F172A]">
                        Свободно: {formatBytes(freeBytes)}
                      </span>
                      <span aria-hidden="true">·</span>
                      <span>Занято: {formatBytesShort(usedBytes)} ({usedPct}%)</span>
                      <span aria-hidden="true">·</span>
                      <span>Всего: {formatBytesShort(modem.fsTotalBytes)}</span>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={!isConnected}
                      onClick={() => sendSingleCommand('AT+FSMEM')}
                      className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC] disabled:opacity-50"
                    >
                      <Download className="h-3.5 w-3.5 text-[#475569]" aria-hidden="true" />
                      <span>Считать память</span>
                    </button>
                    <button
                      type="button"
                      disabled={!isConnected}
                      onClick={() => sendSingleCommand(`AT+FSLS=${SIM800_FS_DIR}`)}
                      className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC] disabled:opacity-50"
                    >
                      <Download className="h-3.5 w-3.5 text-[#475569]" aria-hidden="true" />
                      <span>Обновить список</span>
                    </button>
                  </div>
                </div>

                {/* Upload AMR file form */}
                <form
                  onSubmit={handleUploadAmr}
                  className="grid gap-4 rounded-xl border border-[#E2E8F0] bg-[#F8FAFC] p-4 md:grid-cols-[1.2fr_1fr_auto] md:items-end"
                >
                  <div>
                    <label className="block text-xs font-medium text-[#334155]">
                      Выберите AMR-файл на компьютере
                    </label>
                    <input
                      ref={fileInputRef}
                      type="file"
                      accept=".amr,audio/amr"
                      onChange={handleSelectAmrFile}
                      className="mt-1.5 block w-full rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs text-[#0F172A] file:mr-3 file:rounded-md file:border-0 file:bg-[#0F172A] file:px-3 file:py-1.5 file:text-xs file:font-medium file:text-white"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-[#334155]">
                      Имя файла в модеме ({SIM800_FS_DIR})
                    </label>
                    <input
                      type="text"
                      value={amrTargetName}
                      onChange={(e) => setAmrTargetName(e.target.value)}
                      placeholder="например: gate_open.amr"
                      className={`${inputClass} mt-1.5 font-mono`}
                    />
                  </div>

                  <button
                    type="submit"
                    disabled={!isConnected || !selectedAmrFile}
                    className="inline-flex h-[38px] items-center justify-center gap-1.5 whitespace-nowrap rounded-lg bg-[#1D4ED8] px-4 text-xs font-semibold text-white transition-colors hover:bg-[#1E40AF] disabled:opacity-50"
                  >
                    <Upload className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Загрузить в модем</span>
                  </button>

                  {(selectedAmrFile || amrNotice) && (
                    <div className="space-y-1 md:col-span-3">
                      {selectedAmrFile && (
                        <div className="text-xs tabular-nums text-[#475569]">
                          Выбран: <span className="font-mono">{selectedAmrFile.originalName}</span>
                          <span aria-hidden="true"> · </span>
                          Размер: {formatBytesShort(selectedAmrFile.sizeBytes)}
                          <span aria-hidden="true"> · </span>
                          <span
                            className={
                              freeAfterUpload < 0
                                ? 'font-medium text-[#B91C1C]'
                                : 'font-medium text-[#0F172A]'
                            }
                          >
                            {freeAfterUpload < 0
                              ? `Не хватает ${formatBytesShort(Math.abs(freeAfterUpload))}`
                              : `После загрузки останется: ${formatBytesShort(freeAfterUpload)}`}
                          </span>
                        </div>
                      )}
                      {amrNotice && (
                        <div
                          className={`text-xs font-medium ${
                            amrNotice.kind === 'error'
                              ? 'text-[#B91C1C]'
                              : amrNotice.kind === 'warn'
                                ? 'text-[#B45309]'
                                : 'text-[#15803D]'
                          }`}
                        >
                          {amrNotice.text}
                        </div>
                      )}
                    </div>
                  )}
                </form>

                {/* File list table */}
                <div className="overflow-x-auto border-y border-[#E2E8F0]">
                  <table className="w-full min-w-[760px] border-collapse text-left">
                    <thead>
                      <tr className="border-b border-[#E2E8F0] text-xs font-medium text-[#64748B]">
                        <th className="py-2.5 pr-4 font-medium">Файл и путь</th>
                        <th className="w-40 py-2.5 pr-4 font-medium">Размер</th>
                        <th className="w-40 py-2.5 pr-4 font-medium">Формат AMR</th>
                        <th className="w-[340px] py-2.5 text-right font-medium">Действия</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[#F1F5F9]">
                      {modem.fsFiles.length === 0 ? (
                        <tr>
                          <td colSpan={4} className="py-8 text-center text-xs text-[#64748B]">
                            В памяти модема нет файлов. Загрузите первый .amr файл выше.
                          </td>
                        </tr>
                      ) : (
                        modem.fsFiles.map((file) => {
                          const isPlaying = modem.playingFile === file.name;
                          const fb = rowFeedback[`amr-${file.name}`];
                          return (
                            <tr key={file.name} className="align-top hover:bg-[#F8FAFC]/70">
                              <td className="py-3 pr-4">
                                <div className="flex items-center gap-2 text-sm font-medium text-[#0F172A]">
                                  <FileAudio
                                    className="h-4 w-4 shrink-0 text-[#475569]"
                                    aria-hidden="true"
                                  />
                                  <span className="font-mono">{file.name}</span>
                                </div>
                                <div className="mt-0.5 pl-6 font-mono text-[11px] text-[#64748B]">
                                  {file.path}
                                  <span aria-hidden="true"> · </span>
                                  {file.updatedAt}
                                </div>
                              </td>
                              <td className="py-3 pr-4 font-mono text-xs tabular-nums text-[#0F172A]">
                                {formatBytesShort(file.sizeBytes)}
                                <div className="mt-0.5 text-[11px] text-[#64748B]">
                                  {file.sizeBytes.toLocaleString('ru-RU')} Б
                                </div>
                              </td>
                              <td className="py-3 pr-4 text-xs">
                                <span
                                  className={
                                    file.validHeader
                                      ? 'font-medium text-[#15803D]'
                                      : 'font-medium text-[#B45309]'
                                  }
                                >
                                  {file.validHeader ? '#!AMR (корректный)' : 'Неизвестный заголовок'}
                                </span>
                                {isPlaying && (
                                  <div className="mt-0.5 text-[11px] font-medium text-[#1D4ED8]">
                                    Воспроизводится…
                                  </div>
                                )}
                              </td>
                              <td className="py-3 text-right">
                                <div className="inline-flex flex-wrap items-center justify-end gap-1.5">
                                  <button
                                    type="button"
                                    disabled={!isConnected}
                                    onClick={() => handleReadAmrFile(file)}
                                    className="inline-flex shrink-0 items-center gap-1 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#0F172A] hover:bg-[#F1F5F9] disabled:opacity-50"
                                  >
                                    <Download
                                      className="h-3.5 w-3.5 text-[#475569]"
                                      aria-hidden="true"
                                    />
                                    <span>Считать</span>
                                  </button>
                                  <button
                                    type="button"
                                    disabled={!isConnected}
                                    onClick={() => handleCheckAmrSize(file)}
                                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#475569] hover:text-[#0F172A] disabled:opacity-50"
                                  >
                                    Размер
                                  </button>
                                  <button
                                    type="button"
                                    disabled={!isConnected}
                                    onClick={() => handleTogglePlayAmr(file)}
                                    className={`inline-flex shrink-0 items-center gap-1 whitespace-nowrap rounded-lg border px-2.5 py-1.5 text-xs font-medium disabled:opacity-50 ${
                                      isPlaying
                                        ? 'border-[#1D4ED8] bg-[#EFF6FF] text-[#1D4ED8]'
                                        : 'border-[#CBD5E1] bg-white text-[#0F172A] hover:bg-[#F1F5F9]'
                                    }`}
                                  >
                                    {isPlaying ? (
                                      <>
                                        <Square className="h-3 w-3" aria-hidden="true" />
                                        <span>Стоп</span>
                                      </>
                                    ) : (
                                      <>
                                        <Play className="h-3 w-3" aria-hidden="true" />
                                        <span>Играть</span>
                                      </>
                                    )}
                                  </button>
                                  <button
                                    type="button"
                                    onClick={() => handleDownloadAmrFile(file)}
                                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#0F172A] hover:bg-[#F1F5F9]"
                                  >
                                    Скачать
                                  </button>
                                  <button
                                    type="button"
                                    disabled={!isConnected}
                                    onClick={() => handleDeleteAmrFile(file)}
                                    aria-label={`Удалить ${file.name}`}
                                    className="inline-flex shrink-0 items-center rounded-lg border border-[#FECACA] bg-white p-1.5 text-[#B91C1C] hover:bg-[#FEF2F2] disabled:opacity-50"
                                  >
                                    <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                                  </button>
                                </div>
                                {fb && (
                                  <div className="mt-1 text-[11px] tabular-nums text-[#475569]">
                                    {fb.text}
                                  </div>
                                )}
                              </td>
                            </tr>
                          );
                        })
                      )}
                    </tbody>
                  </table>
                </div>

                {/* Read file hex preview */}
                {readAmrPreview && (
                  <div className="rounded-xl border border-[#E2E8F0] bg-[#F8FAFC] p-4">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="text-xs font-semibold text-[#0F172A]">
                        Прочитано из модема: <span className="font-mono">{readAmrPreview.path}</span>
                      </div>
                      <div className="text-xs tabular-nums text-[#475569]">
                        {formatBytes(readAmrPreview.sizeBytes)}
                        <span aria-hidden="true"> · </span>
                        {readAmrPreview.validHeader ? 'AMR-NB заголовок OK' : 'без #!AMR'}
                      </div>
                    </div>
                    <pre className="code-scroll mt-2 overflow-x-auto rounded-lg bg-[#0B1120] p-3 font-mono text-[11px] text-[#CBD5E1]">
                      {readAmrPreview.previewHex || '— файл пустой —'}
                    </pre>
                  </div>
                )}

                <p className="text-xs leading-relaxed text-[#64748B]">
                  Для стабильной работы на SIM800 кодируйте голосовые подсказки в
                  формате <strong className="font-medium text-[#334155]">AMR-NB (8 кГц, моно, 4,75–12,2 кбит/с)</strong>.
                  Типичный свободный объём <span className="font-mono">C:\User\</span>{' '}
                  составляет около 128 КБ; точный остаток всегда проверяется командой{' '}
                  <span className="font-mono">AT+FSMEM</span>. На отдельных ревизиях
                  прошивки для воспроизведения вместо{' '}
                  <span className="font-mono">AT+CPAMR</span> используется{' '}
                  <span className="font-mono">AT+CREC</span>.
                </p>
              </div>
            );
          })()}

          {subTab === 'audio' && (
            <>
              {renderParamTable(audioRows)}

              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-[#E2E8F0] pt-4">
                <div className="text-xs font-medium text-[#334155]">
                  Проверка работы настроек (симуляция звонка и DTMF):
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => handleSimulateIncomingCall(true)}
                    className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC]"
                  >
                    <PhoneIncoming className="h-3.5 w-3.5 text-[#16A34A]" aria-hidden="true" />
                    <span>Звонок из списка</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => handleSimulateIncomingCall(false)}
                    className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC]"
                  >
                    <PhoneOff className="h-3.5 w-3.5 text-[#B91C1C]" aria-hidden="true" />
                    <span>Чужой номер</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => sendSingleCommand('ATA')}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 font-mono text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC]"
                  >
                    ATA
                  </button>
                  <button
                    type="button"
                    onClick={() => handleSimulateDtmf('5')}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 font-mono text-xs font-medium text-[#1D4ED8] hover:bg-[#EFF6FF]"
                  >
                    DTMF «5»
                  </button>
                  <button
                    type="button"
                    onClick={() => sendSingleCommand('ATH')}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 font-mono text-xs font-medium text-[#475569] hover:bg-[#F8FAFC]"
                  >
                    ATH
                  </button>
                  <button
                    type="button"
                    onClick={() => sendSingleCommand('AT+CUSD=1,"*100#"')}
                    className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC]"
                  >
                    USSD *100#
                  </button>
                </div>
              </div>
            </>
          )}

          {subTab === 'reference' && (
            <div className="space-y-4">
              <div className="flex flex-col gap-2.5 sm:flex-row">
                <div className="relative flex-1">
                  <Search
                    className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-[#94A3B8]"
                    aria-hidden="true"
                  />
                  <input
                    type="text"
                    value={refQuery}
                    onChange={(e) => setRefQuery(e.target.value)}
                    placeholder="Поиск по команде или описанию: DTMF, CSQ, белый список…"
                    className="w-full rounded-lg border border-[#CBD5E1] py-2 pl-8 pr-3 text-xs text-[#0F172A] focus:border-[#1D4ED8] focus:outline-none"
                  />
                </div>
                <select
                  value={refCategory}
                  onChange={(e) => setRefCategory(e.target.value as Sim800Category | 'all')}
                  className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs text-[#0F172A]"
                >
                  {(Object.keys(CATEGORY_LABELS) as (Sim800Category | 'all')[]).map((key) => (
                    <option key={key} value={key}>
                      {CATEGORY_LABELS[key]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="code-scroll max-h-[440px] overflow-y-auto pr-1">
                <table className="w-full min-w-[680px] border-collapse text-left text-xs">
                  <thead>
                    <tr className="border-b border-[#E2E8F0] text-[#64748B]">
                      <th className="w-40 py-2 pr-4 font-medium">Команда</th>
                      <th className="py-2 pr-4 font-medium">Название и описание</th>
                      <th className="w-28 py-2 pr-4 font-medium">Память</th>
                      <th className="w-28 py-2 text-right font-medium">Проверка</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#F1F5F9]">
                    {filteredCommands.length === 0 ? (
                      <tr>
                        <td colSpan={4} className="py-8 text-center text-[#64748B]">
                          По запросу команды не найдены.
                        </td>
                      </tr>
                    ) : (
                      filteredCommands.map((item) => (
                        <tr key={item.command} className="align-top hover:bg-[#F8FAFC]/70">
                          <td className="py-3 pr-4 font-mono font-semibold text-[#0F172A]">
                            {item.command}
                            <div className="mt-0.5 text-[11px] font-normal text-[#64748B]">
                              {item.example}
                            </div>
                          </td>
                          <td className="py-3 pr-4">
                            <div className="font-semibold text-[#0F172A]">{item.title}</div>
                            <p className="mt-0.5 leading-relaxed text-[#475569]">
                              {item.description}
                            </p>
                          </td>
                          <td className="py-3 pr-4 text-[#475569]">{item.nvram}</td>
                          <td className="py-3 text-right">
                            <button
                              type="button"
                              disabled={!isConnected}
                              onClick={() => sendSingleCommand(item.example, { syncDraftsAfter: true })}
                              className="whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-2.5 py-1.5 text-xs font-medium text-[#1D4ED8] hover:bg-[#EFF6FF] disabled:opacity-50"
                            >
                              Отправить
                            </button>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>
      </section>

      {/* Bottom 2-column strip: Raw UART Log & Ready Config Script */}
      <div className="grid items-stretch gap-6 lg:grid-cols-[1.25fr_1fr]">
        <section className="flex flex-col overflow-hidden rounded-xl border border-[#E2E8F0] bg-[#0B1120] text-[#E2E8F0]">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#1E293B] px-4 py-3 text-xs text-[#94A3B8]">
            <div className="font-medium text-[#E2E8F0]">
              Журнал обмена UART (TX/RX)
            </div>
            <div className="flex items-center gap-3">
              <label className="inline-flex cursor-pointer items-center gap-1.5 text-[11px] text-[#94A3B8]">
                <input
                  type="checkbox"
                  checked={showCrlf}
                  onChange={(e) => setShowCrlf(e.target.checked)}
                  className="accent-[#3B82F6]"
                />
                <span>CRLF</span>
              </label>
              <button
                type="button"
                onClick={() => setLogs([])}
                className="inline-flex items-center gap-1 text-[11px] text-[#94A3B8] hover:text-white"
              >
                <RotateCcw className="h-3 w-3" aria-hidden="true" />
                <span>Очистить</span>
              </button>
            </div>
          </div>

          <div className="code-scroll h-[260px] flex-1 overflow-y-auto px-4 py-3 font-mono text-xs leading-relaxed">
            {logs.length === 0 ? (
              <div className="py-10 text-center text-[#64748B]">
                Нажмите «Считать» или «Сохранить» в таблице выше или введите AT-команду ниже.
              </div>
            ) : (
              logs.map((line) => (
                <div key={line.id} className="mb-1 flex items-baseline gap-2">
                  <span className="shrink-0 text-[10px] tabular-nums text-[#64748B]">
                    {line.timestamp}
                  </span>
                  <span
                    className={`shrink-0 text-[10px] font-semibold ${
                      line.direction === 'tx'
                        ? 'text-[#60A5FA]'
                        : line.direction === 'error'
                          ? 'text-[#F87171]'
                          : line.direction === 'event'
                            ? 'text-[#FBBF24]'
                            : 'text-[#4ADE80]'
                    }`}
                  >
                    {line.direction === 'tx'
                      ? 'TX>'
                      : line.direction === 'error'
                        ? 'ERR'
                        : line.direction === 'event'
                          ? 'SYS'
                          : 'RX<'}
                  </span>
                  <span className="min-w-0 break-all">
                    {formatLine(line)}
                    {line.note && (
                      <span className="ml-2 text-[11px] text-[#94A3B8]">({line.note})</span>
                    )}
                  </span>
                </div>
              ))
            )}
            <div ref={consoleEndRef} />
          </div>

          <div className="flex flex-wrap gap-1.5 border-t border-[#1E293B] px-4 py-2">
            {['AT', 'AT+CSQ', 'AT+CREG?', 'AT+CBC', 'AT+CWHITELIST?', 'AT&V', 'AT&W'].map(
              (quick) => (
                <button
                  key={quick}
                  type="button"
                  onClick={() => sendSingleCommand(quick, { syncDraftsAfter: quick === 'AT&V' })}
                  className="rounded border border-[#334155] bg-[#1E293B] px-2 py-1 font-mono text-[11px] text-[#CBD5E1] transition-colors hover:border-[#60A5FA] hover:text-white"
                >
                  {quick}
                </button>
              )
            )}
          </div>

          <form
            onSubmit={handleManualSubmit}
            className="flex items-center gap-2 border-t border-[#1E293B] bg-[#0F172A] px-3 py-2.5"
          >
            <input
              type="text"
              value={commandInput}
              onChange={(e) => setCommandInput(e.target.value)}
              onKeyDown={handleInputKeyDown}
              placeholder="Ручной ввод команды, например: AT+DDET=1"
              className="flex-1 bg-transparent font-mono text-xs text-white placeholder-[#64748B] focus:outline-none"
            />
            <button
              type="submit"
              className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg bg-[#2563EB] px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-[#1D4ED8]"
            >
              <Send className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Отправить</span>
            </button>
          </form>
        </section>

        <section className="flex flex-col rounded-xl border border-[#E2E8F0] bg-white">
          <div className="flex items-center justify-between gap-2 border-b border-[#E2E8F0] px-4 py-3">
            <div>
              <h2 className="text-sm font-semibold text-[#0F172A]">
                Готовый скрипт для SIM800
              </h2>
              <p className="text-xs text-[#64748B]">
                Отражает текущие значения в модеме.
              </p>
            </div>
            <button
              type="button"
              onClick={handleCopyScript}
              className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#CBD5E1] bg-white px-3 py-1.5 text-xs font-medium text-[#0F172A] hover:bg-[#F8FAFC]"
            >
              {copiedScript ? (
                <>
                  <Check className="h-3.5 w-3.5 text-[#16A34A]" aria-hidden="true" />
                  <span>Скопировано</span>
                </>
              ) : (
                <>
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>Копировать</span>
                </>
              )}
            </button>
          </div>
          <pre className="code-scroll flex-1 overflow-auto bg-[#F8FAFC] p-4 font-mono text-[11.5px] leading-relaxed text-[#0F172A]">
            {configScript}
          </pre>
        </section>
      </div>

      {/* Honest hardware notes */}
      <section className="mt-8 grid gap-5 border-t border-[#E2E8F0] pt-6 sm:grid-cols-3">
        <div>
          <h3 className="text-xs font-semibold text-[#0F172A]">
            Эмулятор, а не реальный COM-порт
          </h3>
          <p className="mt-1 text-xs leading-relaxed text-[#475569]">
            Прототип имитирует ответы SIM800 (ATE0/1, ATV0/1, AT+CMEE и сброс
            несохранённых настроек при перезагрузке). Для живой связи с телефона
            позже понадобится USB-OTG UART адаптер (CP2102 / CH340 / FT232).
          </p>
        </div>
        <div>
          <h3 className="text-xs font-semibold text-[#0F172A]">
            Особенности AT+CWHITELIST
          </h3>
          <p className="mt-1 text-xs leading-relaxed text-[#475569]">
            Режим 3 фильтрует и звонки, и SMS. На части прошивок SIM800 список
            пишется в NVRAM сразу, на других сбрасывается после перезагрузки —
            проверяйте кнопкой «Считать» после перезапуска модуля.
          </p>
        </div>
        <div>
          <h3 className="text-xs font-semibold text-[#0F172A]">
            AT+DDET и запуск контроллера
          </h3>
          <p className="mt-1 text-xs leading-relaxed text-[#475569]">
            На многих прошивках SIM800 команда AT+DDET=1 хранится только в ОЗУ —
            при старте ПЛК надёжнее отправлять её при инициализации, а не
            полагаться только на AT&amp;W.
          </p>
        </div>
      </section>
    </div>
  );
}
