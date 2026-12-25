import { useState, useEffect } from 'react';
import { Download, Copy, Check } from 'lucide-react';

interface BuildGuideViewProps {
  onDownloadZip: () => void;
  isDownloading: boolean;
}

const CHECKLIST_STORAGE_KEY = 'gsm_controller_test_checklist_v1';

const DEVICE_TEST_ITEMS = [
  {
    id: 'role',
    label: 'Установить APK и выдать роль «Приложение телефона по умолчанию» (ROLE_DIALER).',
  },
  {
    id: 'permissions',
    label: 'Подтвердить разрешения CALL_PHONE и READ_PHONE_STATE.',
  },
  {
    id: 'profile',
    label: 'Добавить номер SIM-карты модема ОВЕН ПМ01 / SIM800 в разделе настроек.',
  },
  {
    id: 'states',
    label: 'Проверить переходы: «Вызов выполняется» → «Ожидание ответа» → «Соединение установлено».',
  },
  {
    id: 'audio',
    label: 'Убедиться, что голосовые сообщения контроллера слышны и работает громкая связь.',
  },
  {
    id: 'dtmf',
    label: 'Проверить распознавание DTMF 1–7, 9, 0, *, # модулем SIM800.',
  },
  {
    id: 'debounce',
    label: 'Проверить отсутствие двойного срабатывания при быстром повторном нажатии.',
  },
  {
    id: 'pin',
    label: 'Проверить сценарий входа по PIN (#) и смены PIN (*) без автоматического #.',
  },
  {
    id: 'drop',
    label: 'Проверить сброс временного состояния при обрыве связи и завершении звонка.',
  },
];

