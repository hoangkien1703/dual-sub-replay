// Run all tests: node --test (from the extension folder)
const assert = require('node:assert');
require('../data/vocabulary.js');
const { reviewInterval, reviewWord, DAY_MS } = globalThis.DualSub;

// FSRS-5 intervals and state transitions (must match Android's FsrsSchedulerTest golden vectors).
const t0 = 1_700_000_000_000;
const fresh = { dueAt: 0, intervalMs: 0 };
assert.strictEqual(reviewWord(fresh, 'again', t0).intervalMs, 600_000);
assert.strictEqual(reviewWord(fresh, 'hard', t0).intervalMs, DAY_MS);
assert.strictEqual(reviewWord(fresh, 'good', t0).intervalMs, 3 * DAY_MS);
assert.strictEqual(reviewWord(fresh, 'easy', t0).intervalMs, 16 * DAY_MS);

const r1 = reviewWord(fresh, 'good', t0);
const r2 = reviewWord(r1, 'good', t0 + 3 * DAY_MS);
assert.strictEqual(r2.intervalMs, 11 * DAY_MS);
assert.strictEqual(r2.fsrsReps, 2);
assert.strictEqual(r2.fsrsLapses, 0);
const r3 = reviewWord(r2, 'easy', r2.fsrsLastReviewAt + r2.intervalMs);
assert.strictEqual(r3.intervalMs, 82 * DAY_MS);
const lapsed = reviewWord(r2, 'again', r2.fsrsLastReviewAt + r2.intervalMs);
assert.strictEqual(lapsed.intervalMs, 600_000);
assert.strictEqual(lapsed.fsrsLapses, 1);
const recovered = reviewWord(lapsed, 'good', lapsed.fsrsLastReviewAt + 600_000);
assert.strictEqual(recovered.intervalMs, 3 * DAY_MS);

// Legacy cards (no FSRS metadata, intervalMs >= 1 day) seed stability from intervalMs.
const legacy = { dueAt: t0, intervalMs: 10 * DAY_MS };
assert.strictEqual(reviewWord(legacy, 'again', t0).intervalMs, 600_000);
assert.strictEqual(reviewWord(legacy, 'hard', t0).intervalMs, 15 * DAY_MS);
assert.strictEqual(reviewWord(legacy, 'good', t0).intervalMs, 33 * DAY_MS);
assert.strictEqual(reviewWord(legacy, 'easy', t0).intervalMs, 79 * DAY_MS);
assert.strictEqual(reviewInterval(3000 * DAY_MS, 'easy'), 3650 * DAY_MS); // capped at ten years

