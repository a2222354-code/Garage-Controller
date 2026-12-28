export type Sim800Category =
  | 'uart'
  | 'network'
  | 'voice'
  | 'audio'
  | 'security'
  | 'sms'
  | 'fs';

export interface Sim800CommandDoc {
  command: string;
  example: string;
  title: string;
  description: string;
  category: Sim800Category;
  nvram: 'AT&W' | 'сразу' | 'ОЗУ';
  params?: string;
}

export interface WhitelistEntry {
  index: number;
  number: string;
}

export interface AmrFileEntry {
  name: string;
  path: string;
  sizeBytes: number;
  validHeader: boolean;
  previewHex: string;
  rawBytes?: Uint8Array;
  updatedAt: string;
}

export interface Sim800State {
  // Core UART & Profile (user's modem defaults)
  ipr: number; // AT+IPR
  echo: boolean; // ATE0 / ATE1
  verbose: boolean; // ATV0 / ATV1
  cmee: 0 | 1 | 2; // AT+CMEE
  flowControl: '0,0' | '2,2'; // AT+IFC

  // Voice & DTMF
  clip: boolean; // AT+CLIP
  clir: 0 | 1 | 2; // AT+CLIR
  s0: number; // ATS0 (0 = off, 1..255 rings)
  ddetMode: boolean; // AT+DDET
  ddetInterval: number; // ms
  ddetReportMode: 0 | 1;
  vtd: number; // outgoing DTMF duration (1..10 => x100ms)
  colp: boolean; // AT+COLP

  // Audio
  clvl: number; // speaker volume 0..100
  cmic: number; // mic gain 0..15
  cmut: boolean; // mute mic
  chfa: 0 | 1; // audio channel

  // Security / Whitelist
  whitelistMode: 0 | 1 | 2 | 3; // 0=off, 1=call, 2=sms, 3=call+sms
  whitelist: WhitelistEntry[];

  // SMS
  cmgf: 0 | 1; // 0=PDU, 1=Text
  cscs: 'GSM' | 'UCS2' | 'IRA';
  cnmi: string;

  // Simulated flash filesystem (C:\User\, AMR audio prompts)
  fsTotalBytes: number;
  fsFiles: AmrFileEntry[];
  playingFile: string;

  // Simulated hardware telemetry (read-only)
  rssi: number; // 0..31
  ber: number; // 0..7
  voltageMv: number; // e.g. 4080 mV
  operator: string;
  imei: string;
  firmware: string;
  simReady: boolean;
  registered: boolean;
  inCall: boolean;
  callerNumber: string;
}

export interface UartLogLine {
  id: string;
  timestamp: string;
  direction: 'tx' | 'rx' | 'event' | 'error';
  text: string;
  note?: string;
}

export const BAUD_RATES = [0, 9600, 19200, 38400, 57600, 115200] as const;

export const CATEGORY_LABELS: Record<Sim800Category | 'all', string> = {
  all: 'Все',
  uart: 'UART и профиль',
  network: 'Сеть и питание',
  voice: 'Звонки и DTMF',
  audio: 'Аудиоканал',
  security: 'Белый список',
  sms: 'SMS и USSD',
  fs: 'Файлы и AMR',
};

export const SIM800_FS_DIR = 'C:\\User\\';
export const SIM800_FS_TOTAL_BYTES = 131072; // ~128 КБ типовой свободной области SIM800 C:\User\

export function bytesToHexPreview(bytes: Uint8Array, maxLen = 24): string {
  const slice = bytes.slice(0, maxLen);
  return Array.from(slice)
    .map((b) => b.toString(16).toUpperCase().padStart(2, '0'))
    .join(' ');
}

export function hasAmrHeader(bytes: Uint8Array): boolean {
  // Standard AMR-NB file magic header: "#!AMR\n" (23 21 41 4D 52 0A)
  if (bytes.length < 6) return false;
  return (
    bytes[0] === 0x23 &&
    bytes[1] === 0x21 &&
    bytes[2] === 0x41 &&
    bytes[3] === 0x4d &&
    bytes[4] === 0x52 &&
    bytes[5] === 0x0a
  );
}

export function makeSampleAmrBytes(totalSize: number): Uint8Array {
  const arr = new Uint8Array(Math.max(32, totalSize));
  const magic = [0x23, 0x21, 0x41, 0x4d, 0x52, 0x0a]; // "#!AMR\n"
  magic.forEach((b, i) => {
    arr[i] = b;
  });
  // Fill with repeating silent AMR-NB frame byte header (0x3C = mode 7, 12.2 kbps)
  for (let i = 6; i < arr.length; i += 32) {
    arr[i] = 0x3c;
  }
  return arr;
}

export function formatBytes(bytes: number): string {
  const safe = Math.max(0, Math.round(bytes));
  if (safe < 1024) return `${safe} Б`;
  return `${(safe / 1024).toFixed(1).replace('.', ',')} КБ (${safe.toLocaleString('ru-RU')} Б)`;
}

export function formatBytesShort(bytes: number): string {
  const safe = Math.max(0, Math.round(bytes));
  if (safe < 1024) return `${safe} Б`;
  return `${(safe / 1024).toFixed(1).replace('.', ',')} КБ`;
}

export function getFsUsedBytes(files: AmrFileEntry[]): number {
  return files.reduce((sum, f) => sum + f.sizeBytes, 0);
}

export function getFsFreeBytes(state: Pick<Sim800State, 'fsTotalBytes' | 'fsFiles'>): number {
  return Math.max(0, state.fsTotalBytes - getFsUsedBytes(state.fsFiles));
}

