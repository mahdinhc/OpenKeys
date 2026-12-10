import {NativeModules} from 'react-native';

const N = NativeModules.OpenKeys;

export type BackupSummary = {files: number; layouts: number; plugins: number; clipFiles: number; words: number; background: boolean; font: boolean};
export type LayoutInfo = {id: string; name: string; builtin: boolean; overridden: boolean; layout: any};

export const Native = {
  status: (): Promise<{enabled: boolean; selected: boolean}> => N.getStatus(),
  openImeSettings: (): void => N.openImeSettings(),
  showPicker: (): void => N.showPicker(),
  getConfig: async (): Promise<any> => JSON.parse(await N.getConfig()),
  setConfig: (c: any): Promise<boolean> => N.setConfig(JSON.stringify(c)),
  getLayouts: async (): Promise<LayoutInfo[]> => JSON.parse(await N.getLayouts()),
  saveLayout: (l: any): Promise<boolean> => N.saveLayout(JSON.stringify(l)),
  deleteLayout: (id: string): Promise<boolean> => N.deleteLayout(id),
  saveTextFile: (name: string, mime: string, content: string): Promise<boolean> => N.saveTextFile(name, mime, content),
  openTextFile: (): Promise<string> => N.openTextFile(),
  exportBackup: (): Promise<string> => N.exportBackup(),
  importBackup: (s: string): Promise<boolean> => N.importBackup(s),
  playMelody: (t: string, speed: number): Promise<boolean> => N.playMelody(t, speed),
  stopMelody: (): Promise<boolean> => N.stopMelody(),
  pickFont: (): Promise<string> => N.pickFont(),
  clearFont: (): Promise<boolean> => N.clearFont(),
  pickBackground: async (): Promise<{name: string; path: string; rev: number} | null> => { const r = await N.pickBackground(); return r ? JSON.parse(r) : null; },
  clearBackground: (): Promise<boolean> => N.clearBackground(),
  logHasPassword: (): Promise<boolean> => N.logHasPassword(),
  logSetPassword: (o: string, n: string): Promise<boolean> => N.logSetPassword(o, n),
  logVerify: (pw: string): Promise<boolean> => N.logVerify(pw),
  logIndex: async (pw: string): Promise<Record<string, Record<string, number>>> => JSON.parse(await N.logIndex(pw)),
  logRead: async (pw: string, d: string, h: string): Promise<{t: number; app: string; s: string}[]> => JSON.parse(await N.logRead(pw, d, h)),
  logClear: (pw: string): Promise<boolean> => N.logClear(pw),
  logExport: (pw: string): Promise<string> => N.logExport(pw),
  logImport: (json: string, pw: string): Promise<number> => N.logImport(json, pw),
  debugLogRead: (maxChars: number): Promise<string> => N.debugLogRead(maxChars),
  debugLogClear: (): Promise<boolean> => N.debugLogClear(),
  debugLogWrite: (msg: string): Promise<boolean> => N.debugLogWrite(msg),
  kitchenStatus: async (): Promise<{indexed: boolean; pairs: number; builtAt: number; building: boolean; error: string; cacheFiles: number; cacheBytes: number}> => JSON.parse(await N.kitchenStatus()),
  kitchenBuildIndex: (): Promise<boolean> => N.kitchenBuildIndex(),
  kitchenClearCache: (): Promise<boolean> => N.kitchenClearCache(),
  clearUserDictionary: (): Promise<boolean> => N.clearUserDictionary(),
  getToolbarItems: async (): Promise<{id: string; glyph: string}[]> => { try { return JSON.parse(await N.getToolbarItems()); } catch { return []; } },
  /** Everything except the key log, into one .zip the user chooses. Resolves null if cancelled. */
  backupExportAll: async (name: string): Promise<BackupSummary | null> => { const r = await N.backupExportAll(name); return r ? JSON.parse(r) : null; },
  /** Replaces settings, words, plugins, layouts and clipboard with a backup .zip. Resolves null if cancelled. */
  backupImportAll: async (): Promise<BackupSummary | null> => { const r = await N.backupImportAll(); return r ? JSON.parse(r) : null; },
  learnedWords: async (): Promise<{code: string; word: string; count: number}[]> => JSON.parse(await N.learnedWords()),
  learnedAdd: (code: string, word: string): Promise<boolean> => N.learnedAdd(code, word),
  learnedEdit: (code: string, oldWord: string, newWord: string): Promise<boolean> => N.learnedEdit(code, oldWord, newWord),
  learnedDelete: (code: string, word: string): Promise<boolean> => N.learnedDelete(code, word),
  // plugins
  getPlugins: async (): Promise<any[]> => JSON.parse(await N.getPlugins()),
  getPluginCode: (id: string): Promise<string> => N.getPluginCode(id),
  savePlugin: (id: string, code: string): Promise<boolean> => N.savePlugin(id, code),
  deletePlugin: (id: string): Promise<boolean> => N.deletePlugin(id),
  setPluginEnabled: (id: string, on: boolean): Promise<boolean> => N.setPluginEnabled(id, on),
  setPluginSettings: (id: string, values: any): Promise<boolean> => N.setPluginSettings(id, JSON.stringify(values)),
  getBundledPlugins: async (): Promise<{id: string; code: string}[]> => JSON.parse(await N.getBundledPlugins()),
  getPluginLog: (): Promise<string> => N.getPluginLog(),
  devEmojiList: async (font: string): Promise<[number, string, string, string, boolean][]> => JSON.parse(await N.devEmojiList(font)),
  devSearchEmoji: async (q: string): Promise<{search: string[]; forWord: string[]}> => JSON.parse(await N.devSearchEmoji(q)),
  devSearchWord: async (code: string, word: string, prev: string): Promise<{known: boolean; complete: string[]; correct: string | null; fixes: string[]; next: string[]; auto: string | null}> => JSON.parse(await N.devSearchWord(code, word, prev)),
  clearPluginLog: (): Promise<boolean> => N.clearPluginLog(),
};
