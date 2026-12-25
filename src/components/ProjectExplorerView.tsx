import { useMemo, useState } from 'react';
import { Copy, Check, Download, Search, FileCode2 } from 'lucide-react';
import {
  ANDROID_PROJECT_FILES,
  downloadSingleFile,
} from '../androidProject';
import type { AndroidProjectFile } from '../types/gsm';

interface ProjectExplorerViewProps {
  onDownloadZip: () => void;
  isDownloading: boolean;
}

export function ProjectExplorerView({
  onDownloadZip,
  isDownloading,
}: ProjectExplorerViewProps) {
  const [selectedPath, setSelectedPath] = useState<string>(
    'app/src/main/java/ru/garagecontroller/app/telecom/CallManager.kt'
  );
  const [search, setSearch] = useState('');
  const [copied, setCopied] = useState(false);

  const filteredFiles = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return ANDROID_PROJECT_FILES;
    return ANDROID_PROJECT_FILES.filter(
      (f) =>
        f.path.toLowerCase().includes(q) ||
        f.description.toLowerCase().includes(q) ||
        f.group.toLowerCase().includes(q)
    );
  }, [search]);

  const grouped = useMemo(() => {
    const map = new Map<string, AndroidProjectFile[]>();
    for (const file of filteredFiles) {
      const list = map.get(file.group) ?? [];
      list.push(file);
      map.set(file.group, list);
    }
    return Array.from(map.entries());
  }, [filteredFiles]);

  const activeFile = useMemo(() => {
    return (
      ANDROID_PROJECT_FILES.find((f) => f.path === selectedPath) ??
      ANDROID_PROJECT_FILES[0]
    );
  }, [selectedPath]);

  const lines = useMemo(() => activeFile.content.split('\n'), [activeFile]);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(activeFile.content);
      setCopied(true);
      setTimeout(() => setCopied(false), 1600);
    } catch {
      // Clipboard may be blocked in restricted frames
    }
  };

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6">
      <div className="mb-6 flex flex-col gap-4 border-b border-[#E2E8F0] pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#0F172A] sm:text-[28px]">
            Исходный код Android Studio проекта
          </h1>
          <p className="mt-1.5 text-sm text-[#475569]">
            {ANDROID_PROJECT_FILES.length} файлов: Kotlin, Jetpack Compose,
            Android Telecom API (<span className="font-mono">InCallService</span>),
            Gradle Kotlin DSL, ресурсы, манифест и GitHub Actions.
          </p>
        </div>

        <button
          type="button"
          onClick={onDownloadZip}
          disabled={isDownloading}
          className="inline-flex shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-lg bg-[#1D4ED8] px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-[#1E40AF] disabled:opacity-60"
        >
          <Download className="h-4 w-4" aria-hidden="true" />
          <span>
            {isDownloading
              ? 'Формирование архива…'
              : 'Скачать весь проект (.zip)'}
          </span>
        </button>
      </div>

      <div className="grid gap-6 lg:grid-cols-[310px_1fr]">
        {/* File tree */}
        <aside className="rounded-xl border border-[#E2E8F0] bg-white">
          <div className="border-b border-[#E2E8F0] p-3">
            <div className="relative">
              <Search
                className="pointer-events-none absolute top-1/2 left-3 h-3.5 w-3.5 -translate-y-1/2 text-[#64748B]"
                aria-hidden="true"
              />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Поиск файла…"
                className="w-full rounded-lg border border-[#CBD5E1] py-1.5 pr-3 pl-8 text-xs text-[#0F172A] placeholder:text-[#94A3B8] focus:border-[#1D4ED8] focus:outline-none"
              />
            </div>
          </div>

          <div className="code-scroll max-h-[640px] space-y-4 overflow-y-auto p-3">
            {grouped.length === 0 ? (
              <p className="py-6 text-center text-xs text-[#64748B]">
                Файлы не найдены
              </p>
            ) : (
              grouped.map(([group, files]) => (
                <div key={group}>
                  <div className="mb-1.5 px-2 text-xs font-semibold text-[#475569]">
                    {group}
                  </div>
                  <div className="space-y-0.5">
                    {files.map((file) => {
                      const shortName = file.path.split('/').pop() ?? file.path;
                      const isSelected = file.path === activeFile.path;
                      return (
                        <button
                          key={file.path}
                          type="button"
                          onClick={() => setSelectedPath(file.path)}
                          className={`flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-xs transition-colors ${
                            isSelected
                              ? 'bg-[#EFF6FF] font-semibold text-[#1D4ED8]'
                              : 'text-[#334155] hover:bg-[#F1F5F9]'
                          }`}
                          title={file.path}
                        >
                          <FileCode2
                            className="h-3.5 w-3.5 shrink-0 opacity-75"
                            aria-hidden="true"
                          />
                          <span className="truncate font-mono">{shortName}</span>
                        </button>
                      );
                    })}
                  </div>
                </div>
              ))
            )}
          </div>
        </aside>

        {/* File viewer */}
        <section className="flex min-w-0 flex-col overflow-hidden rounded-xl border border-[#E2E8F0] bg-[#0F172A]">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#1E293B] bg-[#111827] px-4 py-3">
            <div className="min-w-0">
              <div className="truncate font-mono text-xs font-medium text-[#F8FAFC]">
                {activeFile.path}
              </div>
              <div className="mt-0.5 text-xs text-[#94A3B8]">
                {activeFile.description}
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-2">
              <button
                type="button"
                onClick={handleCopy}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#334155] bg-[#1E293B] px-3 py-1.5 text-xs font-medium text-[#E2E8F0] transition-colors hover:bg-[#334155]"
              >
                {copied ? (
                  <Check className="h-3.5 w-3.5 text-[#4ADE80]" aria-hidden="true" />
                ) : (
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                )}
                <span>{copied ? 'Скопировано' : 'Копировать'}</span>
              </button>
              <button
                type="button"
                onClick={() => downloadSingleFile(activeFile)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#334155] bg-[#1E293B] px-3 py-1.5 text-xs font-medium text-[#E2E8F0] transition-colors hover:bg-[#334155]"
              >
                <Download className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Файл</span>
              </button>
            </div>
          </div>

          <div className="dark-scroll max-h-[640px] overflow-auto p-4 font-mono text-[12.5px] leading-[1.6] text-[#E2E8F0]">
            <table className="w-full border-collapse">
              <tbody>
                {lines.map((line, index) => (
                  <tr key={index} className="hover:bg-[#1E293B]/60">
                    <td className="w-10 select-none pr-4 text-right align-top text-[#64748B] tabular-nums">
                      {index + 1}
                    </td>
                    <td className="whitespace-pre align-top">{line || ' '}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      </div>
    </div>
  );
}
