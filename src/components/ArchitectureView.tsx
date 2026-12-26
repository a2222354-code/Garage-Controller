import { ArrowRight } from 'lucide-react';
import {
  ACCESS_MENU_COMMANDS,
  MAIN_MENU_COMMANDS,
  POWER_OFF_ALL_COMMAND,
} from '../data/commands';

export function ArchitectureView() {
  const allMain = [...MAIN_MENU_COMMANDS, POWER_OFF_ALL_COMMAND].sort((a, b) => {
    const order = ['1', '2', '3', '4', '5', '6', '7', '9', '0', '*', '#'];
    return order.indexOf(a.digit) - order.indexOf(b.digit);
  });

  return (
    <div className="mx-auto max-w-7xl space-y-10 px-4 py-8 sm:px-6">
      <div className="border-b border-[#E2E8F0] pb-6">
        <h1 className="text-2xl font-bold tracking-tight text-[#0F172A] sm:text-[28px]">
          Архитектура и ограничения Android Telecom
        </h1>
        <p className="mt-1.5 max-w-3xl text-sm leading-relaxed text-[#475569]">
          Приложение выступает графической надстройкой над существующей системой
          управления. Программа ОВЕН ПМ01, модуль SIM800 и логика ПЛК остаются
          без изменений.
        </p>
      </div>

      {/* Signal chain diagram */}
      <section className="rounded-xl border border-[#E2E8F0] bg-white p-6">
        <h2 className="mb-5 text-base font-semibold text-[#0F172A]">
          Цепочка прохождения сигнала
        </h2>
        <div className="grid gap-3 md:grid-cols-[1fr_auto_1fr_auto_1fr_auto_1fr] md:items-center">
          <div className="rounded-lg border border-[#E2E8F0] bg-[#F8FAFC] p-4">
            <div className="text-xs font-semibold text-[#1D4ED8]">Android UI</div>
            <div className="mt-1 text-sm font-semibold text-[#0F172A]">
              Jetpack Compose
            </div>
            <p className="mt-1 text-xs text-[#475569]">
              Крупные кнопки, маска PIN, защита от двойного нажатия.
            </p>
          </div>
          <ArrowRight
            className="hidden h-4 w-4 text-[#94A3B8] md:block"
            aria-hidden="true"
          />
          <div className="rounded-lg border border-[#E2E8F0] bg-[#F8FAFC] p-4">
            <div className="text-xs font-semibold text-[#1D4ED8]">
              Telecom API
            </div>
            <div className="mt-1 text-sm font-semibold text-[#0F172A]">
              InCallService
            </div>
            <p className="mt-1 text-xs text-[#475569]">
              Call.playDtmfTone() и stopDtmfTone() в активном вызове.
            </p>
          </div>
          <ArrowRight
            className="hidden h-4 w-4 text-[#94A3B8] md:block"
            aria-hidden="true"
          />
          <div className="rounded-lg border border-[#E2E8F0] bg-[#F8FAFC] p-4">
            <div className="text-xs font-semibold text-[#15803D]">
              Сотовая сеть
            </div>
            <div className="mt-1 text-sm font-semibold text-[#0F172A]">
              GSM голосовой канал
            </div>
            <p className="mt-1 text-xs text-[#475569]">
              Обычный вызов без интернета, VoIP и SIP.
            </p>
          </div>
          <ArrowRight
            className="hidden h-4 w-4 text-[#94A3B8] md:block"
            aria-hidden="true"
          />
          <div className="rounded-lg border border-[#E2E8F0] bg-[#F8FAFC] p-4">
            <div className="text-xs font-semibold text-[#0F172A]">
              Без изменений
            </div>
            <div className="mt-1 text-sm font-semibold text-[#0F172A]">
              ОВЕН ПМ01 / SIM800 + ПЛК
            </div>
            <p className="mt-1 text-xs text-[#475569]">
              Проверка PIN, выполнение команд и голосовые ответы.
            </p>
          </div>
        </div>
      </section>

      {/* Command tables */}
      <div className="grid gap-6 lg:grid-cols-2">
        <section className="overflow-hidden rounded-xl border border-[#E2E8F0] bg-white">
          <div className="border-b border-[#E2E8F0] px-5 py-4">
            <h2 className="text-base font-semibold text-[#0F172A]">
              Таблица команд основного меню
            </h2>
          </div>
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-xs font-semibold text-[#475569]">
                <th className="w-20 px-5 py-2.5">DTMF</th>
                <th className="px-4 py-2.5">Подпись</th>
                <th className="px-5 py-2.5">Функция</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#F1F5F9]">
              {allMain.map((cmd) => (
                <tr key={cmd.digit}>
                  <td
                    className={`px-5 py-2.5 font-mono font-semibold ${
                      cmd.category === 'danger'
                        ? 'text-[#B91C1C]'
                        : 'text-[#1D4ED8]'
                    }`}
                  >
                    {cmd.digit}
                  </td>
                  <td className="px-4 py-2.5 font-medium text-[#0F172A]">
                    {cmd.label}
                  </td>
                  <td className="px-5 py-2.5 text-xs text-[#475569]">
                    {cmd.description}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>

        <div className="space-y-6">
          <section className="overflow-hidden rounded-xl border border-[#E2E8F0] bg-white">
            <div className="border-b border-[#E2E8F0] px-5 py-4">
              <h2 className="text-base font-semibold text-[#0F172A]">
                Меню после авторизации
              </h2>
            </div>
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-[#E2E8F0] bg-[#F8FAFC] text-xs font-semibold text-[#475569]">
                  <th className="w-20 px-5 py-2.5">DTMF</th>
                  <th className="px-4 py-2.5">Подпись</th>
                  <th className="px-5 py-2.5">Назначение</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#F1F5F9]">
                {ACCESS_MENU_COMMANDS.map((cmd) => (
                  <tr key={cmd.digit}>
                    <td className="px-5 py-2.5 font-mono font-semibold text-[#1D4ED8]">
                      {cmd.digit}
                    </td>
                    <td className="px-4 py-2.5 font-medium text-[#0F172A]">
                      {cmd.label}
                    </td>
                    <td className="px-5 py-2.5 text-xs text-[#475569]">
                      {cmd.description}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          <section className="rounded-xl border border-[#E2E8F0] bg-white p-5">
            <h2 className="text-base font-semibold text-[#0F172A]">
              Сценарий смены PIN-кода
            </h2>
            <ol className="mt-3 space-y-2 text-sm text-[#334155]">
              <li>1. Пользователь нажимает * в меню доступа.</li>
              <li>2. Контроллер произносит: «Введите новый PIN-код».</li>
              <li>3. Каждая цифра сразу передаётся отдельным DTMF-сигналом.</li>
              <li>4. Контроллер произносит: «Повторите PIN-код».</li>
              <li>5. Пользователь повторно вводит цифры без автоподтверждения.</li>
              <li>
                6. Контроллер самостоятельно проверяет совпадение и озвучивает:
                «PIN-код изменён» либо «Ошибка».
              </li>
            </ol>
          </section>
        </div>
      </div>

      {/* Android OS constraints */}
      <section className="rounded-xl border border-[#E2E8F0] bg-white p-6">
        <h2 className="text-base font-semibold text-[#0F172A]">
          Системные ограничения Android и способы корректной реализации
        </h2>
        <div className="mt-4 grid gap-6 md:grid-cols-2">
          <div>
            <h3 className="text-sm font-semibold text-[#0F172A]">
              Роль приложения телефона по умолчанию (ROLE_DIALER)
            </h3>
            <p className="mt-1.5 text-sm leading-relaxed text-[#475569]">
              В Android 6–15 методы{' '}
              <span className="font-mono text-xs">Call.playDtmfTone()</span> и{' '}
              <span className="font-mono text-xs">Call.stopDtmfTone()</span>{' '}
              доступны только через{' '}
              <span className="font-mono text-xs">InCallService</span> при
              наличии роли звонилки по умолчанию. Без этой роли приложение
              сможет только инициировать вызов через{' '}
              <span className="font-mono text-xs">Intent.ACTION_CALL</span>, а
              DTMF придётся вводить на системной клавиатуре.
            </p>
          </div>
          <div>
            <h3 className="text-sm font-semibold text-[#0F172A]">
              Отсутствие обратной связи о состоянии реле
            </h3>
            <p className="mt-1.5 text-sm leading-relaxed text-[#475569]">
              Голосовое меню ПМ01 не передаёт телеметрию в канал данных, поэтому
              приложение не угадывает состояние «вкл/выкл» для команд 3–7 и не
              проверяет правильность PIN-кода локально.
            </p>
          </div>
          <div>
            <h3 className="text-sm font-semibold text-[#0F172A]">
              Особенности прошивок Xiaomi, Samsung и Huawei
            </h3>
            <p className="mt-1.5 text-sm leading-relaxed text-[#475569]">
              На ряде оболочек (MIUI/HyperOS, One UI) после выдачи{' '}
              <span className="font-mono text-xs">ROLE_DIALER</span> может
              потребоваться вручную отключить энергосбережение для приложения,
              чтобы экран вызова открывался мгновенно при исходящем звонке.
            </p>
          </div>
          <div>
            <h3 className="text-sm font-semibold text-[#0F172A]">
              Параметры длительности DTMF для SIM800
            </h3>
            <p className="mt-1.5 text-sm leading-relaxed text-[#475569]">
              В <span className="font-mono text-xs">DtmfDispatcher.kt</span>{' '}
              установлена длительность тона 1250 мс (не менее 1,2 с) и защитная
              пауза 200 мс под блокировкой Mutex. При необходимости длительность
              можно скорректировать после проверки на конкретном операторе связи.
            </p>
          </div>
        </div>
      </section>
    </div>
  );
}
