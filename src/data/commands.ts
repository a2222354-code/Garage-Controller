import type { DtmfCommand } from '../types/gsm';

export const MAIN_MENU_COMMANDS: DtmfCommand[] = [
  {
    digit: '1',
    label: 'Дежурный режим 30 минут',
    description: 'Передать цифру 1',
    category: 'standby',
  },
  {
    digit: '2',
    label: 'Дежурный режим 1 час',
    description: 'Передать цифру 2',
    category: 'standby',
  },
  {
    digit: '3',
    label: 'Компьютер',
    description: 'Передать цифру 3',
    category: 'device',
  },
  {
    digit: '4',
    label: 'Кондиционер',
    description: 'Передать цифру 4',
    category: 'device',
  },
  {
    digit: '5',
    label: 'Лампа',
    description: 'Передать цифру 5',
    category: 'device',
  },
  {
    digit: '6',
    label: 'Прожектор',
    description: 'Передать цифру 6',
    category: 'device',
  },
  {
    digit: '7',
    label: 'Розетки',
    description: 'Передать цифру 7',
    category: 'device',
  },
  {
    digit: '0',
    label: 'Состояние системы',
    description: 'Передать цифру 0',
    category: 'system',
  },
  {
    digit: '*',
    label: 'Голосовое меню',
    description: 'Передать символ *',
    category: 'system',
  },
  {
    digit: '#',
    label: 'Вход по PIN-коду',
    description: 'Передать символ #',
    category: 'access',
  },
];

export const POWER_OFF_ALL_COMMAND: DtmfCommand = {
  digit: '9',
  label: 'Выключить всё',
  description: 'Передать цифру 9',
  category: 'danger',
};

export const ACCESS_MENU_COMMANDS: DtmfCommand[] = [
  {
    digit: '1',
    label: 'Открыть дверь',
    description: 'Команда открытия двери',
    category: 'access',
  },
  {
    digit: '2',
    label: 'Открыть ворота',
    description: 'Команда открытия ворот',
    category: 'access',
  },
  {
    digit: '3',
    label: 'Открыть ворота полностью',
    description: 'Команда полного открытия ворот',
    category: 'access',
  },
  {
    digit: '*',
    label: 'Сменить PIN-код',
    description: 'Переход к смене PIN',
    category: 'system',
  },
  {
    digit: '0',
    label: 'Отмена',
    description: 'Отмена текущей операции',
    category: 'system',
  },
];

export const DIALPAD_ROWS: string[][] = [
  ['1', '2', '3'],
  ['4', '5', '6'],
  ['7', '8', '9'],
  ['0'],
];

export const DEFAULT_PHONE_NUMBER = '+79001234567';

export const CALL_STATE_LABELS = {
  IDLE: 'Готов к вызову',
  DIALING: 'Вызов выполняется',
  RINGING: 'Ожидание ответа',
  ACTIVE: 'Соединение установлено',
  ENDED: 'Соединение завершено',
} as const;
