export type CallState =
  | 'IDLE'
  | 'DIALING'
  | 'RINGING'
  | 'ACTIVE'
  | 'ENDED';

export type PhoneScreen =
  | 'MAIN'
  | 'PIN_ENTRY'
  | 'ACCESS_MENU'
  | 'PIN_CHANGE'
  | 'SETTINGS';

export type AppTab = 'panel' | 'sim800' | 'project' | 'architecture' | 'build';

export interface DtmfCommand {
  digit: string;
  label: string;
  description: string;
  category: 'standby' | 'device' | 'danger' | 'system' | 'access';
}

export interface CallLogEntry {
  id: string;
  timestamp: string;
  type: 'call' | 'dtmf' | 'pin_masked' | 'voice' | 'warning' | 'error';
  message: string;
  detail?: string;
}

export interface AndroidProjectFile {
  path: string;
  language: 'kotlin' | 'xml' | 'gradle' | 'properties' | 'toml' | 'yaml' | 'markdown' | 'pro';
  group: string;
  description: string;
  content: string;
}