// Practice transfer in the Android app's formats.
const { exportBackup, exportAnkiTsv, parseBackup, mergeImport } = globalThis.DualSub;
const pos = () => 'noun';
const saved = {
  id: 'a1', word: 'procrastination', pos: 'noun', translation: 'به تعویق انداختن', meanings: [], sentence: 'It is about procrastination.',
  sentenceTr: 'درباره تعلل است.', lang: 'en', target: 'fa', videoId: 'arj7oStGLkU', title: 'TED "talk"', time: 3, end: 6.5,
  added: 1, dueAt: 5, intervalMs: DAY_MS, notes: 'line one\nline two',
};
const backup = JSON.parse(exportBackup([saved]));
assert.strictEqual(backup.format, 'DualSubReplay');
assert.strictEqual(backup.version, 1);
assert.deepStrictEqual(backup.words[0], {
  id: 'a1', word: 'procrastination', reading: null, wordLanguage: 'en', meaningLanguage: 'fa', meaning: 'به تعویق انداختن',
  sentence: 'It is about procrastination.', translatedSentence: 'درباره تعلل است.', videoId: 'arj7oStGLkU', startMs: 3000, endMs: 6500,
  translated: false, online: true, dueAt: 5, intervalMs: DAY_MS, deck: null, sourceTitle: 'TED "talk"', notes: 'line one\nline two',
});
// Round trip keeps what a word needs, including optional FSRS metadata when reviewed.
const reviewedSaved = reviewWord(saved, 'good', t0);
const [back] = parseBackup(exportBackup([reviewedSaved]), pos).words;
for (const key of ['id', 'word', 'translation', 'sentence', 'sentenceTr', 'lang', 'target', 'videoId', 'title', 'time', 'end', 'dueAt', 'intervalMs', 'fsrsStability', 'fsrsDifficulty', 'fsrsReps', 'fsrsLapses', 'fsrsLastReviewAt', 'notes']) {
  assert.deepStrictEqual(back[key], reviewedSaved[key], key);
}
// An Android record (no meanings, personalNotes from Triple Sub Replay) imports; invalid ones are counted and skipped.
const android = JSON.stringify({
  format: 'DualSubReplay', version: 1,
  words: [
    { id: 'x', word: '食べる', reading: 'たべる', wordLanguage: 'ja', meaningLanguage: 'fa', meaning: 'خوردن', sentence: 'ご飯を食べる', translatedSentence: null,
      videoId: null, startMs: 0, endMs: 0, translated: false, online: false, dueAt: 0, intervalMs: 0, deck: null, sourceTitle: null, personalNotes: 'n' },
    { id: 'bad-language', word: 'w', wordLanguage: 'english', meaningLanguage: 'fa', meaning: 'm', sentence: '', startMs: 0, endMs: 0 },
    { id: 'bad-video', word: 'w', wordLanguage: 'en', meaningLanguage: 'fa', meaning: 'm', sentence: '', videoId: 'short', startMs: 0, endMs: 0 },
    { id: 'no-meaning', word: 'w', wordLanguage: 'en', meaningLanguage: 'fa', meaning: '', sentence: '', startMs: 0, endMs: 0 },
  ],
});
const parsed = parseBackup(android, pos);
assert.strictEqual(parsed.invalid, 3);
assert.strictEqual(parsed.words[0].notes, 'n');
assert.strictEqual(parsed.words[0].translation, 'خوردن');
assert.throws(() => parseBackup('{"format":"Other","version":1,"words":[]}', pos), /Unsupported/);
// Keep-existing: a saved id keeps the saved copy; repeating an import adds nothing.
const merged = mergeImport([saved], [{ ...saved, translation: 'changed' }, parsed.words[0], parsed.words[0]]);
assert.strictEqual(merged.added, 1);
assert.strictEqual(merged.duplicates, 2);
assert.strictEqual(merged.words.find((w) => w.id === 'a1').translation, 'به تعویق انداختن');
assert.strictEqual(mergeImport(merged.words, parsed.words).added, 0);
// Anki TSV: Android's header lines and columns, every field quoted, quotes doubled, a newline kept inside quotes.
const tsv = exportAnkiTsv([saved]).split('\n');
assert.deepStrictEqual(tsv.slice(0, 2), ['#separator:Tab', '#html:false']);
assert.strictEqual(tsv[2], '#columns:word\tmeaning\treading\twordLanguage\tmeaningLanguage\tsentence\ttranslatedSentence\tsource\tstartMs\tendMs\tdeck\tsourceTitle\tnotes\tthirdSentence\tthirdLanguage');
assert.ok(tsv[3].startsWith('"procrastination"\t"به تعویق انداختن"\t""\t"en"\t"fa"'));
assert.ok(tsv[3].includes('"https://www.youtube.com/watch?v=arj7oStGLkU"\t"3000"\t"6500"\t""\t"TED ""talk"""\t"line one'));

// Saving a word again keeps its notes unless the new copy has its own (the app's mergeResaved).
{
  const store = {};
  globalThis.chrome = { storage: { local: { get: async (key) => ({ [key]: store[key] }), set: async (values) => Object.assign(store, values) } } };
  const { saveWord, savedWords } = globalThis.DualSub;
  (async () => {
    const entry = { word: 'give up', sentence: 'Never give up.', translation: 'تسلیم شدن' };
    await saveWord({ ...entry, notes: 'phrasal verb' });
    await saveWord({ ...entry, translation: 'دست کشیدن', notes: '' });
    let [w] = await savedWords();
    assert.deepStrictEqual([w.translation, w.notes, store.words.length], ['دست کشیدن', 'phrasal verb', 1]);
    await saveWord({ ...entry, notes: 'new note' });
    [w] = await savedWords();
    assert.strictEqual(w.notes, 'new note');
  })();
}
