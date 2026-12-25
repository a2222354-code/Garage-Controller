import { useEffect, useState } from 'react';
import {
  Phone,
  PhoneOff,
  Volume2,
  VolumeX,
  Grid3X3,
  Settings,
  ArrowLeft,
} from 'lucide-react';
import {
  ACCESS_MENU_COMMANDS,
  CALL_STATE_LABELS,
  DIALPAD_ROWS,
  MAIN_MENU_COMMANDS,
  POWER_OFF_ALL_COMMAND,
} from '../data/commands';
import type { CallState, PhoneScreen } from '../types/gsm';

interface PhoneSimulatorProps {
  screen: PhoneScreen;
  callState: CallState;
  durationSeconds: number;
  isSpeakerOn: boolean;
  isSendingDtmf: boolean;
  lastSentDigit: string | null;
  statusNotice: string | null;
  maskedPinLength: number;
  maskedNewPinLength: number;
  phoneNumber: string;
  onStartCall: () => void;
  onHangUp: () => void;
  onToggleSpeaker: () => void;
  onNavigate: (screen: PhoneScreen) => void;
  onMainCommand: (digit: string) => void;
  onPinDigit: (digit: string) => void;
  onOpenAccessMenu: () => void;
  onAccessCommand: (digit: string) => void;
  onPinChangeDigit: (digit: string) => void;
  onSavePhoneNumber: (phoneNumber: string) => void;
}

