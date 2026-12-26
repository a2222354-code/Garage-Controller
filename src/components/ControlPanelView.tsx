import { Volume2, VolumeX, RotateCcw } from 'lucide-react';
import { PhoneSimulator } from './PhoneSimulator';
import type {
  CallLogEntry,
  CallState,
  PhoneScreen,
} from '../types/gsm';

interface ControlPanelViewProps {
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
  logs: CallLogEntry[];
  soundEnabled: boolean;
  voiceHintsEnabled: boolean;
  onToggleSound: () => void;
  onToggleVoiceHints: () => void;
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
  onClearLogs: () => void;
  onSimulateVoicePrompt: (text: string) => void;
  onSimulateCallDrop: () => void;
}

export function ControlPanelView({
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
  logs,
  soundEnabled,
  voiceHintsEnabled,
  onToggleSound,
  onToggleVoiceHints,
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
  onClearLogs,
  onSimulateVoicePrompt,
  onSimulateCallDrop,
}: ControlPanelViewProps) {
  const isActive = callState === 'ACTIVE';

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6">
      <div className="mb-8 flex flex-col gap-3 border-b border-[#E2E8F0] pb-6 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#0F172A] sm:text-[28px]">
            Интерактивный прототип Garage Controller
          </h1>
          <p className="mt-1.5 max-w-2xl text-sm leading-relaxed text-[#475569]">
            Воспроизводит логику экранов Android-приложения для контроллера ОВЕН
            ПМ01 / SIM800: один номер телефона, ввод PIN до ответа контроллера
            (по голосовому сигналу в динамике) и отправка DTMF.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs text-[#475569]">
          <span>Kotlin</span>
          <span aria-hidden="true">·</span>
          <span>Jetpack Compose</span>
          <span aria-hidden="true">·</span>
          <span>Telecom InCallService</span>
        </div>
      </div>

      <div className="grid items-start gap-8 lg:grid-cols-[410px_1fr]">
        {/* Interactive Android device preview */}
        <div>
          <PhoneSimulator
            screen={screen}
            callState={callState}
            durationSeconds={durationSeconds}
            isSpeakerOn={isSpeakerOn}
            isSendingDtmf={isSendingDtmf}
            lastSentDigit={lastSentDigit}
            statusNotice={statusNotice}
            maskedPinLength={maskedPinLength}
            maskedNewPinLength={maskedNewPinLength}
            phoneNumber={phoneNumber}
            onStartCall={onStartCall}
            onHangUp={onHangUp}
            onToggleSpeaker={onToggleSpeaker}
            onNavigate={onNavigate}
            onMainCommand={onMainCommand}
            onPinDigit={onPinDigit}
            onOpenAccessMenu={onOpenAccessMenu}
            onAccessCommand={onAccessCommand}
            onPinChangeDigit={onPinChangeDigit}
            onSavePhoneNumber={onSavePhoneNumber}
          />
        </div>

        {/* Right workbench: DTMF event log + test bench controls */}
        <div className="space-y-6">
          {/* Audio & test bench controls */}
          <section className="rounded-xl border border-[#E2E8F0] bg-white p-5">
            <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#E2E8F0] pb-4">
              <div>
                <h2 className="text-base font-semibold text-[#0F172A]">
                  Стенд проверки сценариев звонка
                </h2>
                <p className="mt-0.5 text-xs text-[#475569]">
                  Внешний симулятор ответов ПМ01 — приложение само не проверяет
                  PIN и не хранит состояния устройств.
                </p>
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={onToggleSound}
                  className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors ${
                    soundEnabled
                      ? 'border-[#1D4ED8] bg-[#EFF6FF] text-[#1D4ED8]'
                      : 'border-[#CBD5E1] bg-white text-[#475569] hover:text-[#0F172A]'
                  }`}
                >
                  {soundEnabled ? (
                    <Volume2 className="h-3.5 w-3.5" aria-hidden="true" />
                  ) : (
                    <VolumeX className="h-3.5 w-3.5" aria-hidden="true" />
                  )}
                  <span className="whitespace-nowrap">Тон DTMF</span>
                </button>
                <button
                  type="button"
                  onClick={onToggleVoiceHints}
                  className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors ${
                    voiceHintsEnabled
                      ? 'border-[#1D4ED8] bg-[#EFF6FF] text-[#1D4ED8]'
                      : 'border-[#CBD5E1] bg-white text-[#475569] hover:text-[#0F172A]'
                  }`}
                >
                  <span className="whitespace-nowrap">
                    Озвучка ответов
                  </span>
                </button>
              </div>
            </div>

            <div className="mt-4 flex flex-wrap gap-2">
              <button
                type="button"
                disabled={!isActive}
                onClick={() => {
                  onSimulateVoicePrompt('Авторизация подтверждена. Меню доступа.');
                  onOpenAccessMenu();
                }}
                className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-45"
              >
                Ответ ПМ01: PIN принят
              </button>
              <button
                type="button"
                disabled={!isActive}
                onClick={() => onSimulateVoicePrompt('Введите новый PIN-код.')}
                className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-45"
              >
                «Введите новый PIN-код»
              </button>
              <button
                type="button"
                disabled={!isActive}
                onClick={() => onSimulateVoicePrompt('Повторите PIN-код.')}
                className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-45"
              >
                «Повторите PIN-код»
              </button>
              <button
                type="button"
                disabled={!isActive}
                onClick={() => onSimulateVoicePrompt('PIN-код изменён.')}
                className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-45"
              >
                «PIN-код изменён»
              </button>
              <button
                type="button"
                disabled={!isActive}
                onClick={() => onSimulateVoicePrompt('Ошибка.')}
                className="rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-xs font-medium text-[#0F172A] transition-colors hover:bg-[#F8FAFC] disabled:opacity-45"
              >
                «Ошибка»
              </button>
              <button
                type="button"
                disabled={callState === 'IDLE' || callState === 'ENDED'}
                onClick={onSimulateCallDrop}
                className="rounded-lg border border-[#FECACA] bg-[#FEF2F2] px-3 py-2 text-xs font-medium text-[#B91C1C] transition-colors hover:bg-[#FEE2E2] disabled:opacity-45"
              >
                Имитировать обрыв связи
              </button>
            </div>
          </section>

          {/* Event & DTMF log */}
          <section className="rounded-xl border border-[#E2E8F0] bg-white">
            <div className="flex items-center justify-between border-b border-[#E2E8F0] px-5 py-3.5">
              <div>
                <h2 className="text-base font-semibold text-[#0F172A]">
                  Журнал вызова и DTMF-сигналов
                </h2>
                <p className="text-xs text-[#64748B]">
                  Цифры PIN-кода маскируются (●) и никогда не сохраняются в
                  открытом виде.
                </p>
              </div>
              <button
                type="button"
                onClick={onClearLogs}
                disabled={logs.length === 0}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#CBD5E1] px-2.5 py-1.5 text-xs font-medium text-[#475569] hover:text-[#0F172A] disabled:opacity-40"
              >
                <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Очистить</span>
              </button>
            </div>

            <div className="code-scroll max-h-[340px] divide-y divide-[#F1F5F9] overflow-y-auto px-5">
              {logs.length === 0 ? (
                <div className="py-10 text-center text-sm text-[#64748B]">
                  Нажмите «Позвонить на контроллер» или выберите команду на
                  экране смартфона.
                </div>
              ) : (
                logs.map((entry) => (
                  <div
                    key={entry.id}
                    className="flex items-baseline justify-between gap-4 py-2.5 text-xs"
                  >
                    <div className="min-w-0">
                      <span
                        className={`font-medium ${
                          entry.type === 'error'
                            ? 'text-[#B91C1C]'
                            : entry.type === 'voice'
                              ? 'text-[#15803D]'
                              : entry.type === 'dtmf' || entry.type === 'pin_masked'
                                ? 'text-[#1D4ED8]'
                                : 'text-[#0F172A]'
                        }`}
                      >
                        {entry.message}
                      </span>
                      {entry.detail && (
                        <span className="ml-2 font-mono text-[11px] text-[#64748B]">
                          {entry.detail}
                        </span>
                      )}
                    </div>
                    <span className="shrink-0 font-mono text-[11px] text-[#64748B] tabular-nums">
                      {entry.timestamp}
                    </span>
                  </div>
                ))
              )}
            </div>
          </section>

          {/* Compact quick checklist */}
          <section className="grid gap-4 border-t border-[#E2E8F0] pt-5 sm:grid-cols-3">
            <div>
              <div className="text-xs font-semibold text-[#0F172A]">
                Без интернета и VoIP
              </div>
              <p className="mt-1 text-xs leading-relaxed text-[#475569]">
                Только штатный сотовый GSM-вызов и передача тональных посылок в
                аудиоканале оператора.
              </p>
            </div>
            <div>
              <div className="text-xs font-semibold text-[#0F172A]">
                Защита от повтора
              </div>
              <p className="mt-1 text-xs leading-relaxed text-[#475569]">
                Блокировка повторного нажатия на время передачи тона (1250 мс +
                200 мс защитной паузы).
              </p>
            </div>
            <div>
              <div className="text-xs font-semibold text-[#0F172A]">
                Сброс при обрыве
              </div>
              <p className="mt-1 text-xs leading-relaxed text-[#475569]">
                После завершения вызова временное состояние и маска PIN
                очищаются автоматически.
              </p>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
}
