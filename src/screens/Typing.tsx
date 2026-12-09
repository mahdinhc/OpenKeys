import React, {useState} from 'react';
import {Alert, ScrollView, Text, TouchableOpacity, View} from 'react-native';
import {Icon} from '../Icon';
import {Native} from '../native';
import {Btn, C, Card, Field, Segmented, Stepper, Toggle} from '../ui';
import {PRESETS} from '../config';
import {SUG_KINDS, SUG_SWATCHES, resolveSugColors, validHex} from '../sugColors';
import LearnedWords from './LearnedWords';

export default function Typing({cfg, update}: any) {
  const [trig, setTrig] = useState('');
  const [exp, setExp] = useState('');
  const [backup, setBackup] = useState('');
  const [view, setView] = useState<'main' | 'words'>('main');
  const T = (k: string) => (v: boolean) => update({[k]: v});
  const theme = cfg.theme === 'custom' ? cfg.colors : PRESETS[cfg.theme] || PRESETS.dark;
  const sug = resolveSugColors(cfg, theme.bg, theme.keyText);

  const addShortcut = () => {
    if (!trig.trim() || !exp) return;
    update({shortcuts: {...cfg.shortcuts, [trig.trim().toLowerCase()]: exp}});
    setTrig(''); setExp('');
  };
  const removeShortcut = (k: string) => {
    const n = {...cfg.shortcuts}; delete n[k]; update({shortcuts: n});
  };
  const doExport = async () => {
    try {
      const j = await Native.exportBackup();
      const ok = await Native.saveTextFile(`openkeys-config-${new Date().toISOString().slice(0, 10)}.json`, 'application/json', j);
      if (ok) Alert.alert('Exported', 'Keyboard config, layouts and plugins were saved to your file.');
    } catch (e: any) { Alert.alert('Export failed', String(e?.message || e)); }
  };
  const doImportFile = async () => {
    try {
      const txt = await Native.openTextFile();
      if (!txt) return;
      JSON.parse(txt);
      await Native.importBackup(txt);
      Alert.alert('Imported', 'Restart this app to reload settings.');
    } catch (e: any) { Alert.alert('Import failed', String(e?.message || e)); }
  };
  const doImport = async () => {
    try { await Native.importBackup(backup); Alert.alert('Imported', 'Restart this app to reload settings.'); }
    catch (e: any) { Alert.alert('Import failed', String(e?.message || e)); }
  };

  if (view === 'words') return <LearnedWords onBack={() => setView('main')} />;

  return (
    <ScrollView>
      <Card title="Writing">
        <Toggle label="Suggestions" hint="Word completion and next-word prediction" value={cfg.suggestions} onChange={T('suggestions')} />
        {cfg.suggestions && (
          <View style={{marginBottom: 6}}>
            <Text style={{color: C.text, fontSize: 15, marginTop: 4}}>Show suggestions in</Text>
            <Segmented
              options={[['strict', 'App decides'], ['moderate', 'Moderate'], ['everywhere', 'Everywhere']]}
              value={cfg.suggestMode || 'moderate'} onChange={(v: any) => update({suggestMode: v})} />
            <Text style={{color: C.sub, fontSize: 12}}>
              {(cfg.suggestMode || 'moderate') === 'strict'
                ? 'Follows each app: no suggestions where an app turns them off (many search bars, chat boxes), or in email and web-address fields.'
                : cfg.suggestMode === 'everywhere'
                ? 'Every text field, including email and web-address fields and apps that ask for none. Only password and number/phone fields are skipped. In email, web-address and "no suggestions" fields nothing is auto-corrected, expanded or learned.'
                : 'Also in search bars and in fields where an app opted out. Skipped in password, number/phone, email and web-address fields (search bars with a search key excepted). In "no suggestions" fields nothing is auto-corrected or learned.'}
            </Text>
          </View>
        )}
        <Toggle label="Auto-correct" hint="Backspace right after a correction undoes it" value={cfg.autocorrect} onChange={T('autocorrect')} />
        <Toggle label="Auto-capitalize" value={cfg.autoCap} onChange={T('autoCap')} />
        <Toggle label="Double-space for period" value={cfg.doubleSpacePeriod} onChange={T('doubleSpacePeriod')} />
        <Toggle label="Swipe typing" hint="Glide across letters (English)" value={cfg.swipeTyping} onChange={T('swipeTyping')} />
        <Toggle label="Emoji suggestions" hint="Suggest emoji in the bar (heart → ❤️). With the OpenEmoji font, its own emoji too (guava, capybara …)" value={cfg.emojiSuggest} onChange={T('emojiSuggest')} />
        <Toggle label="Urban Dictionary words" hint="Slang, internet words and names (yeet, bruh, thicc). Added to suggestions and no longer auto-corrected. Off by default; may include crude words" value={!!cfg.urbanWords} onChange={T('urbanWords')} />
        <Toggle label="Anime & manga words" hint="Titles, characters and studios from anime and manga (naruto, shinigami, kawaii). Cleaned list: letters only, 3-12 letters. Off by default" value={!!cfg.animeWords} onChange={T('animeWords')} />
        <Toggle label="Edit typed words with suggestions" hint="Backspace into a word, or tap at its end, and its suggestions and corrections come back. Undoing an auto-correction also stops it from correcting the same word again" value={cfg.reEdit !== false} onChange={T('reEdit')} />
        <Toggle label="Learn new words" hint="A word is offered as a suggestion once you have typed it twice" value={cfg.learnWords} onChange={T('learnWords')} />
        <Btn title="Learned words — view, edit, delete" onPress={() => setView('words')} />
        <Btn kind="ghost" title="Clear all learned words" onPress={() => Alert.alert('Clear all learned words?', 'The keyboard forgets every word it learned from you.', [
          {text: 'Cancel', style: 'cancel'},
          {text: 'Clear', style: 'destructive', onPress: () => Native.clearUserDictionary().then(() => Alert.alert('Done', 'Learned words cleared.'))},
        ])} />
      </Card>

      <Card title="Suggestion colors">
        <Toggle label="Color suggestions by source" hint="Normal words keep the theme's text color; anime, Urban Dictionary and learned words get their own color" value={cfg.sugColors !== false} onChange={T('sugColors')} />
        {cfg.sugColors !== false && (
          <>
            <Toggle label="Match theme" hint="Adjusts each color so it stays readable on the current theme (lime turns darker on light themes)" value={cfg.sugColorFit !== false} onChange={T('sugColorFit')} />
            <View style={{backgroundColor: theme.bg, borderRadius: 10, paddingVertical: 12, marginVertical: 6, flexDirection: 'row', justifyContent: 'space-around'}}>
              {([['normal', 'hello'], ['anime', 'naruto'], ['urban', 'yeet'], ['learned', 'mypet']] as const).map(([k, w]) => (
                <Text key={k} style={{color: sug[k], fontSize: 17, fontWeight: k === 'normal' ? '700' : '400'}}>{w}</Text>
              ))}
            </View>
            {SUG_KINDS.map(k => {
              const v: string = cfg[k.key] || '';
              return (
                <View key={k.kind} style={{marginTop: 6}}>
                  <View style={{flexDirection: 'row', alignItems: 'center'}}>
                    <View style={{width: 18, height: 18, borderRadius: 9, backgroundColor: sug[k.kind], marginRight: 8, borderWidth: 1, borderColor: C.line}} />
                    <Text style={{color: C.text, fontSize: 15, flex: 1}}>{k.label}</Text>
                    {!!v && <TouchableOpacity onPress={() => update({[k.key]: ''})}><Text style={{color: C.accent}}>Reset</Text></TouchableOpacity>}
                  </View>
                  <Text style={{color: C.sub, fontSize: 12}}>{v ? 'Custom color' : k.hint}</Text>
                  <View style={{flexDirection: 'row', flexWrap: 'wrap', marginTop: 4}}>
                    {SUG_SWATCHES.map(c => (
                      <TouchableOpacity key={c} onPress={() => update({[k.key]: c})}
                        style={{width: 26, height: 26, borderRadius: 13, backgroundColor: c, marginRight: 8, marginBottom: 4, borderWidth: v.toUpperCase() === c ? 3 : 1, borderColor: v.toUpperCase() === c ? C.accent : C.line}} />
                    ))}
                  </View>
                  <Field value={v} onChangeText={(t: string) => update({[k.key]: t.trim()})} placeholder="#RRGGBB (empty = automatic)" maxLength={7} />
                  {!!v && !validHex(v) && <Text style={{color: C.danger, fontSize: 12}}>Not a valid color yet. Use 6 hex digits, like #7CFC00.</Text>}
                </View>
              );
            })}
          </>
        )}
      </Card>

      <Card title="Feedback">
        <Toggle label="Vibrate on key press" value={cfg.haptic} onChange={T('haptic')} />
        {cfg.haptic && <Stepper label="Vibration length" value={cfg.hapticMs} min={0} max={40} step={2} unit="ms" onChange={(v: number) => update({hapticMs: v})} />}
        <Toggle label="Sound on key press" value={cfg.sound} onChange={T('sound')} />
        <Stepper label="Long-press delay" value={cfg.longPressMs} min={150} max={700} step={50} unit="ms" onChange={(v: number) => update({longPressMs: v})} />
      </Card>

      <Card title="Number row long-press">
        <Text style={{color: C.sub, marginBottom: 6}}>Characters shown when you hold a digit. Separate with spaces (up to 9).</Text>
        {['1','2','3','4','5','6','7','8','9','0'].map(d => (
          <Field key={d} label={`Hold ${d}`} value={(cfg.numberAlts || {})[d] ?? ''}
            onChangeText={(v: string) => update({numberAlts: {...(cfg.numberAlts || {}), [d]: v}})} placeholder="¹ ½ ⅓" />
        ))}
      </Card>

      <Card title="Text shortcuts">
        {Object.entries(cfg.shortcuts || {}).map(([k, v]: any) => (
          <View key={k} style={{flexDirection: 'row', alignItems: 'center', paddingVertical: 4}}>
            <Text style={{color: C.accent, width: 80}}>{k}</Text>
            <Text style={{color: C.text, flex: 1}} numberOfLines={1}>{v}</Text>
            <TouchableOpacity style={{padding: 8}} onPress={() => removeShortcut(k)}><Icon name="close" size={18} color={C.danger} /></TouchableOpacity>
          </View>
        ))}
        <Field label="Shortcut" value={trig} onChangeText={setTrig} placeholder="brb" />
        <Field label="Expands to" value={exp} onChangeText={setExp} placeholder="be right back" />
        <Btn title="Add shortcut" onPress={addShortcut} />
      </Card>

      <Card title="Clipboard">
        <Toggle label="Store large copied text" hint="Keeps very long copies (up to about 5 million characters) in full. Off: copies are trimmed to 20,000 characters." value={cfg.clipLargeText !== false} onChange={T('clipLargeText')} />
      </Card>

      <Card title="Backup">
        <Btn title="Export config to file" onPress={doExport} />
        <Btn kind="ghost" title="Import config from file" onPress={doImportFile} />
        <Field label="Or paste a backup here" value={backup} onChangeText={setBackup} multiline mono />
        <Btn kind="ghost" title="Import pasted text" onPress={doImport} />
      </Card>
    </ScrollView>
  );
}
