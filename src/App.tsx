/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { useCallback, useEffect, useRef, useState } from 'react';
import { TopBar } from './components/TopBar';
import { ControlPanelView } from './components/ControlPanelView';
import { Sim800View } from './components/Sim800View';
import { ProjectExplorerView } from './components/ProjectExplorerView';
import { ArchitectureView } from './components/ArchitectureView';
import { BuildGuideView } from './components/BuildGuideView';
import { DEFAULT_PHONE_NUMBER } from './data/commands';
import { downloadAndroidProjectZip } from './androidProject';
import {
  getDtmfPair,
  playDtmfTone,
  playRingbackPulse,
  speakRussianHint,
  stopRussianHint,
} from './utils/dtmfAudio';
import type {
  AppTab,
  CallLogEntry,
  CallState,
  PhoneScreen,
} from './types/gsm';

const PHONE_STORAGE_KEY = 'garage_controller_phone_v1';

function formatNow(): string {
  return new Date().toLocaleTimeString('ru-RU', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

function loadInitialPhoneNumber(): string {
  try {
    const saved = localStorage.getItem(PHONE_STORAGE_KEY);
    return saved && saved.trim() ? saved.trim() : DEFAULT_PHONE_NUMBER;
  } catch {
    return DEFAULT_PHONE_NUMBER;
  }
}

export default function App() {
  const [activeTab, setActiveTab] = useState<AppTab>('panel');
  const [isDownloading, setIsDownloading] = useState(false);

  // Single controller phone number (PIN is never saved)
  const [phoneNumber, setPhoneNumber] = useState<string>(loadInitialPhoneNumber);

  // Phone UI & Telecom state
  const [screen, setScreen] = useState<PhoneScreen>('MAIN');
  const [callState, setCallState] = useState<CallState>('IDLE');
  const [durationSeconds, setDurationSeconds] = useState(0);
  const [isSpeakerOn, setIsSpeakerOn] = useState(false);
  const [isSendingDtmf, setIsSendingDtmf] = useState(false);
  const [lastSentDigit, setLastSentDigit] = useState<string | null>(null);
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  // Only lengths are kept in memory for visual masking — never plaintext PIN digits
  const [maskedPinLength, setMaskedPinLength] = useState(0);
  const [maskedNewPinLength, setMaskedNewPinLength] = useState(0);

  // Audio settings for interactive test bench
  const [soundEnabled, setSoundEnabled] = useState(true);
  const [voiceHintsEnabled, setVoiceHintsEnabled] = useState(false);
  const [logs, setLogs] = useState<CallLogEntry[]>([]);

  const timersRef = useRef<number[]>([]);
  const dtmfLockRef = useRef(false);

  const appendLog = useCallback(
    (type: CallLogEntry['type'], message: string, detail?: string) => {
      const entry: CallLogEntry = {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        timestamp: formatNow(),
        type,
        message,
        detail,
      };
      setLogs((prev) => [entry, ...prev].slice(0, 60));
    },
    []
  );

  const clearScheduledTimers = useCallback(() => {
    timersRef.current.forEach((id) => window.clearTimeout(id));
    timersRef.current = [];
  }, []);

  const schedule = useCallback((fn: () => void, delayMs: number) => {
    const id = window.setTimeout(fn, delayMs);
    timersRef.current.push(id);
  }, []);

  useEffect(() => {
    try {
      localStorage.setItem(PHONE_STORAGE_KEY, phoneNumber);
    } catch {
      // Ignore
    }
  }, [phoneNumber]);

  useEffect(() => {
    return () => {
      clearScheduledTimers();
      stopRussianHint();
    };
  }, [clearScheduledTimers]);

  // Call duration timer while ACTIVE
  useEffect(() => {
    if (callState !== 'ACTIVE') {
      setDurationSeconds(0);
      return;
    }
    const interval = window.setInterval(() => {
      setDurationSeconds((prev) => prev + 1);
    }, 1000);
    return () => window.clearInterval(interval);
  }, [callState]);

  const finishCall = useCallback(
    (reason: string, isError = false) => {
      clearScheduledTimers();
      stopRussianHint();
      dtmfLockRef.current = false;
      setIsSendingDtmf(false);
      setLastSentDigit(null);
      setIsSpeakerOn(false);
      setMaskedPinLength(0);
      setMaskedNewPinLength(0);
      setCallState('ENDED');
      setStatusNotice(reason);
      appendLog(isError ? 'error' : 'call', reason);

      schedule(() => {
        setCallState('IDLE');
        setStatusNotice(null);
        setScreen((prev) => (prev === 'SETTINGS' ? 'SETTINGS' : 'MAIN'));
      }, 1700);
    },
    [appendLog, clearScheduledTimers, schedule]
  );

  const startCall = useCallback(() => {
    if (callState === 'DIALING' || callState === 'RINGING' || callState === 'ACTIVE') {
      return;
    }
    clearScheduledTimers();
    setMaskedPinLength(0);
    setMaskedNewPinLength(0);
    setCallState('DIALING');
    setStatusNotice(null);
    appendLog('call', 'Набор номера контроллера', phoneNumber);

    schedule(() => {
      setCallState('RINGING');
      if (soundEnabled) playRingbackPulse();
      appendLog('call', 'Ожидание ответа (ввод PIN уже доступен)');

      schedule(() => {
        setCallState('ACTIVE');
        setStatusNotice('Линия открыта');
        appendLog('call', 'Соединение установлено (GSM)');
        if (voiceHintsEnabled) {
          speakRussianHint('Соединение установлено. Выберите команду.');
        }
      }, 1800);
    }, 750);
  }, [
    appendLog,
    callState,
    clearScheduledTimers,
    phoneNumber,
    schedule,
    soundEnabled,
    voiceHintsEnabled,
  ]);

  const dispatchDtmf = useCallback(
    (
      digit: string,
      options: { masked: boolean; allowBeforeAnswer?: boolean; onSent?: () => void }
    ) => {
      const canSend = options.allowBeforeAnswer
        ? callState === 'DIALING' || callState === 'RINGING' || callState === 'ACTIVE'
        : callState === 'ACTIVE';

      if (!canSend) {
        setStatusNotice('Нет активного соединения');
        appendLog('warning', 'DTMF заблокирован: нет соединения');
        return;
      }
      if (dtmfLockRef.current) {
        return;
      }

      dtmfLockRef.current = true;
      setIsSendingDtmf(true);
      setLastSentDigit(digit);

      if (soundEnabled) {
        playDtmfTone(digit, 1250);
      }

      const pair = getDtmfPair(digit);
      if (options.masked) {
        const earlySuffix = callState !== 'ACTIVE' ? ' (до ответа)' : '';
        appendLog(
          'pin_masked',
          `Передана цифра PIN: ●${earlySuffix}`,
          'значение не сохраняется'
        );
      } else {
        appendLog(
          'dtmf',
          `Отправлен DTMF: ${digit}`,
          pair ? `${pair[0]} + ${pair[1]} Гц` : undefined
        );
      }

      schedule(() => {
        dtmfLockRef.current = false;
        setIsSendingDtmf(false);
        setLastSentDigit(null);
      }, 1450);

      options.onSent?.();
    },
    [appendLog, callState, schedule, soundEnabled]
  );

  const handleMainCommand = useCallback(
    (digit: string) => {
      // # opens PIN entry immediately — even before the controller formally answers
      if (digit === '#') {
        if (callState === 'IDLE' || callState === 'ENDED') {
          startCall();
          setMaskedPinLength(0);
          setScreen('PIN_ENTRY');
          setStatusNotice('Слушайте динамик');
          return;
        }
        if (callState === 'DIALING' || callState === 'RINGING') {
          setMaskedPinLength(0);
          setScreen('PIN_ENTRY');
          setStatusNotice('Ввод PIN до ответа');
          return;
        }
      }

      if (callState === 'IDLE' || callState === 'ENDED') {
        startCall();
        setStatusNotice('После ответа нажмите кнопку ещё раз');
        return;
      }
      if (callState !== 'ACTIVE') {
        setStatusNotice('Ожидание ответа контроллера');
        return;
      }

      dispatchDtmf(digit, {
        masked: false,
        onSent: () => {
          setStatusNotice(`Отправлен DTMF: ${digit}`);
          if (digit === '#') {
            setMaskedPinLength(0);
            setScreen('PIN_ENTRY');
            if (voiceHintsEnabled) {
              speakRussianHint('Введите PIN-код.');
            }
          }
        },
      });
    },
    [callState, dispatchDtmf, startCall, voiceHintsEnabled]
  );

  const handlePinDigit = useCallback(
    (digit: string) => {
      // Enabled during DIALING, RINGING, and ACTIVE — user tracks voice response in speaker
      dispatchDtmf(digit, {
        masked: true,
        allowBeforeAnswer: true,
        onSent: () => {
          setMaskedPinLength((prev) => prev + 1);
          setStatusNotice('Цифра передана контроллеру');
        },
      });
    },
    [dispatchDtmf]
  );

  const handleOpenAccessMenu = useCallback(() => {
    setMaskedPinLength(0);
    setScreen('ACCESS_MENU');
    setStatusNotice('Меню доступа');
  }, []);

  const handleAccessCommand = useCallback(
    (digit: string) => {
      dispatchDtmf(digit, {
        masked: false,
        onSent: () => {
          if (digit === '*') {
            setMaskedNewPinLength(0);
            setScreen('PIN_CHANGE');
            setStatusNotice('Смена PIN-кода');
            if (voiceHintsEnabled) {
              speakRussianHint('Введите новый PIN-код.');
            }
          } else if (digit === '0') {
            setScreen('MAIN');
            setStatusNotice('Отмена (0)');
          } else {
            setStatusNotice(`Отправлен DTMF: ${digit}`);
          }
        },
      });
    },
    [dispatchDtmf, voiceHintsEnabled]
  );

  const handlePinChangeDigit = useCallback(
    (digit: string) => {
      dispatchDtmf(digit, {
        masked: true,
        onSent: () => {
          setMaskedNewPinLength((prev) => prev + 1);
          setStatusNotice('Цифра нового PIN передана');
        },
      });
    },
    [dispatchDtmf]
  );

  const handleSimulateVoicePrompt = useCallback(
    (text: string) => {
      appendLog('voice', `Голосовой ответ ПМ01: «${text}»`);
      setStatusNotice(text);
      if (voiceHintsEnabled) {
        speakRussianHint(text);
      }
    },
    [appendLog, voiceHintsEnabled]
  );

  const handleSavePhoneNumber = useCallback(
    (newPhone: string) => {
      setPhoneNumber(newPhone);
      appendLog('call', 'Номер контроллера обновлён', newPhone);
    },
    [appendLog]
  );

  const handleDownloadZip = useCallback(async () => {
    setIsDownloading(true);
    try {
      await downloadAndroidProjectZip();
    } finally {
      setIsDownloading(false);
    }
  }, []);

  return (
    <div className="flex min-h-screen flex-col bg-[#F4F6F8] text-[#0F172A]">
      <TopBar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        onDownloadZip={handleDownloadZip}
        isDownloading={isDownloading}
      />

      <main className="flex-1">
        {activeTab === 'panel' && (
          <ControlPanelView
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
            logs={logs}
            soundEnabled={soundEnabled}
            voiceHintsEnabled={voiceHintsEnabled}
            onToggleSound={() => setSoundEnabled((prev) => !prev)}
            onToggleVoiceHints={() =>
              setVoiceHintsEnabled((prev) => {
                if (prev) stopRussianHint();
                return !prev;
              })
            }
            onStartCall={startCall}
            onHangUp={() => finishCall('Соединение завершено')}
            onToggleSpeaker={() => setIsSpeakerOn((prev) => !prev)}
            onNavigate={setScreen}
            onMainCommand={handleMainCommand}
            onPinDigit={handlePinDigit}
            onOpenAccessMenu={handleOpenAccessMenu}
            onAccessCommand={handleAccessCommand}
            onPinChangeDigit={handlePinChangeDigit}
            onSavePhoneNumber={handleSavePhoneNumber}
            onClearLogs={() => setLogs([])}
            onSimulateVoicePrompt={handleSimulateVoicePrompt}
            onSimulateCallDrop={() => finishCall('Обрыв связи', true)}
          />
        )}

        {activeTab === 'sim800' && <Sim800View />}

        {activeTab === 'project' && (
          <ProjectExplorerView
            onDownloadZip={handleDownloadZip}
            isDownloading={isDownloading}
          />
        )}

        {activeTab === 'architecture' && <ArchitectureView />}

        {activeTab === 'build' && (
          <BuildGuideView
            onDownloadZip={handleDownloadZip}
            isDownloading={isDownloading}
          />
        )}
      </main>

      <footer className="border-t border-[#E2E8F0] bg-white">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-2 px-4 py-4 text-xs text-[#64748B] sm:px-6">
          <span>Garage Controller — интерфейс для ОВЕН ПМ01 / SIM800</span>
          <span>Логика ПЛК и проверка PIN остаются на стороне контроллера</span>
        </div>
      </footer>
    </div>
  );
}