function formatDuration(totalSeconds: number): string {
  const mins = Math.floor(totalSeconds / 60);
  const secs = totalSeconds % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export function PhoneSimulator({
  screen,
  callState,
  durationSeconds,
  isSpeakerOn,
  isSendingDtmf,
  lastSentDigit,
  statusNotice,
  maskedPinLength,
  maskedNewPinLength,
  phoneNumber,
  onStartCall,
  onHangUp,
  onToggleSpeaker,
  onNavigate,
  onMainCommand,
  onPinDigit,
  onOpenAccessMenu,
  onAccessCommand,
  onPinChangeDigit,
  onSavePhoneNumber,
}: PhoneSimulatorProps) {
  const [phoneInput, setPhoneInput] = useState(phoneNumber);
  const [savedNotice, setSavedNotice] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setPhoneInput(phoneNumber);
  }, [phoneNumber]);

  const inCall =
    callState === 'DIALING' || callState === 'RINGING' || callState === 'ACTIVE';
  const isActive = callState === 'ACTIVE';

  const bannerTone =
    callState === 'ACTIVE'
      ? 'bg-[#F0FDF4] border-[#BBF7D0]'
      : callState === 'DIALING' || callState === 'RINGING'
        ? 'bg-[#FFFBEB] border-[#FDE68A]'
        : callState === 'ENDED'
          ? 'bg-[#FEF2F2] border-[#FECACA]'
          : 'bg-[#FFFFFF] border-[#E2E8F0]';

  const stateTextColor =
    callState === 'ACTIVE'
      ? 'text-[#15803D]'
      : callState === 'DIALING' || callState === 'RINGING'
        ? 'text-[#B45309]'
        : callState === 'ENDED'
          ? 'text-[#B91C1C]'
          : 'text-[#475569]';

  const handlePhoneSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanPhone = phoneInput.trim();
    if (!cleanPhone) {
      setFormError('Укажите номер телефона контроллера.');
      setSavedNotice(false);
      return;
    }
    setFormError(null);
    onSavePhoneNumber(cleanPhone);
    setSavedNotice(true);
  };

  return (
    <div className="mx-auto w-full max-w-[390px] overflow-hidden rounded-[28px] border border-[#CBD5E1] bg-[#F4F6F8] shadow-sm">
      {/* Subtle Android-style top bar */}
      <div className="flex h-7 items-center justify-between bg-[#0F172A] px-5 text-[11px] font-medium text-[#E2E8F0]">
        <span className="tabular-nums">GSM</span>
        <span>Android Telecom</span>
      </div>

      {/* Call state & single controller phone number header */}
      <div className={`border-b px-4 py-3.5 transition-colors duration-150 ${bannerTone}`}>
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h2 className="truncate text-[15px] font-semibold text-[#0F172A]">
              Garage Controller
            </h2>
            <p className="mt-0.5 font-mono text-xs text-[#475569] tabular-nums">
              {phoneNumber || 'Номер не задан'}
            </p>
          </div>
          {isActive && (
            <span className="shrink-0 font-mono text-sm font-semibold text-[#15803D] tabular-nums">
              {formatDuration(durationSeconds)}
            </span>
          )}
        </div>

        <div className="mt-2 flex items-center justify-between gap-2 text-xs font-medium">
          <span className={stateTextColor}>
            {isSendingDtmf && lastSentDigit
              ? `Передача DTMF: ${screen === 'PIN_ENTRY' || screen === 'PIN_CHANGE' ? '●' : lastSentDigit}`
              : CALL_STATE_LABELS[callState]}
          </span>
          {statusNotice && (
            <span className="truncate text-[#475569]">{statusNotice}</span>
          )}
        </div>

        <div className="mt-3">
          {inCall ? (
            <div className="grid grid-cols-2 gap-2.5">
              <button
                type="button"
                onClick={onToggleSpeaker}
                className={`inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl border px-3 py-2 text-xs font-semibold transition-colors ${
                  isSpeakerOn
                    ? 'border-[#1D4ED8] bg-[#EFF6FF] text-[#1D4ED8]'
                    : 'border-[#CBD5E1] bg-white text-[#0F172A] hover:bg-[#F8FAFC]'
                }`}
              >
                {isSpeakerOn ? (
                  <Volume2 className="h-4 w-4" aria-hidden="true" />
                ) : (
                  <VolumeX className="h-4 w-4" aria-hidden="true" />
                )}
                <span className="whitespace-nowrap">
                  {isSpeakerOn ? 'Громкая: вкл' : 'Динамик'}
                </span>
              </button>

              <button
                type="button"
                onClick={onHangUp}
                className="inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl bg-[#B91C1C] px-3 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#991B1B]"
              >
                <PhoneOff className="h-4 w-4" aria-hidden="true" />
                <span className="whitespace-nowrap">Завершить</span>
              </button>
            </div>
          ) : (
            <button
              type="button"
              onClick={onStartCall}
              className="inline-flex min-h-[44px] w-full items-center justify-center gap-2 rounded-xl bg-[#1D4ED8] px-4 py-2 text-sm font-semibold text-white transition-colors hover:bg-[#1E40AF]"
            >
              <Phone className="h-4 w-4" aria-hidden="true" />
              <span>Позвонить на контроллер</span>
            </button>
          )}
        </div>
      </div>

      {/* Screen body */}
      <div className="min-h-[470px] px-4 py-4">
        {screen === 'MAIN' && (
          <div className="space-y-2.5">
            <div className="grid grid-cols-2 gap-2.5">
              {MAIN_MENU_COMMANDS.map((cmd) => (
                <button
                  key={cmd.digit}
                  type="button"
                  disabled={isSendingDtmf}
                  onClick={() => onMainCommand(cmd.digit)}
                  className="flex min-h-[70px] flex-col items-start justify-between rounded-xl border border-[#CBD5E1] bg-white px-3 py-2.5 text-left transition-transform duration-100 hover:border-[#94A3B8] hover:bg-[#F8FAFC] active:scale-[0.98] disabled:opacity-60"
                >
                  <span className="font-mono text-base font-semibold text-[#1D4ED8]">
                    {cmd.digit}
                  </span>
                  <span className="text-[12.5px] font-medium leading-tight text-[#0F172A]">
                    {cmd.label}
                  </span>
                </button>
              ))}
            </div>

            <button
              type="button"
              disabled={isSendingDtmf}
              onClick={() => onMainCommand(POWER_OFF_ALL_COMMAND.digit)}
              className="mt-1 flex min-h-[54px] w-full items-center justify-center gap-2.5 rounded-xl bg-[#B91C1C] px-4 py-3 text-sm font-semibold text-white transition-transform duration-100 hover:bg-[#991B1B] active:scale-[0.98] disabled:opacity-60"
            >
              <span className="font-mono text-base">9</span>
              <span aria-hidden="true">·</span>
              <span>{POWER_OFF_ALL_COMMAND.label}</span>
            </button>

            <p className="pt-1 text-center text-[11.5px] text-[#64748B]">
              {isActive
                ? 'Нажатие отправляет DTMF в активный GSM-вызов.'
                : 'Нажмите # для вызова и немедленного перехода к вводу PIN.'}
            </p>
          </div>
        )}

        {screen === 'PIN_ENTRY' && (
          <div className="flex h-full flex-col gap-3">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-base font-semibold text-[#0F172A]">
                Вход по PIN-коду
              </h3>
              <button
                type="button"
                onClick={() => onNavigate('MAIN')}
                className="inline-flex items-center gap-1 text-xs font-medium text-[#475569] hover:text-[#0F172A]"
              >
                <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Назад</span>
              </button>
            </div>
            <p className="text-xs leading-relaxed text-[#475569]">
              Ввод доступен до ответа контроллера — ориентируйтесь на голосовой
              ответ в динамике. Каждая цифра сразу уходит отдельным DTMF без #.
            </p>

            <div className="flex h-14 items-center justify-center rounded-xl border border-[#CBD5E1] bg-white px-4">
              {maskedPinLength === 0 ? (
                <span className="text-xs text-[#64748B]">
                  Ожидание ввода цифр
                </span>
              ) : (
                <span className="font-mono text-2xl tracking-[0.35em] text-[#0F172A]">
                  {'●'.repeat(maskedPinLength)}
                </span>
              )}
            </div>

            <div className="space-y-2.5">
              {DIALPAD_ROWS.map((row, idx) => (
                <div
                  key={idx}
                  className={
                    row.length === 1
                      ? 'flex justify-center'
                      : 'grid grid-cols-3 gap-2.5'
                  }
                >
                  {row.map((digit) => (
                    <button
                      key={digit}
                      type="button"
                      disabled={!inCall || isSendingDtmf}
                      onClick={() => onPinDigit(digit)}
                      className={`min-h-[58px] rounded-xl border border-[#CBD5E1] bg-white font-mono text-xl font-semibold text-[#0F172A] transition-transform duration-100 hover:bg-[#F8FAFC] active:scale-[0.97] disabled:opacity-45 ${
                        row.length === 1 ? 'w-[calc((100%-20px)/3)]' : 'w-full'
                      }`}
                    >
                      {digit}
                    </button>
                  ))}
                </div>
              ))}
            </div>

            <button
              type="button"
              onClick={onOpenAccessMenu}
              className="mt-1 min-h-[44px] w-full rounded-xl bg-[#1D4ED8] px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#1E40AF]"
            >
              Перейти в меню доступа (после голосового ответа)
            </button>
          </div>
        )}

        {screen === 'ACCESS_MENU' && (
          <div className="space-y-2.5">
            <div className="mb-1 flex items-center justify-between gap-2">
              <h3 className="text-base font-semibold text-[#0F172A]">
                Меню после авторизации
              </h3>
              <button
                type="button"
                onClick={() => onNavigate('MAIN')}
                className="inline-flex items-center gap-1 text-xs font-medium text-[#475569] hover:text-[#0F172A]"
              >
                <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                <span>К меню</span>
              </button>
            </div>
            <p className="pb-1 text-xs text-[#475569]">
              Крупные кнопки управления доступом после проверки PIN на стороне
              ПЛК.
            </p>

            {ACCESS_MENU_COMMANDS.map((cmd) => (
              <button
                key={cmd.digit}
                type="button"
                disabled={!isActive || isSendingDtmf}
                onClick={() => onAccessCommand(cmd.digit)}
                className="flex min-h-[58px] w-full items-center gap-4 rounded-xl border border-[#CBD5E1] bg-white px-4 py-3 text-left transition-transform duration-100 hover:border-[#94A3B8] hover:bg-[#F8FAFC] active:scale-[0.98] disabled:opacity-45"
              >
                <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-[#EFF6FF] font-mono text-base font-semibold text-[#1D4ED8]">
                  {cmd.digit}
                </span>
                <span className="min-w-0">
                  <span className="block text-sm font-semibold text-[#0F172A]">
                    {cmd.label}
                  </span>
                  <span className="block text-xs text-[#64748B]">
                    {cmd.description}
                  </span>
                </span>
              </button>
            ))}
          </div>
        )}

        {screen === 'PIN_CHANGE' && (
          <div className="flex h-full flex-col gap-3">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-base font-semibold text-[#0F172A]">
                Смена PIN-кода
              </h3>
              <button
                type="button"
                onClick={() => onNavigate('ACCESS_MENU')}
                className="inline-flex items-center gap-1 text-xs font-medium text-[#475569] hover:text-[#0F172A]"
              >
                <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Назад</span>
              </button>
            </div>
            <p className="text-xs leading-relaxed text-[#475569]">
              Следуйте голосовым подсказкам: «Введите новый PIN-код» и
              «Повторите PIN-код». Совпадение проверяет контроллер.
            </p>

            <div className="flex h-14 items-center justify-center rounded-xl border border-[#CBD5E1] bg-white px-4">
              {maskedNewPinLength === 0 ? (
                <span className="text-xs text-[#64748B]">
                  Введите цифры нового PIN
                </span>
              ) : (
                <span className="font-mono text-2xl tracking-[0.35em] text-[#0F172A]">
                  {'●'.repeat(maskedNewPinLength)}
                </span>
              )}
            </div>

            <div className="space-y-2.5">
              {DIALPAD_ROWS.map((row, idx) => (
                <div
                  key={idx}
                  className={
                    row.length === 1
                      ? 'flex justify-center'
                      : 'grid grid-cols-3 gap-2.5'
                  }
                >
                  {row.map((digit) => (
                    <button
                      key={digit}
                      type="button"
                      disabled={!isActive || isSendingDtmf}
                      onClick={() => onPinChangeDigit(digit)}
                      className={`min-h-[58px] rounded-xl border border-[#CBD5E1] bg-white font-mono text-xl font-semibold text-[#0F172A] transition-transform duration-100 hover:bg-[#F8FAFC] active:scale-[0.97] disabled:opacity-45 ${
                        row.length === 1 ? 'w-[calc((100%-20px)/3)]' : 'w-full'
                      }`}
                    >
                      {digit}
                    </button>
                  ))}
                </div>
              ))}
            </div>

            <button
              type="button"
              onClick={() => onNavigate('ACCESS_MENU')}
              className="mt-1 min-h-[44px] w-full rounded-xl border border-[#CBD5E1] bg-white px-4 py-2 text-xs font-semibold text-[#0F172A] transition-colors hover:bg-[#F8FAFC]"
            >
              Вернуться в меню доступа
            </button>
          </div>
        )}

        {screen === 'SETTINGS' && (
          <div className="space-y-4">
            <div>
              <h3 className="text-base font-semibold text-[#0F172A]">
                Настройки
              </h3>
              <p className="mt-1 text-xs leading-relaxed text-[#64748B]">
                Укажите номер SIM-карты контроллера ОВЕН ПМ01 / SIM800. PIN-код
                не сохраняется и не записывается в журналы.
              </p>
            </div>

            <form
              onSubmit={handlePhoneSubmit}
              className="space-y-3 rounded-xl border border-[#CBD5E1] bg-white p-4"
            >
              <label className="block space-y-1.5">
                <span className="text-xs font-semibold text-[#0F172A]">
                  Номер телефона контроллера
                </span>
                <input
                  type="tel"
                  value={phoneInput}
                  onChange={(e) => {
                    setPhoneInput(e.target.value);
                    setSavedNotice(false);
                  }}
                  placeholder="+79001234567"
                  className="w-full rounded-lg border border-[#CBD5E1] px-3 py-2.5 font-mono text-sm text-[#0F172A] placeholder:text-[#94A3B8] focus:border-[#1D4ED8] focus:outline-none"
                />
              </label>

              {formError && (
                <p className="text-xs text-[#B91C1C]">{formError}</p>
              )}

              <button
                type="submit"
                className="min-h-[44px] w-full rounded-lg bg-[#1D4ED8] px-4 py-2 text-sm font-semibold text-white transition-colors hover:bg-[#1E40AF]"
              >
                Сохранить номер
              </button>

              {savedNotice && (
                <p className="text-center text-xs font-medium text-[#15803D]">
                  Номер сохранён
                </p>
              )}
            </form>
          </div>
        )}
      </div>

      {/* Bottom app navigation bar */}
      <div className="grid grid-cols-2 border-t border-[#E2E8F0] bg-white">
        <button
          type="button"
          onClick={() => onNavigate('MAIN')}
          className={`flex min-h-[56px] flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
            screen !== 'SETTINGS' ? 'text-[#1D4ED8]' : 'text-[#64748B] hover:text-[#0F172A]'
          }`}
        >
          <Grid3X3 className="h-4.5 w-4.5" aria-hidden="true" />
          <span>Управление</span>
        </button>
        <button
          type="button"
          onClick={() => onNavigate('SETTINGS')}
          className={`flex min-h-[56px] flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
            screen === 'SETTINGS' ? 'text-[#1D4ED8]' : 'text-[#64748B] hover:text-[#0F172A]'
          }`}
        >
          <Settings className="h-4.5 w-4.5" aria-hidden="true" />
          <span>Настройки</span>
        </button>
      </div>
    </div>
  );
}
