import JSZip from 'jszip';
import { CONFIG_AND_RESOURCE_FILES } from './configFiles';
import { CORE_KOTLIN_FILES } from './coreKotlinFiles';
import { UI_KOTLIN_FILES } from './uiKotlinFiles';
import type { AndroidProjectFile } from '../types/gsm';

export const ANDROID_PROJECT_FILES: AndroidProjectFile[] = [
  ...CONFIG_AND_RESOURCE_FILES,
  ...CORE_KOTLIN_FILES,
  ...UI_KOTLIN_FILES,
];

export function downloadSingleFile(file: AndroidProjectFile): void {
  const blob = new Blob([file.content], { type: 'text/plain;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  const parts = file.path.split('/');
  anchor.href = url;
  anchor.download = parts[parts.length - 1];
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}

export async function downloadAndroidProjectZip(): Promise<void> {
  const zip = new JSZip();
  const root = zip.folder('GarageController-Android');
  if (!root) return;

  for (const file of ANDROID_PROJECT_FILES) {
    root.file(file.path, file.content);
  }

  const blob = await zip.generateAsync({
    type: 'blob',
    compression: 'DEFLATE',
    compressionOptions: { level: 6 },
  });

  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = 'GarageController-AndroidStudio.zip';
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
