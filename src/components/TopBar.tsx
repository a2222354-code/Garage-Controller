import { Download } from 'lucide-react';
import type { AppTab } from '../types/gsm';

interface TopBarProps {
  activeTab: AppTab;
  onSelectTab: (tab: AppTab) => void;
  onDownloadZip: () => void;
  isDownloading: boolean;
}

const NAV_ITEMS: { id: AppTab; label: string }[] = [
  { id: 'panel', label: 'Панель' },
  { id: 'sim800', label: 'SIM800 UART' },
  { id: 'project', label: 'Проект Android' },
  { id: 'architecture', label: 'Архитектура' },
  { id: 'build', label: 'Сборка APK' },
];

export function TopBar({
  activeTab,
  onSelectTab,
  onDownloadZip,
  isDownloading,
}: TopBarProps) {
  return (
    <header className="sticky top-0 z-30 border-b border-[#E2E8F0] bg-[#FFFFFF]">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-4 px-4 sm:gap-8 sm:px-6">
        <a
          href="#panel"
          onClick={(e) => {
            e.preventDefault();
            onSelectTab('panel');
          }}
          className="shrink-0 whitespace-nowrap text-lg font-bold tracking-tight text-[#0F172A]"
        >
          Garage Controller
        </a>

        <nav
          aria-label="Основная навигация"
          className="hidden items-center gap-6 md:flex"
        >
          {NAV_ITEMS.map((item) => {
            const isActive = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectTab(item.id)}
                className={`shrink-0 whitespace-nowrap border-b-2 py-1 text-sm font-medium transition-colors duration-150 ${
                  isActive
                    ? 'border-[#1D4ED8] text-[#0F172A]'
                    : 'border-transparent text-[#475569] hover:text-[#0F172A]'
                }`}
              >
                {item.label}
              </button>
            );
          })}
        </nav>

        <button
          type="button"
          onClick={onDownloadZip}
          disabled={isDownloading}
          className="inline-flex shrink-0 items-center gap-2 whitespace-nowrap rounded-lg bg-[#0F172A] px-4 py-2 text-xs font-semibold text-white transition-colors duration-150 hover:bg-[#1E293B] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1D4ED8] disabled:opacity-60"
        >
          <Download className="h-3.5 w-3.5" aria-hidden="true" />
          <span>{isDownloading ? 'Сборка ZIP…' : 'Скачать ZIP'}</span>
        </button>
      </div>

      {/* Mobile horizontal tab row */}
      <nav
        aria-label="Мобильная навигация"
        className="flex items-center gap-1 overflow-x-auto border-t border-[#E2E8F0] px-3 py-1.5 md:hidden"
      >
        {NAV_ITEMS.map((item) => {
          const isActive = activeTab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelectTab(item.id)}
              className={`shrink-0 whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                isActive
                  ? 'bg-[#0F172A] text-white'
                  : 'text-[#475569] hover:bg-[#F1F5F9] hover:text-[#0F172A]'
              }`}
            >
              {item.label}
            </button>
          );
        })}
      </nav>
    </header>
  );
}
