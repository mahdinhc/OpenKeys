import React, {useCallback, useEffect, useMemo, useState} from 'react';
import {Alert, FlatList, Modal, Text, TouchableOpacity, View} from 'react-native';
import {Icon} from '../Icon';
import {Native} from '../native';
import {Btn, C, Field} from '../ui';

type LW = {code: string; word: string; count: number};
const LANG: Record<string, string> = {en: 'English', bn: 'Bangla'};

/** Settings -> Typing -> Learned words: see, add, rename and delete the words the keyboard has learned from you. */
export default function LearnedWords({onBack}: {onBack: () => void}) {
  const [items, setItems] = useState<LW[] | null>(null);
  const [q, setQ] = useState('');
  const [edit, setEdit] = useState<{code: string; old: string; text: string} | null>(null);   // old === '' -> adding
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    Native.learnedWords().then(setItems).catch((e: any) => { setItems([]); Alert.alert('Learned words', String(e?.message || e)); });
  }, []);
  useEffect(load, [load]);

  const multi = useMemo(() => new Set((items || []).map(i => i.code)).size > 1, [items]);
  const shown = useMemo(() => {
    const t = q.trim().toLowerCase();
    return (items || []).filter(i => !t || i.word.includes(t));
  }, [items, q]);

  const save = async () => {
    if (!edit || busy) return;
    const text = edit.text.trim();
    if (!text) { setErr('Type a word'); return; }
    setBusy(true); setErr('');
    try {
      if (edit.old) { if (text.toLowerCase() !== edit.old) await Native.learnedEdit(edit.code, edit.old, text); }
      else await Native.learnedAdd(edit.code, text);
      setEdit(null); load();
    } catch (e: any) { setErr(String(e?.message || e)); }
    setBusy(false);
  };
  const remove = async (w: LW) => {
    try { await Native.learnedDelete(w.code, w.word); setEdit(null); load(); }
    catch (e: any) { Alert.alert('Delete failed', String(e?.message || e)); }
  };
  const clearAll = () => Alert.alert('Clear all learned words?', 'The keyboard forgets every word it learned from you, and what usually follows each word.', [
    {text: 'Cancel', style: 'cancel'},
    {text: 'Clear all', style: 'destructive', onPress: () => Native.clearUserDictionary().then(load)},
  ]);

  return (
    <View style={{flex: 1}}>
      <View style={{flexDirection: 'row', alignItems: 'center', paddingHorizontal: 8, paddingVertical: 6}}>
        <TouchableOpacity style={{padding: 8}} onPress={onBack}><Icon name="back" size={22} color={C.text} /></TouchableOpacity>
        <View style={{flex: 1}}>
          <Text style={{color: C.text, fontSize: 18, fontWeight: '700'}}>Learned words</Text>
          <Text style={{color: C.sub, fontSize: 12}}>{items ? `${items.length} word${items.length === 1 ? '' : 's'}` : 'Loading…'}</Text>
        </View>
        <TouchableOpacity style={{paddingHorizontal: 14, paddingVertical: 8, borderRadius: 10, backgroundColor: C.accent}} onPress={() => { setErr(''); setEdit({code: 'en', old: '', text: ''}); }}>
          <Text style={{color: '#0f1115', fontWeight: '700'}}>+ Add</Text>
        </TouchableOpacity>
      </View>
      <View style={{paddingHorizontal: 12}}>
        <Field value={q} onChangeText={setQ} placeholder="Search learned words" />
        <Text style={{color: C.sub, fontSize: 12, marginBottom: 4}}>
          Words show up here after you type them twice. Tap one to rename or delete it. Common dictionary words are not listed.
        </Text>
      </View>
      <FlatList
        data={shown}
        keyExtractor={i => i.code + ':' + i.word}
        contentContainerStyle={{paddingHorizontal: 12, paddingBottom: 24}}
        ListEmptyComponent={items ? <Text style={{color: C.sub, textAlign: 'center', marginTop: 32}}>{q ? 'No match.' : 'Nothing learned yet. Words you type twice appear here.'}</Text> : null}
        ListFooterComponent={items && items.length > 0 ? <Btn kind="ghost" title="Clear all learned words" onPress={clearAll} /> : null}
        renderItem={({item}) => (
          <TouchableOpacity onPress={() => { setErr(''); setEdit({code: item.code, old: item.word, text: item.word}); }}
            style={{flexDirection: 'row', alignItems: 'center', backgroundColor: C.card, borderRadius: 10, paddingLeft: 14, marginTop: 6}}>
            <View style={{flex: 1, paddingVertical: 10}}>
              <Text style={{color: C.text, fontSize: 16}}>{item.word}</Text>
              <Text style={{color: C.sub, fontSize: 12}}>{multi ? (LANG[item.code] || item.code) + ' · ' : ''}used {item.count}×</Text>
            </View>
            <TouchableOpacity style={{padding: 12}} onPress={() => setEdit({code: item.code, old: item.word, text: item.word})}><Icon name="edit" size={19} color={C.sub} /></TouchableOpacity>
            <TouchableOpacity style={{padding: 12}} onPress={() => remove(item)}><Icon name="delete" size={19} color={C.danger} /></TouchableOpacity>
          </TouchableOpacity>
        )}
      />
      <Modal visible={!!edit} transparent animationType="fade" onRequestClose={() => setEdit(null)}>
        <View style={{flex: 1, backgroundColor: '#000a', justifyContent: 'center', padding: 20}}>
          <View style={{backgroundColor: C.card, borderRadius: 14, padding: 16}}>
            <Text style={{color: C.text, fontSize: 17, fontWeight: '700', marginBottom: 4}}>{edit?.old ? 'Edit word' : 'Add a word'}</Text>
            <Field label={edit?.old ? 'Rename to' : 'Word'} value={edit?.text ?? ''} autoFocus onChangeText={(t: string) => { setErr(''); setEdit(e => e && {...e, text: t}); }} onSubmitEditing={save} />
            {!!err && <Text style={{color: C.danger, fontSize: 13}}>{err}</Text>}
            <Btn title={edit?.old ? 'Save' : 'Add'} onPress={save} />
            {!!edit?.old && <Btn kind="danger" title="Delete" onPress={() => remove({code: edit.code, word: edit.old, count: 0})} />}
            <Btn kind="ghost" title="Cancel" onPress={() => setEdit(null)} />
          </View>
        </View>
      </Modal>
    </View>
  );
}
