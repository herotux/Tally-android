/*
 * Types for TypeScript's checker over the page's plain JavaScript (`npm run types`, tests/tsconfig.json). Nothing
 * here runs or ships: it says what the page's scripts share that the checker can't see on its own. Keep it in step
 * with MainActivity.java's @JavascriptInterface methods (the bridge) and js/main.js (the hooks).
 */

/** The Android shell's bridge (MainActivity.java). Absent in a browser: every use checks it, and some methods are
 *  missing in older shells. */
interface TallyBridge {
  appLanguage(): boolean;
  backupNow(id: number): void;
  bankSmsPermission(): boolean;
  requestBankSmsPermission(): void;
  bankNotificationPermission(): boolean;
  scanBankCard(): void;
  requestBankNotificationPermission(): void;
  bankDrafts(): string;
  resolveBankDraft(id: string): void;
  backupStatus(): string;
  fontScale(): number;
  getColors(): string | null;
  getLocale(): string;
  getVersion(): string;
  haptic(kind: string, level: number): void;
  copyText(value: string): void;
  shareText(value: string): void;
  qrPngBase64(value: string): string;
  is24h(): boolean;
  keepState(seq: number, json: string): void;
  keptState(): string;
  keptStatus(seq: number): number;
  openSetting(kind: string): void;
  permsIntro(): boolean;
  lockState(): string;
  setLock(on: boolean): void;
  setLockAfter(sec: number): void;
  pickBackupFolder(): void;
  pickRestoreFile(): void;
  readAutoBackup(id: number): void;
  ready(): void;
  recentGet(): string;
  recentSet(json: string): void;
  reminderHealth(): string;
  requestNotifications(): void;
  saveFile(name: string, mime: string, content: string): void;
  setBackup(json: string): void;
  setBackupData(json: string): void;
  setBars(color: string, dark: boolean): void;
  setReminders(json: string): void;
  setWidget(json: string): void;
  takeActions(): string;
}

declare var Android: TallyBridge | undefined;

interface Window {
  Android?: TallyBridge;
  /** the texts of each language, filled by js/i18n/<code>.js */
  I18N: Record<string, any>;
  /** Material Symbols' paths, from js/icons.js */
  TALLY_ICONS: Record<string, any>;
  /** the shell's calls into the page, installed last by js/main.js */
  tallyBack?: () => void;
  tallyOpen?: (what: string) => void;
  tallyResume?: () => void;
  tallyPause?: () => void;
  tallyLock?: (o: { on: boolean; after: number; can: boolean }) => void;
  tallyTheme?: () => void;
  tallySaved?: (...a: any[]) => void;
  tallyFolder?: (...a: any[]) => void;
  tallyRestore?: (...a: any[]) => void;
  tallyBackedUp?: (...a: any[]) => void;
  tallyAutoBackup?: (...a: any[]) => void;
  tallyPerms?: (...a: any[]) => void;
}

/** Rendered by reports.js and called by screens.js. */
declare function reportsView(): string;

/** Monthly commitments and the installments/checks dashboard (commitments.js). */
declare function commitmentsView(): string;
declare function commitmentForm(kind: string, id?: string): void;
declare function commitmentSave(): void;
declare function commitmentOpen(id: string): void;
declare function commitmentSettle(id: string): void;
declare function commitmentConfirm(): void;
declare function commitmentReturn(id: string): void;
declare function commitmentReopen(id: string): void;
declare function commitmentDelete(id: string): void;
declare function commitmentShiftMonth(date: string, offset: number): string;


/** Offline Iranian bank registry (app/src/main/assets/js/banks.js). */
interface IranianBankInfo {
  id: string;
  name: string;
  iban: string | null;
  legacyIbans?: string[];
  bins: string[];
  logo: string | null;
  parentId?: string;
}
interface BankFinancialNumber {
  type: "sheba" | "card" | "partial-card";
  normalized: string;
  valid: boolean;
  bank: IranianBankInfo | null;
}
declare const IRANIAN_BANKS: IranianBankInfo[];
declare const BANK_BY_ID: Record<string, IranianBankInfo>;
declare function bankNormalizeDigits(value: unknown): string;
declare function bankDigits(value: unknown): string;
declare function bankLuhn(value: unknown): boolean;
declare function bankIsValidSheba(value: unknown): boolean;
declare function bankByCard(value: unknown): IranianBankInfo | null;
declare function bankBySheba(value: unknown): IranianBankInfo | null;
declare function detectBankFinancialNumber(value: unknown): BankFinancialNumber | null;
declare function detectLabeledBankAccount(value: unknown, selectedBankId?: string): {
  type: "account";
  normalized: string;
  last4: string;
  bank: IranianBankInfo | null;
} | null;
declare function maskBankIdentifier(value: unknown): string;


/** Multiple virtual savings goals (js/goals.js). */
interface FinancialGoal {
  id: string;
  name: string;
  target: number;
  currency: string;
  status: "active" | "paused" | "completed";
  priority: number;
  monthlyFixed?: number | null;
  incomePercent?: number | null;
  targetDate?: string;
  createdAt: number;
  updatedAt: number;
}
declare function goalsView(): string;
declare function goalForm(id?: string): void;
declare function goalSave(): void;
declare function goalOpen(id: string): void;
declare function goalMoveForm(id: string, direction: "add" | "release"): void;
declare function goalMoveSave(): void;
declare function goalById(id: string): FinancialGoal | undefined;
declare function goalStatus(id: string, status: "active" | "paused" | "completed"): void;
declare function goalDelete(id: string): void;