export function BuildGuideView({
  onDownloadZip,
  isDownloading,
}: BuildGuideViewProps) {
  const [copiedCmd, setCopiedCmd] = useState<string | null>(null);
  const [checked, setChecked] = useState<Record<string, boolean>>(() => {
    try {
      const raw = localStorage.getItem(CHECKLIST_STORAGE_KEY);
      return raw ? JSON.parse(raw) : {};
    } catch {
      return {};
    }
  });

  useEffect(() => {
    try {
      localStorage.setItem(CHECKLIST_STORAGE_KEY, JSON.stringify(checked));
    } catch {
      // Ignore storage errors
    }
  }, [checked]);

  const copyCommand = async (id: string, cmd: string) => {
    try {
      await navigator.clipboard.writeText(cmd);
      setCopiedCmd(id);
      setTimeout(() => setCopiedCmd(null), 1500);
    } catch {
      // Ignore
    }
  };

  const completedCount = DEVICE_TEST_ITEMS.filter((item) => checked[item.id]).length;

  return (
    <div className="mx-auto max-w-7xl space-y-8 px-4 py-8 sm:px-6">
      <div className="flex flex-col gap-4 border-b border-[#E2E8F0] pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#0F172A] sm:text-[28px]">
            Сборка APK и проверка на смартфоне
          </h1>
          <p className="mt-1.5 max-w-2xl text-sm leading-relaxed text-[#475569]">
            В этой веб-среде не установлен Android SDK и JDK 17, поэтому готовый
            бинарный APK здесь не компилируется. Ниже — архив полного Android
            Studio проекта и два способа получить APK.
          </p>
        </div>
        <button
          type="button"
          onClick={onDownloadZip}
          disabled={isDownloading}
          className="inline-flex shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-lg bg-[#0F172A] px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-[#1E293B] disabled:opacity-60"
        >
          <Download className="h-4 w-4" aria-hidden="true" />
          <span>
            {isDownloading ? 'Сборка архива…' : 'Скачать проект (.zip)'}
          </span>
        </button>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <section className="rounded-xl border border-[#E2E8F0] bg-white p-6">
          <h2 className="text-base font-semibold text-[#0F172A]">
            01. Сборка в Android Studio (локально)
          </h2>
          <ol className="mt-3 space-y-2.5 text-sm text-[#334155]">
            <li>1. Скачайте и распакуйте архив <span className="font-mono text-xs">GarageController-AndroidStudio.zip</span>.</li>
            <li>2. Откройте папку <span className="font-mono text-xs">GarageController-Android</span> в Android Studio Ladybug (2024.2+) или новее.</li>
            <li>3. Убедитесь, что выбраны JDK 17 и Android SDK 35, дождитесь синхронизации Gradle.</li>
            <li>4. Выполните сборку через меню <span className="font-mono text-xs">Build → Build APK(s)</span> или командой в терминале:</li>
          </ol>

          <div className="mt-4 flex items-center justify-between gap-3 rounded-lg bg-[#0F172A] px-4 py-3 font-mono text-xs text-[#E2E8F0]">
            <code>./gradlew assembleDebug</code>
            <button
              type="button"
              onClick={() => copyCommand('debug', './gradlew assembleDebug')}
              className="shrink-0 rounded p-1 text-[#94A3B8] hover:text-white"
              aria-label="Скопировать команду"
            >
              {copiedCmd === 'debug' ? (
                <Check className="h-4 w-4 text-[#4ADE80]" />
              ) : (
                <Copy className="h-4 w-4" />
              )}
            </button>
          </div>

          <p className="mt-3 text-xs text-[#475569]">
            Готовый файл появится по пути:{' '}
            <span className="font-mono">
              app/build/outputs/apk/debug/app-debug.apk
            </span>
          </p>

          <div className="mt-4 flex items-center justify-between gap-3 rounded-lg bg-[#0F172A] px-4 py-3 font-mono text-xs text-[#E2E8F0]">
            <code>./gradlew assembleRelease</code>
            <button
              type="button"
              onClick={() => copyCommand('release', './gradlew assembleRelease')}
              className="shrink-0 rounded p-1 text-[#94A3B8] hover:text-white"
              aria-label="Скопировать команду"
            >
              {copiedCmd === 'release' ? (
                <Check className="h-4 w-4 text-[#4ADE80]" />
              ) : (
                <Copy className="h-4 w-4" />
              )}
            </button>
          </div>
        </section>

        <section className="rounded-xl border border-[#E2E8F0] bg-white p-6">
          <h2 className="text-base font-semibold text-[#0F172A]">
            02. Облачная сборка APK через GitHub Actions
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-[#475569]">
            В репозитории и в скачиваемом архиве уже добавлен рабочий сценарий{' '}
            <span className="font-mono text-xs">
              .github/workflows/build-apk.yml
            </span>
            .
          </p>
          <ol className="mt-4 space-y-2.5 text-sm text-[#334155]">
            <li>1. Отправьте проект в ваш репозиторий GitHub через кнопку GitHub.</li>
            <li>2. Откройте вкладку <strong>Actions</strong> и запустите workflow <strong>Build Garage Controller APK</strong> (или дождитесь автосборки после push в <span className="font-mono text-xs">main</span>).</li>
            <li>3. Через 3–5 минут скачайте готовый артефакт <span className="font-mono text-xs">garage-controller-debug-apk</span>.</li>
            <li>4. Установите APK на смартфон и пройдите чек-лист ниже.</li>
          </ol>

          <div className="mt-5 border-t border-[#E2E8F0] pt-4 text-xs leading-relaxed text-[#475569]">
            <strong>Важно:</strong> перед установкой не заявляйте о полной
            совместимости с конкретной моделью телефона — обязательно пройдите
            чек-лист проверки на реальном Android-смартфоне с активной
            SIM-картой.
          </div>
        </section>
      </div>

      {/* Physical smartphone verification checklist */}
      <section className="rounded-xl border border-[#E2E8F0] bg-white p-6">
        <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
          <h2 className="text-base font-semibold text-[#0F172A]">
            Чек-лист проверки на реальном Android-смартфоне
          </h2>
          <span className="font-mono text-xs text-[#475569] tabular-nums">
            Отмечено: {completedCount} / {DEVICE_TEST_ITEMS.length}
          </span>
        </div>

        <div className="divide-y divide-[#F1F5F9]">
          {DEVICE_TEST_ITEMS.map((item) => (
            <label
              key={item.id}
              className="flex cursor-pointer items-start gap-3 py-3 text-sm text-[#0F172A]"
            >
              <input
                type="checkbox"
                checked={Boolean(checked[item.id])}
                onChange={() =>
                  setChecked((prev) => ({ ...prev, [item.id]: !prev[item.id] }))
                }
                className="mt-0.5 h-4 w-4 accent-[#1D4ED8]"
              />
              <span
                className={
                  checked[item.id]
                    ? 'text-[#64748B] line-through'
                    : 'text-[#0F172A]'
                }
              >
                {item.label}
              </span>
            </label>
          ))}
        </div>
      </section>
    </div>
  );
}