export function normalizeAmrPath(rawName: string): { name: string; path: string } {
  const stripped = rawName
    .trim()
    .replace(/^"+|"+$/g, '')
    .replace(/^C:\\User\\/i, '')
    .replace(/[\\/:*?"<>|]/g, '_');
  const withExt = stripped.toLowerCase().endsWith('.amr') ? stripped : `${stripped || 'audio'}.amr`;
  return { name: withExt, path: `${SIM800_FS_DIR}${withExt}` };
}

export function createInitialModemState(): Sim800State {
  return {
    ipr: 115200,
    echo: false,
    verbose: true,
    cmee: 2,
    flowControl: '0,0',

    clip: true,
    clir: 0,
    s0: 0,
    ddetMode: true,
    ddetInterval: 0,
    ddetReportMode: 0,
    vtd: 3,
    colp: false,

    clvl: 60,
    cmic: 8,
    cmut: false,
    chfa: 0,

    whitelistMode: 3,
    whitelist: [{ index: 1, number: '+79494407404' }],

    cmgf: 1,
    cscs: 'GSM',
    cnmi: '2,1,0,0,0',

    fsTotalBytes: SIM800_FS_TOTAL_BYTES,
    fsFiles: (() => {
      const welcomeBytes = makeSampleAmrBytes(14820);
      const pinOkBytes = makeSampleAmrBytes(9640);
      return [
        {
          name: 'welcome.amr',
          path: `${SIM800_FS_DIR}welcome.amr`,
          sizeBytes: welcomeBytes.length,
          validHeader: true,
          previewHex: bytesToHexPreview(welcomeBytes),
          rawBytes: welcomeBytes,
          updatedAt: 'образец',
        },
        {
          name: 'pin_ok.amr',
          path: `${SIM800_FS_DIR}pin_ok.amr`,
          sizeBytes: pinOkBytes.length,
          validHeader: true,
          previewHex: bytesToHexPreview(pinOkBytes),
          rawBytes: pinOkBytes,
          updatedAt: 'образец',
        },
      ];
    })(),
    playingFile: '',

    rssi: 22,
    ber: 0,
    voltageMv: 4080,
    operator: 'Феникс',
    imei: '865214039182745',
    firmware: '1418B05SIM800L24',
    simReady: true,
    registered: true,
    inCall: false,
    callerNumber: '',
  };
}

export function cloneModemState(state: Sim800State): Sim800State {
  return {
    ...state,
    whitelist: state.whitelist.map((entry) => ({ ...entry })),
    fsFiles: state.fsFiles.map((file) => ({ ...file })),
  };
}

export const FACTORY_DEFAULTS: Partial<Sim800State> = {
  ipr: 0,
  echo: true,
  verbose: true,
  cmee: 0,
  flowControl: '0,0',
  clip: false,
  clir: 0,
  s0: 0,
  ddetMode: false,
  ddetInterval: 0,
  ddetReportMode: 0,
  vtd: 1,
  colp: false,
  clvl: 50,
  cmic: 10,
  cmut: false,
  chfa: 0,
  cmgf: 0,
  cscs: 'IRA',
};

export const SIM800_COMMANDS: Sim800CommandDoc[] = [
  // UART и профиль
  {
    command: 'AT',
    example: 'AT',
    title: 'Проверка связи с модемом',
    description: 'Базовый тест готовности UART. Рабочий модуль отвечает OK.',
    category: 'uart',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+IPR',
    example: 'AT+IPR=115200',
    title: 'Скорость UART',
    description: 'Фиксирует скорость последовательного порта (0 — автоопределение). Для связи с ПЛК лучше задавать фиксированную скорость.',
    category: 'uart',
    nvram: 'сразу',
    params: '0, 1200..115200',
  },
  {
    command: 'ATE',
    example: 'ATE0',
    title: 'Эхо команд',
    description: 'ATE0 отключает повтор введённой команды в ответе (обязательно для ПЛК и парсеров), ATE1 включает для ручного терминала.',
    category: 'uart',
    nvram: 'AT&W',
    params: '0 = выкл, 1 = вкл',
  },
  {
    command: 'ATV',
    example: 'ATV1',
    title: 'Формат ответов',
    description: 'ATV1 включает текстовые ответы (OK, ERROR, RING), ATV0 — числовые коды (0, 4, 2).',
    category: 'uart',
    nvram: 'AT&W',
    params: '0 = числа, 1 = текст',
  },
  {
    command: 'AT+CMEE',
    example: 'AT+CMEE=2',
    title: 'Детализация ошибок',
    description: 'Управляет выводом расширенных причин ошибок SIM800 вместо простого ERROR.',
    category: 'uart',
    nvram: 'AT&W',
    params: '0 = ERROR, 1 = код, 2 = текст',
  },
  {
    command: 'AT+IFC',
    example: 'AT+IFC=0,0',
    title: 'Контроль потока UART',
    description: 'Отключает (0,0) или включает (2,2) аппаратный RTS/CTS контроль потока.',
    category: 'uart',
    nvram: 'AT&W',
    params: '0,0 | 2,2',
  },
  {
    command: 'AT&V',
    example: 'AT&V',
    title: 'Показать активный профиль',
    description: 'Выводит текущие значения основных параметров S-регистров и флагов модема.',
    category: 'uart',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT&W',
    example: 'AT&W',
    title: 'Сохранить профиль в память',
    description: 'Записывает текущие настройки (ATE, ATV, ATS0, AT+CLIP и др.) в энергонезависимую память NVRAM.',
    category: 'uart',
    nvram: 'сразу',
  },
  {
    command: 'AT&F',
    example: 'AT&F',
    title: 'Сброс к заводским',
    description: 'Восстанавливает заводские значения профиля в ОЗУ (для закрепления нужен AT&W).',
    category: 'uart',
    nvram: 'ОЗУ',
  },

  // Сеть и питание
  {
    command: 'ATI',
    example: 'ATI',
    title: 'Модель и ревизия модуля',
    description: 'Возвращает идентификатор чипа (например, SIM800 R14.18).',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CGSN',
    example: 'AT+CGSN',
    title: 'IMEI модема',
    description: 'Запрос уникального 15-значного номера IMEI.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CGMR',
    example: 'AT+CGMR',
    title: 'Версия прошивки',
    description: 'Выводит точную сборку firmware (полезно для проверки поддержки AT+DDET и AT+CWHITELIST).',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CPIN?',
    example: 'AT+CPIN?',
    title: 'Статус SIM-карты',
    description: 'Проверяет, готова ли SIM к работе (READY) или требуется PIN.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CSQ',
    example: 'AT+CSQ',
    title: 'Уровень GSM-сигнала',
    description: 'Возвращает RSSI (0–31, 99 = нет сигнала) и BER. Для стабильной работы DTMF желательно ≥ 14.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CREG?',
    example: 'AT+CREG?',
    title: 'Регистрация в сети',
    description: 'Код 1 — домашняя сеть, 5 — роуминг, 0/2 — поиск сети, 3 — отказ регистрации.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+COPS?',
    example: 'AT+COPS?',
    title: 'Текущий оператор',
    description: 'Показывает выбранного оператора сотовой связи.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CBC',
    example: 'AT+CBC',
    title: 'Напряжение питания',
    description: 'Показывает заряд и напряжение питания модуля в мВ (норма SIM800: 3700–4200 мВ; просадки ниже 3400 мВ вызывают сброс).',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CCLK?',
    example: 'AT+CCLK?',
    title: 'Часы реального времени',
    description: 'Читает встроенные часы RTC модуля.',
    category: 'network',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+CFUN=1,1',
    example: 'AT+CFUN=1,1',
    title: 'Перезагрузка модема',
    description: 'Выполняет программный перезапуск SIM800 (несохранённые параметры ОЗУ будут потеряны).',
    category: 'network',
    nvram: 'ОЗУ',
  },

  // Звонки и DTMF
  {
    command: 'AT+CLIP',
    example: 'AT+CLIP=1',
    title: 'АОН (номер входящего)',
    description: 'Выводит строку +CLIP с номером звонящего сразу после RING — используется ПЛК для контроля доступа.',
    category: 'voice',
    nvram: 'AT&W',
    params: '0 = выкл, 1 = вкл',
  },
  {
    command: 'ATS0',
    example: 'ATS0=0',
    title: 'Автоответ по числу гудков',
    description: '0 — автоответ отключён (трубку поднимает ПЛК командой ATA). 1–255 — автоматический подъём трубки после N гудков.',
    category: 'voice',
    nvram: 'AT&W',
    params: '0..255',
  },
  {
    command: 'AT+DDET',
    example: 'AT+DDET=1',
    title: 'Декодирование DTMF',
    description: 'Включает распознавание входящих DTMF-команд (+DTMF: <символ>). Можно задать минимальный интервал и вывод длительности.',
    category: 'voice',
    nvram: 'ОЗУ',
    params: '<mode>[,<interval>,<report>]',
  },
  {
    command: 'AT+VTD',
    example: 'AT+VTD=3',
    title: 'Длительность исходящих DTMF',
    description: 'Задаёт длительность тонов, отправляемых командой AT+VTS (единица = 100 мс).',
    category: 'voice',
    nvram: 'ОЗУ',
    params: '1..10 (100..1000 мс)',
  },
  {
    command: 'AT+VTS',
    example: 'AT+VTS="5"',
    title: 'Отправить DTMF-символ',
    description: 'Передаёт тональный сигнал во время активного голосового вызова.',
    category: 'voice',
    nvram: 'ОЗУ',
    params: '"0..9,*,#"',
  },
  {
    command: 'AT+CLIR',
    example: 'AT+CLIR=0',
    title: 'АнтиАОН при исходящем',
    description: '0 — по умолчанию сети, 1 — скрывать номер, 2 — показывать номер.',
    category: 'voice',
    nvram: 'AT&W',
    params: '0 | 1 | 2',
  },
  {
    command: 'AT+COLP',
    example: 'AT+COLP=0',
    title: 'Подтверждение ответа линии',
    description: 'Отправляет +COLP при поднятии трубки на удалённой стороне.',
    category: 'voice',
    nvram: 'AT&W',
    params: '0 | 1',
  },
  {
    command: 'AT+CLCC',
    example: 'AT+CLCC',
    title: 'Список текущих вызовов',
    description: 'Показывает направление, статус, тип и номер активных или удерживаемых звонков.',
    category: 'voice',
    nvram: 'ОЗУ',
  },
  {
    command: 'ATA',
    example: 'ATA',
    title: 'Ответить на вызов',
    description: 'Поднимает трубку при входящем RING.',
    category: 'voice',
    nvram: 'ОЗУ',
  },
  {
    command: 'ATH',
    example: 'ATH',
    title: 'Завершить вызов',
    description: 'Кладёт трубку и закрывает текущее голосовое соединение.',
    category: 'voice',
    nvram: 'ОЗУ',
  },

  // Аудиоканал
  {
    command: 'AT+CLVL',
    example: 'AT+CLVL=60',
    title: 'Громкость динамика',
    description: 'Регулирует громкость приёмного аудиоканала (влияет на разборчивость голосовых ответов и DTMF).',
    category: 'audio',
    nvram: 'AT&W',
    params: '0..100',
  },
  {
    command: 'AT+CMIC',
    example: 'AT+CMIC=0,8',
    title: 'Усиление микрофона',
    description: 'Задаёт чувствительность входа выбранного аудиоканала (0–15). Чрезмерное усиление искажает голосовые сообщения.',
    category: 'audio',
    nvram: 'сразу',
    params: '<ch>,<gain 0..15>',
  },
  {
    command: 'AT+CMUT',
    example: 'AT+CMUT=0',
    title: 'Выключение микрофона',
    description: 'Отключает (1) или включает (0) передачу звука с микрофона во время разговора.',
    category: 'audio',
    nvram: 'ОЗУ',
    params: '0 | 1',
  },
  {
    command: 'AT+CHFA',
    example: 'AT+CHFA=0',
    title: 'Выбор аудиоканала',
    description: 'Переключает между основным (0) и вспомогательным (1) аудиоинтерфейсом.',
    category: 'audio',
    nvram: 'сразу',
    params: '0 | 1',
  },

  // Белый список
  {
    command: 'AT+CWHITELIST',
    example: 'AT+CWHITELIST=3,1,"+79494407404"',
    title: 'Белый список номеров',
    description: 'Ограничивает входящие вызовы и/или SMS только указанными слотами (до 30). Режим: 0=выкл, 1=звонки, 2=SMS, 3=звонки+SMS. На части прошивок сохраняется сразу в NVRAM, но поведение зависит от ревизии SIM800.',
    category: 'security',
    nvram: 'сразу',
    params: '<mode>,<idx>,"<num>"',
  },
  {
    command: 'AT+CWHITELIST?',
    example: 'AT+CWHITELIST?',
    title: 'Чтение белого списка',
    description: 'Показывает режим работы фильтра и все заполненные слоты номеров.',
    category: 'security',
    nvram: 'ОЗУ',
  },

  // SMS и USSD
  {
    command: 'AT+CMGF',
    example: 'AT+CMGF=1',
    title: 'Режим SMS',
    description: '1 — текстовый режим (удобен для отладки), 0 — бинарный режим PDU.',
    category: 'sms',
    nvram: 'AT&W',
    params: '0 = PDU, 1 = Text',
  },
  {
    command: 'AT+CSCS',
    example: 'AT+CSCS="GSM"',
    title: 'Кодировка символов',
    description: 'Задаёт алфавит для текстовых SMS и USSD (GSM, IRA, UCS2).',
    category: 'sms',
    nvram: 'AT&W',
    params: '"GSM" | "UCS2" | "IRA"',
  },
  {
    command: 'AT+CNMI',
    example: 'AT+CNMI=2,1,0,0,0',
    title: 'Уведомления о новых SMS',
    description: 'Управляет выводом сообщения +CMTI при приходе нового SMS на SIM.',
    category: 'sms',
    nvram: 'AT&W',
    params: 'mode,mt,bm,ds,bfr',
  },
  {
    command: 'AT+CUSD',
    example: 'AT+CUSD=1,"*100#"',
    title: 'USSD-запрос',
    description: 'Отправляет сервисный код оператору (проверка баланса, статуса номера).',
    category: 'sms',
    nvram: 'ОЗУ',
    params: '1,"<code>"',
  },

  // Файловая система и AMR
  {
    command: 'AT+FSMEM',
    example: 'AT+FSMEM',
    title: 'Свободное место во флэш-памяти',
    description: 'Возвращает объём свободной памяти на диске C:\\ модема (в байтах).',
    category: 'fs',
    nvram: 'ОЗУ',
  },
  {
    command: 'AT+FSLS',
    example: 'AT+FSLS=C:\\User\\',
    title: 'Список файлов в папке',
    description: 'Выводит имена всех файлов, загруженных в каталог C:\\User\\.',
    category: 'fs',
    nvram: 'ОЗУ',
    params: 'C:\\User\\',
  },
  {
    command: 'AT+FSFLSIZE',
    example: 'AT+FSFLSIZE="C:\\User\\welcome.amr"',
    title: 'Размер файла',
    description: 'Показывает точный размер указанного файла в байтах.',
    category: 'fs',
    nvram: 'ОЗУ',
    params: '"<path>"',
  },
  {
    command: 'AT+FSCREATE',
    example: 'AT+FSCREATE="C:\\User\\voice.amr"',
    title: 'Создать файл',
    description: 'Создаёт пустой файл на внутренней флэш-памяти модема перед записью.',
    category: 'fs',
    nvram: 'сразу',
    params: '"<path>"',
  },
  {
    command: 'AT+FSWRITE',
    example: 'AT+FSWRITE="C:\\User\\voice.amr",0,32,10',
    title: 'Записать данные в файл',
    description: 'Загружает бинарные данные AMR-файла через UART (mode=0 перезапись, 1 добавление).',
    category: 'fs',
    nvram: 'сразу',
    params: '"<path>",<mode>,<size>,<sec>',
  },
  {
    command: 'AT+FSREAD',
    example: 'AT+FSREAD="C:\\User\\welcome.amr",0,64,0',
    title: 'Прочитать данные из файла',
    description: 'Читает указанное число байт из файла с заданным смещением.',
    category: 'fs',
    nvram: 'ОЗУ',
    params: '"<path>",<mode>,<size>,<pos>',
  },
  {
    command: 'AT+FSDEL',
    example: 'AT+FSDEL="C:\\User\\pin_ok.amr"',
    title: 'Удалить файл',
    description: 'Удаляет файл с флэш-памяти SIM800 и освобождает место.',
    category: 'fs',
    nvram: 'сразу',
    params: '"<path>"',
  },
  {
    command: 'AT+CPAMR',
    example: 'AT+CPAMR="C:\\User\\welcome.amr",0',
    title: 'Воспроизвести AMR-файл',
    description: 'Проигрывает AMR-подсказку в голосовой канал (0 — основной). Остановка — AT+CPAMR.',
    category: 'fs',
    nvram: 'ОЗУ',
    params: '"<path>",<ch>',
  },
];

export function formatTimeNow(): string {
  return new Date().toLocaleTimeString('ru-RU', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

export function buildConfigScript(state: Sim800State): string {
  const lines: string[] = [
    `${`AT+IPR=${state.ipr}`.padEnd(36)} // Скорость порта ${state.ipr === 0 ? 'авто' : state.ipr}`,
    `${(state.echo ? 'ATE1' : 'ATE0').padEnd(36)} // ${state.echo ? 'Включить эхо' : 'Выключить эхо'}`,
    `${(state.verbose ? 'ATV1' : 'ATV0').padEnd(36)} // ${state.verbose ? 'Полные ответы' : 'Числовые ответы'}`,
    `${`AT+CLIP=${state.clip ? 1 : 0}`.padEnd(36)} // АОН ${state.clip ? 'включен' : 'выключен'}`,
    `${`ATS0=${state.s0}`.padEnd(36)} // Автоответ ${state.s0 === 0 ? 'выключен' : `через ${state.s0} гуд.`}`,
  ];

  const ddetCmd = state.ddetMode
    ? state.ddetInterval > 0 || state.ddetReportMode > 0
      ? `AT+DDET=1,${state.ddetInterval},${state.ddetReportMode}`
      : 'AT+DDET=1'
    : 'AT+DDET=0';
  lines.push(`${ddetCmd.padEnd(36)} // Режим DTMF ${state.ddetMode ? 'включен' : 'выключен'}`);

  if (state.cmee > 0) {
    lines.push(`${`AT+CMEE=${state.cmee}`.padEnd(36)} // Расширенные ошибки`);
  }
  if (state.clvl !== 60) {
    lines.push(`${`AT+CLVL=${state.clvl}`.padEnd(36)} // Громкость динамика ${state.clvl}`);
  }
  if (state.cmic !== 8) {
    lines.push(`${`AT+CMIC=${state.chfa},${state.cmic}`.padEnd(36)} // Усиление микрофона ${state.cmic}`);
  }

  if (state.whitelistMode === 0) {
    lines.push(`${'AT+CWHITELIST=0'.padEnd(36)} // Белый список выключен`);
  } else if (state.whitelist.length === 0) {
    lines.push(`${`AT+CWHITELIST=${state.whitelistMode}`.padEnd(36)} // Режим белого списка (${state.whitelistMode})`);
  } else {
    state.whitelist.forEach((entry) => {
      const cmd = `AT+CWHITELIST=${state.whitelistMode},${entry.index},"${entry.number}"`;
      lines.push(`${cmd.padEnd(36)} // Белый список (слот ${entry.index})`);
    });
  }

  lines.push(`${'AT&W'.padEnd(36)} // Сохранить настройки`);
  return lines.join('\n');
}

export function buildApplySequence(state: Sim800State): string[] {
  const cmds: string[] = [
    `AT+IPR=${state.ipr}`,
    state.echo ? 'ATE1' : 'ATE0',
    state.verbose ? 'ATV1' : 'ATV0',
    `AT+CMEE=${state.cmee}`,
    `AT+IFC=${state.flowControl}`,
    `AT+CLIP=${state.clip ? 1 : 0}`,
    `ATS0=${state.s0}`,
    state.ddetMode
      ? state.ddetInterval > 0 || state.ddetReportMode > 0
        ? `AT+DDET=1,${state.ddetInterval},${state.ddetReportMode}`
        : 'AT+DDET=1'
      : 'AT+DDET=0',
    `AT+VTD=${state.vtd}`,
    `AT+CLVL=${state.clvl}`,
    `AT+CMIC=${state.chfa},${state.cmic}`,
    `AT+CMGF=${state.cmgf}`,
  ];

  if (state.whitelistMode === 0) {
    cmds.push('AT+CWHITELIST=0');
  } else {
    state.whitelist.forEach((entry) => {
      cmds.push(`AT+CWHITELIST=${state.whitelistMode},${entry.index},"${entry.number}"`);
    });
  }

  cmds.push('AT&W');
  return cmds;
}

export function rssiToDbm(rssi: number): string {
  if (rssi === 99) return 'нет сигнала';
  const dbm = -113 + rssi * 2;
  return `${dbm} дБм`;
}

export interface EmulatorResult {
  nextState: Sim800State;
  nextNvram: Sim800State;
  responses: string[];
  isError?: boolean;
  rebooted?: boolean;
  savedNvram?: boolean;
  note?: string;
}

function ok(verbose: boolean): string {
  return verbose ? 'OK' : '0';
}

function err(state: Sim800State, textReason: string, code = 3): string {
  if (state.cmee === 2) return `+CME ERROR: ${textReason}`;
  if (state.cmee === 1) return `+CME ERROR: ${code}`;
  return state.verbose ? 'ERROR' : '4';
}

/**
 * Pure TypeScript SIM800 AT-command parser & state emulator.
 * Accurately mirrors ATE0/ATE1, ATV0/ATV1, AT+CMEE, AT+CWHITELIST, AT+DDET,
 * AT+IPR, ATS0, AT&W / AT&F / AT+CFUN=1,1 NVRAM persistence behavior.
 */
export function executeAtCommand(
  rawInput: string,
  current: Sim800State,
  nvram: Sim800State
): EmulatorResult {
  const cmd = rawInput.trim();
  const upper = cmd.toUpperCase();
  const next = cloneModemState(current);
  const nextNvram = cloneModemState(nvram);

  if (!cmd) {
    return { nextState: next, nextNvram, responses: [] };
  }

  if (!upper.startsWith('AT')) {
    return {
      nextState: next,
      nextNvram,
      responses: [err(next, 'unknown command', 3)],
      isError: true,
      note: 'Команда должна начинаться с AT',
    };
  }

  if (upper === 'AT') {
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }

  if (upper === 'ATE0' || upper === 'ATE') {
    next.echo = false;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)], note: 'Эхо выключено (в ОЗУ)' };
  }
  if (upper === 'ATE1') {
    next.echo = true;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)], note: 'Эхо включено (в ОЗУ)' };
  }

  if (upper === 'ATV0' || upper === 'ATV') {
    next.verbose = false;
    return { nextState: next, nextNvram, responses: [ok(false)], note: 'Числовые ответы (0/4)' };
  }
  if (upper === 'ATV1') {
    next.verbose = true;
    return { nextState: next, nextNvram, responses: [ok(true)], note: 'Текстовые ответы (OK/ERROR)' };
  }

  if (upper === 'AT&W' || upper === 'AT&W0') {
    const saved = cloneModemState(next);
    return {
      nextState: next,
      nextNvram: saved,
      responses: [ok(next.verbose)],
      savedNvram: true,
      note: 'Профиль записан в энергонезависимую память NVRAM',
    };
  }

  if (upper === 'AT&F' || upper === 'AT&F0') {
    const resetState: Sim800State = {
      ...next,
      ...FACTORY_DEFAULTS,
      whitelist: next.whitelist,
      whitelistMode: next.whitelistMode,
    };
    return {
      nextState: resetState,
      nextNvram,
      responses: [ok(resetState.verbose)],
      note: 'Сброшены параметры профиля в ОЗУ (для сохранения нужен AT&W)',
    };
  }

  if (upper === 'AT&V') {
    const lines = [
      'ACTIVE PROFILE:',
      `E: ${next.echo ? 1 : 0}  Q: 0  V: ${next.verbose ? 1 : 0}  S0: ${String(next.s0).padStart(3, '0')}`,
      `+IPR: ${next.ipr}  +IFC: ${next.flowControl}  +CMEE: ${next.cmee}`,
      `+CLIP: ${next.clip ? 1 : 0}  +DDET: ${next.ddetMode ? 1 : 0},${next.ddetInterval},${next.ddetReportMode}  +VTD: ${next.vtd}`,
      `+CLVL: ${next.clvl}  +CMIC: ${next.chfa},${next.cmic}  +CMGF: ${next.cmgf}  +CSCS: "${next.cscs}"`,
      `+CWHITELIST: ${next.whitelistMode} (${next.whitelist.length} сл.)`,
      ok(next.verbose),
    ];
    return { nextState: next, nextNvram, responses: lines };
  }

  if (upper === 'ATI') {
    return { nextState: next, nextNvram, responses: ['SIM800 R14.18', ok(next.verbose)] };
  }
  if (upper === 'AT+CGMM') {
    return { nextState: next, nextNvram, responses: ['SIMCOM_SIM800L', ok(next.verbose)] };
  }
  if (upper === 'AT+CGMR') {
    return { nextState: next, nextNvram, responses: [`Revision:${next.firmware}`, ok(next.verbose)] };
  }
  if (upper === 'AT+CGSN') {
    return { nextState: next, nextNvram, responses: [next.imei, ok(next.verbose)] };
  }
  if (upper === 'AT+CPIN?') {
    return {
      nextState: next,
      nextNvram,
      responses: [next.simReady ? '+CPIN: READY' : '+CME ERROR: SIM not inserted', ok(next.verbose)],
    };
  }
  if (upper === 'AT+CSQ') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CSQ: ${next.rssi},${next.ber}`, ok(next.verbose)],
      note: `Сигнал: ${rssiToDbm(next.rssi)}`,
    };
  }
  if (upper === 'AT+CREG?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CREG: 0,${next.registered ? 1 : 2}`, ok(next.verbose)],
      note: next.registered ? 'Зарегистрирован в домашней сети' : 'Поиск сети',
    };
  }
  if (upper === 'AT+COPS?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+COPS: 0,0,"${next.operator}"`, ok(next.verbose)],
    };
  }
  if (upper === 'AT+CBC') {
    const pct = Math.min(100, Math.max(0, Math.round((next.voltageMv - 3400) / 8)));
    return {
      nextState: next,
      nextNvram,
      responses: [`+CBC: 0,${pct},${next.voltageMv}`, ok(next.verbose)],
      note: `Питание: ${(next.voltageMv / 1000).toFixed(2)} В`,
    };
  }
  if (upper === 'AT+CCLK?') {
    const d = new Date();
    const yy = String(d.getFullYear()).slice(-2);
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const dd = String(d.getDate()).padStart(2, '0');
    const hh = String(d.getHours()).padStart(2, '0');
    const mi = String(d.getMinutes()).padStart(2, '0');
    const ss = String(d.getSeconds()).padStart(2, '0');
    return {
      nextState: next,
      nextNvram,
      responses: [`+CCLK: "${yy}/${mm}/${dd},${hh}:${mi}:${ss}+12"`, ok(next.verbose)],
    };
  }
  if (upper === 'AT+CFUN=1,1') {
    const restored = cloneModemState(nvram);
    restored.fsFiles = next.fsFiles.map((f) => ({ ...f }));
    restored.fsTotalBytes = next.fsTotalBytes;
    restored.playingFile = '';
    return {
      nextState: restored,
      nextNvram,
      responses: [ok(next.verbose), 'RDY', '+CPIN: READY', 'Call Ready', 'SMS Ready'],
      rebooted: true,
      note: 'Перезагрузка завершена — загружены только сохранённые (AT&W) настройки; файлы в C:\\User\\ сохранились',
    };
  }

  // AT+IPR
  if (upper === 'AT+IPR?') {
    return { nextState: next, nextNvram, responses: [`+IPR: ${next.ipr}`, ok(next.verbose)] };
  }
  const iprMatch = upper.match(/^AT\+IPR=(\d+)$/);
  if (iprMatch) {
    const val = Number(iprMatch[1]);
    if (!(BAUD_RATES as readonly number[]).includes(val)) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'invalid baud rate', 3)],
        isError: true,
      };
    }
    next.ipr = val;
    nextNvram.ipr = val; // IPR persists immediately on SIM800
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: `Скорость порта: ${val === 0 ? 'авто' : `${val} бод`}`,
    };
  }

  // AT+CMEE
  if (upper === 'AT+CMEE?') {
    return { nextState: next, nextNvram, responses: [`+CMEE: ${next.cmee}`, ok(next.verbose)] };
  }
  const cmeeMatch = upper.match(/^AT\+CMEE=([012])$/);
  if (cmeeMatch) {
    next.cmee = Number(cmeeMatch[1]) as 0 | 1 | 2;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }

  // AT+IFC
  if (upper === 'AT+IFC?') {
    return { nextState: next, nextNvram, responses: [`+IFC: ${next.flowControl}`, ok(next.verbose)] };
  }
  const ifcMatch = upper.match(/^AT\+IFC=(0,0|2,2)$/);
  if (ifcMatch) {
    next.flowControl = ifcMatch[1] as '0,0' | '2,2';
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }

  // AT+CLIP
  if (upper === 'AT+CLIP?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CLIP: ${next.clip ? 1 : 0},1`, ok(next.verbose)],
    };
  }
  const clipMatch = upper.match(/^AT\+CLIP=([01])$/);
  if (clipMatch) {
    next.clip = clipMatch[1] === '1';
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: next.clip ? 'АОН включён' : 'АОН выключен',
    };
  }

  // AT+CLIR / AT+COLP
  if (upper === 'AT+CLIR?') {
    return { nextState: next, nextNvram, responses: [`+CLIR: ${next.clir},0`, ok(next.verbose)] };
  }
  const clirMatch = upper.match(/^AT\+CLIR=([012])$/);
  if (clirMatch) {
    next.clir = Number(clirMatch[1]) as 0 | 1 | 2;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+COLP?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+COLP: ${next.colp ? 1 : 0},0`, ok(next.verbose)],
    };
  }
  const colpMatch = upper.match(/^AT\+COLP=([01])$/);
  if (colpMatch) {
    next.colp = colpMatch[1] === '1';
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }

  // ATS0
  if (upper === 'ATS0?') {
    return {
      nextState: next,
      nextNvram,
      responses: [String(next.s0).padStart(3, '0'), ok(next.verbose)],
    };
  }
  const s0Match = upper.match(/^ATS0=(\d+)$/);
  if (s0Match) {
    const val = Number(s0Match[1]);
    if (val < 0 || val > 255) {
      return { nextState: next, nextNvram, responses: [err(next, 'out of range', 3)], isError: true };
    }
    next.s0 = val;
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: val === 0 ? 'Автоответ выключен' : `Автоответ после ${val} гуд.`,
    };
  }

  // AT+DDET
  if (upper === 'AT+DDET?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+DDET: ${next.ddetMode ? 1 : 0},${next.ddetInterval},${next.ddetReportMode},0`, ok(next.verbose)],
    };
  }
  const ddetMatch = upper.match(/^AT\+DDET=([01])(?:,(\d+))?(?:,([01]))?(?:,[01])?$/);
  if (ddetMatch) {
    next.ddetMode = ddetMatch[1] === '1';
    if (ddetMatch[2] !== undefined) next.ddetInterval = Math.min(1000, Number(ddetMatch[2]));
    if (ddetMatch[3] !== undefined) next.ddetReportMode = Number(ddetMatch[3]) as 0 | 1;
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: next.ddetMode ? 'Декодер DTMF включён' : 'Декодер DTMF выключен',
    };
  }

  // AT+VTD / AT+VTS
  if (upper === 'AT+VTD?') {
    return { nextState: next, nextNvram, responses: [`+VTD: ${next.vtd}`, ok(next.verbose)] };
  }
  const vtdMatch = upper.match(/^AT\+VTD=(\d+)$/);
  if (vtdMatch) {
    const val = Number(vtdMatch[1]);
    if (val < 1 || val > 10) {
      return { nextState: next, nextNvram, responses: [err(next, 'invalid parameter', 3)], isError: true };
    }
    next.vtd = val;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  const vtsMatch = upper.match(/^AT\+VTS="?([0-9*#])"?$/);
  if (vtsMatch) {
    if (!next.inCall) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'no active call', 3)],
        isError: true,
        note: 'Для отправки DTMF нужен активный вызов',
      };
    }
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: `Тон DTMF '${vtsMatch[1]}' передан (${next.vtd * 100} мс)`,
    };
  }

  // Call control
  if (upper === 'ATA') {
    if (!next.inCall && !next.callerNumber) {
      return { nextState: next, nextNvram, responses: ['NO CARRIER'], isError: true };
    }
    next.inCall = true;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)], note: 'Вызов принят' };
  }
  if (upper === 'ATH' || upper === 'AT+CHUP') {
    next.inCall = false;
    next.callerNumber = '';
    return { nextState: next, nextNvram, responses: [ok(next.verbose)], note: 'Вызов завершён' };
  }
  if (upper === 'AT+CLCC') {
    if (!next.inCall && !next.callerNumber) {
      return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
    }
    const status = next.inCall ? 0 : 4;
    return {
      nextState: next,
      nextNvram,
      responses: [`+CLCC: 1,1,${status},0,0,"${next.callerNumber}",145,""`, ok(next.verbose)],
    };
  }

  // Audio
  if (upper === 'AT+CLVL?') {
    return { nextState: next, nextNvram, responses: [`+CLVL: ${next.clvl}`, ok(next.verbose)] };
  }
  const clvlMatch = upper.match(/^AT\+CLVL=(\d+)$/);
  if (clvlMatch) {
    const val = Number(clvlMatch[1]);
    if (val < 0 || val > 100) {
      return { nextState: next, nextNvram, responses: [err(next, 'out of range', 3)], isError: true };
    }
    next.clvl = val;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+CMIC?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CMIC: (0,${next.cmic}),(1,${next.cmic})`, ok(next.verbose)],
    };
  }
  const cmicMatch = upper.match(/^AT\+CMIC=([01]),(\d+)$/);
  if (cmicMatch) {
    const gain = Number(cmicMatch[2]);
    if (gain < 0 || gain > 15) {
      return { nextState: next, nextNvram, responses: [err(next, 'out of range', 3)], isError: true };
    }
    next.chfa = Number(cmicMatch[1]) as 0 | 1;
    next.cmic = gain;
    nextNvram.chfa = next.chfa;
    nextNvram.cmic = next.cmic;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+CMUT?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CMUT: ${next.cmut ? 1 : 0}`, ok(next.verbose)],
    };
  }
  const cmutMatch = upper.match(/^AT\+CMUT=([01])$/);
  if (cmutMatch) {
    next.cmut = cmutMatch[1] === '1';
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+CHFA?') {
    return {
      nextState: next,
      nextNvram,
      responses: [`+CHFA: ${next.chfa}`, ok(next.verbose)],
    };
  }
  const chfaMatch = upper.match(/^AT\+CHFA=([01])$/);
  if (chfaMatch) {
    next.chfa = Number(chfaMatch[1]) as 0 | 1;
    nextNvram.chfa = next.chfa;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }

  // AT+CWHITELIST
  if (upper === 'AT+CWHITELIST?') {
    const listStr =
      next.whitelist.length === 0
        ? `+CWHITELIST: ${next.whitelistMode},0,""`
        : next.whitelist.map((e) => `+CWHITELIST: ${next.whitelistMode},${e.index},"${e.number}"`);
    const lines = Array.isArray(listStr) ? [...listStr, ok(next.verbose)] : [listStr, ok(next.verbose)];
    return { nextState: next, nextNvram, responses: lines };
  }
  const wlModeOnly = upper.match(/^AT\+CWHITELIST=([0123])$/);
  if (wlModeOnly) {
    next.whitelistMode = Number(wlModeOnly[1]) as 0 | 1 | 2 | 3;
    nextNvram.whitelistMode = next.whitelistMode;
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note:
        next.whitelistMode === 0
          ? 'Белый список отключён'
          : `Режим белого списка: ${next.whitelistMode}`,
    };
  }
  const wlEntryMatch = cmd.match(/^AT\+CWHITELIST=([0123]),(\d+),"([^"]*)"$/i);
  if (wlEntryMatch) {
    const mode = Number(wlEntryMatch[1]) as 0 | 1 | 2 | 3;
    const idx = Number(wlEntryMatch[2]);
    const num = wlEntryMatch[3].trim();
    if (idx < 1 || idx > 30) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'invalid index (1..30)', 21)],
        isError: true,
      };
    }
    next.whitelistMode = mode;
    if (!num) {
      next.whitelist = next.whitelist.filter((e) => e.index !== idx);
    } else {
      const existing = next.whitelist.filter((e) => e.index !== idx);
      next.whitelist = [...existing, { index: idx, number: num }].sort((a, b) => a.index - b.index);
    }
    nextNvram.whitelistMode = next.whitelistMode;
    nextNvram.whitelist = next.whitelist.map((e) => ({ ...e }));
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: num
        ? `Слот ${idx}: записан ${num} (режим ${mode})`
        : `Слот ${idx}: очищен`,
    };
  }

  // SMS & USSD
  if (upper === 'AT+CMGF?') {
    return { nextState: next, nextNvram, responses: [`+CMGF: ${next.cmgf}`, ok(next.verbose)] };
  }
  const cmgfMatch = upper.match(/^AT\+CMGF=([01])$/);
  if (cmgfMatch) {
    next.cmgf = Number(cmgfMatch[1]) as 0 | 1;
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+CSCS?') {
    return { nextState: next, nextNvram, responses: [`+CSCS: "${next.cscs}"`, ok(next.verbose)] };
  }
  const cscsMatch = cmd.match(/^AT\+CSCS="(GSM|UCS2|IRA)"$/i);
  if (cscsMatch) {
    next.cscs = cscsMatch[1].toUpperCase() as 'GSM' | 'UCS2' | 'IRA';
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper === 'AT+CNMI?') {
    return { nextState: next, nextNvram, responses: [`+CNMI: ${next.cnmi}`, ok(next.verbose)] };
  }
  const cnmiMatch = cmd.match(/^AT\+CNMI=([0-9,]+)$/i);
  if (cnmiMatch) {
    next.cnmi = cnmiMatch[1];
    return { nextState: next, nextNvram, responses: [ok(next.verbose)] };
  }
  if (upper.startsWith('AT+CUSD=')) {
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose), '+CUSD: 0,"Баланс: 245.50 руб. (эмуляция)",15'],
    };
  }

  // Filesystem & AMR commands
  if (upper === 'AT+FSMEM') {
    const free = getFsFreeBytes(next);
    const used = getFsUsedBytes(next.fsFiles);
    return {
      nextState: next,
      nextNvram,
      responses: [`+FSMEM: C:${free}bytes`, ok(next.verbose)],
      note: `Занято ${formatBytesShort(used)} из ${formatBytesShort(next.fsTotalBytes)}`,
    };
  }

  if (upper.startsWith('AT+FSLS')) {
    const lines = next.fsFiles.map((f) => f.name);
    lines.push(ok(next.verbose));
    return {
      nextState: next,
      nextNvram,
      responses: lines,
      note: next.fsFiles.length === 0 ? 'Папка пуста' : `Файлов: ${next.fsFiles.length}`,
    };
  }

  const fsSizeMatch = cmd.match(/^AT\+FSFLSIZE="([^"]+)"$/i);
  if (fsSizeMatch) {
    const target = normalizeAmrPath(fsSizeMatch[1]);
    const found = next.fsFiles.find(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    if (!found) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'file not found', 3)],
        isError: true,
      };
    }
    return {
      nextState: next,
      nextNvram,
      responses: [`+FSFLSIZE: ${found.sizeBytes}`, ok(next.verbose)],
      note: formatBytes(found.sizeBytes),
    };
  }

  const fsCreateMatch = cmd.match(/^AT\+FSCREATE="([^"]+)"$/i);
  if (fsCreateMatch) {
    const target = normalizeAmrPath(fsCreateMatch[1]);
    const existing = next.fsFiles.find(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    if (!existing) {
      const entry: AmrFileEntry = {
        name: target.name,
        path: target.path,
        sizeBytes: 0,
        validHeader: false,
        previewHex: '',
        rawBytes: new Uint8Array(0),
        updatedAt: formatTimeNow(),
      };
      next.fsFiles = [...next.fsFiles, entry];
      nextNvram.fsFiles = next.fsFiles.map((f) => ({ ...f }));
    }
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: `Файл ${target.name} готов к записи`,
    };
  }

  const fsWriteMatch = cmd.match(/^AT\+FSWRITE="([^"]+)",([01]),(\d+)(?:,(\d+))?$/i);
  if (fsWriteMatch) {
    const target = normalizeAmrPath(fsWriteMatch[1]);
    const mode = Number(fsWriteMatch[2]);
    const size = Number(fsWriteMatch[3]);
    const existing = next.fsFiles.find(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    const currentFileSize = mode === 1 && existing ? existing.sizeBytes : 0;
    const otherUsed = getFsUsedBytes(
      next.fsFiles.filter((f) => f.name.toLowerCase() !== target.name.toLowerCase())
    );
    if (otherUsed + currentFileSize + size > next.fsTotalBytes) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'not enough free space', 3)],
        isError: true,
        note: `Свободно только ${formatBytesShort(Math.max(0, next.fsTotalBytes - otherUsed - currentFileSize))}`,
      };
    }
    const sample = makeSampleAmrBytes(Math.max(6, currentFileSize + size));
    const entry: AmrFileEntry = {
      name: target.name,
      path: target.path,
      sizeBytes: currentFileSize + size,
      validHeader: hasAmrHeader(sample),
      previewHex: bytesToHexPreview(sample),
      rawBytes: sample,
      updatedAt: formatTimeNow(),
    };
    next.fsFiles = [
      ...next.fsFiles.filter((f) => f.name.toLowerCase() !== target.name.toLowerCase()),
      entry,
    ];
    nextNvram.fsFiles = next.fsFiles.map((f) => ({ ...f }));
    return {
      nextState: next,
      nextNvram,
      responses: ['>', ok(next.verbose)],
      note: `Записано ${formatBytesShort(size)} в ${target.name}`,
    };
  }

  const fsReadMatch = cmd.match(/^AT\+FSREAD="([^"]+)",([01]),(\d+),(\d+)$/i);
  if (fsReadMatch) {
    const target = normalizeAmrPath(fsReadMatch[1]);
    const size = Number(fsReadMatch[3]);
    const found = next.fsFiles.find(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    if (!found) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'file not found', 3)],
        isError: true,
      };
    }
    const bytesToRead = Math.min(size, found.sizeBytes);
    const preview = found.previewHex || '—';
    return {
      nextState: next,
      nextNvram,
      responses: [`[${bytesToRead} B] ${preview}`, ok(next.verbose)],
      note: `Прочитано ${bytesToRead} из ${found.sizeBytes} Б`,
    };
  }

  const fsDelMatch = cmd.match(/^AT\+FSDEL="([^"]+)"$/i);
  if (fsDelMatch) {
    const target = normalizeAmrPath(fsDelMatch[1]);
    const exists = next.fsFiles.some(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    if (!exists) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'file not found', 3)],
        isError: true,
      };
    }
    next.fsFiles = next.fsFiles.filter(
      (f) => f.name.toLowerCase() !== target.name.toLowerCase()
    );
    if (next.playingFile.toLowerCase() === target.name.toLowerCase()) {
      next.playingFile = '';
    }
    nextNvram.fsFiles = next.fsFiles.map((f) => ({ ...f }));
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: `Удалён ${target.name} · свободно ${formatBytesShort(getFsFreeBytes(next))}`,
    };
  }

  if (upper === 'AT+CPAMR' || upper === 'AT+CPAMR=0') {
    next.playingFile = '';
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: 'Воспроизведение AMR остановлено',
    };
  }
  const cpamrMatch = cmd.match(/^AT\+CPAMR="([^"]+)"(?:,([01]))?$/i);
  if (cpamrMatch) {
    const target = normalizeAmrPath(cpamrMatch[1]);
    const found = next.fsFiles.find(
      (f) => f.name.toLowerCase() === target.name.toLowerCase()
    );
    if (!found) {
      return {
        nextState: next,
        nextNvram,
        responses: [err(next, 'file not found', 3)],
        isError: true,
      };
    }
    next.playingFile = found.name;
    return {
      nextState: next,
      nextNvram,
      responses: [ok(next.verbose)],
      note: `Воспроизводится ${found.name}`,
    };
  }

  return {
    nextState: next,
    nextNvram,
    responses: [err(next, 'operation not supported', 4)],
    isError: true,
    note: 'Неизвестная или неподдерживаемая эмулятором команда',
  };
}
