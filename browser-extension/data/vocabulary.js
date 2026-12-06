// Saved words in chrome.storage.local ("words") and their FSRS-5 review schedule.
// Port of the Android app's data/FsrsScheduler.kt, data/SavedWord.kt, and VocabularyRepository.kt.

const MINUTE_MS = 60_000;
const DAY_MS = 86_400_000;
const RATINGS = ['again', 'hard', 'good', 'easy'];

const FSRS_WEIGHTS = [
  0.40255, 1.18385, 3.173, 15.69105, 7.1949, 0.5345, 1.4604, 0.0046, 1.54575, 0.1192,
  1.01925, 1.9395, 0.11, 0.29605, 2.2698, 0.2315, 2.9898, 0.51655, 0.6621,
];
const FSRS_DESIRED_RETENTION = 0.9;
const FSRS_DECAY = -0.5;
const FSRS_FACTOR = 19 / 81;
const FSRS_MIN_DIFFICULTY = 1;
const FSRS_MAX_DIFFICULTY = 10;
const FSRS_MIN_STABILITY = 0.1;
const FSRS_LEGACY_DIFFICULTY = 5;
const FSRS_AGAIN_MS = 10 * MINUTE_MS;
const FSRS_MAX_INTERVAL_DAYS = 3650;

const fsrsClamp = (v, lo, hi) => Math.min(Math.max(v, lo), hi);
const fsrsGrade = (rating) => ({ again: 1, hard: 2, good: 3, easy: 4 }[rating] || 3);
const fsrsInitialStability = (grade) => Math.max(FSRS_MIN_STABILITY, FSRS_WEIGHTS[grade - 1]);
const fsrsInitialDifficulty = (grade) => fsrsClamp(FSRS_WEIGHTS[4] - Math.exp(FSRS_WEIGHTS[5] * (grade - 1)) + 1, FSRS_MIN_DIFFICULTY, FSRS_MAX_DIFFICULTY);
const fsrsForgettingCurve = (elapsedDays, stability) => Math.pow(1 + FSRS_FACTOR * elapsedDays / stability, FSRS_DECAY);

function fsrsNextDifficulty(difficulty, grade) {
  const delta = -FSRS_WEIGHTS[6] * (grade - 3);
  const damped = difficulty + delta * (10 - difficulty) / 9;
  const meanReverted = FSRS_WEIGHTS[7] * fsrsInitialDifficulty(4) + (1 - FSRS_WEIGHTS[7]) * damped;
  return fsrsClamp(meanReverted, FSRS_MIN_DIFFICULTY, FSRS_MAX_DIFFICULTY);
}

const fsrsShortTermStability = (stability, grade) =>
  Math.max(FSRS_MIN_STABILITY, stability * Math.exp(FSRS_WEIGHTS[17] * (grade - 3 + FSRS_WEIGHTS[18])));

function fsrsNextRecallStability(difficulty, stability, retrievability, grade) {
  const hardPenalty = grade === 2 ? FSRS_WEIGHTS[15] : 1;
  const easyBonus = grade === 4 ? FSRS_WEIGHTS[16] : 1;
  const growth = Math.exp(FSRS_WEIGHTS[8]) * (11 - difficulty) * Math.pow(stability, -FSRS_WEIGHTS[9]) *
    (Math.exp(FSRS_WEIGHTS[10] * (1 - retrievability)) - 1) * hardPenalty * easyBonus;
  return Math.max(FSRS_MIN_STABILITY, stability * (1 + growth));
}

function fsrsNextForgetStability(difficulty, stability, retrievability) {
  const computed = FSRS_WEIGHTS[11] * Math.pow(difficulty, -FSRS_WEIGHTS[12]) *
    (Math.pow(stability + 1, FSRS_WEIGHTS[13]) - 1) * Math.exp(FSRS_WEIGHTS[14] * (1 - retrievability));
  return Math.max(FSRS_MIN_STABILITY, Math.min(stability, computed));
}

function fsrsNextIntervalDays(stability) {
  const raw = (stability / FSRS_FACTOR) * (Math.pow(FSRS_DESIRED_RETENTION, 1 / FSRS_DECAY) - 1);
  return fsrsClamp(Math.round(raw), 1, FSRS_MAX_INTERVAL_DAYS);
}

function fsrsExistingState(word) {
  if (Number.isFinite(word.fsrsStability) && word.fsrsStability > 0 && Number.isFinite(word.fsrsDifficulty)) {
    return {
      stability: Math.max(FSRS_MIN_STABILITY, word.fsrsStability),
      difficulty: fsrsClamp(word.fsrsDifficulty, FSRS_MIN_DIFFICULTY, FSRS_MAX_DIFFICULTY),
      reps: Math.max(0, Math.trunc(word.fsrsReps || 0)),
      lapses: Math.max(0, Math.trunc(word.fsrsLapses || 0)),
      lastReviewAt: Math.max(0, Math.trunc(word.fsrsLastReviewAt || 0)),
    };
  }
  const intervalMs = Number.isFinite(word.intervalMs) ? word.intervalMs : 0;
  if (intervalMs >= DAY_MS) {
    const dueAt = Number.isFinite(word.dueAt) ? word.dueAt : 0;
    return {
      stability: fsrsClamp(intervalMs / DAY_MS, FSRS_MIN_STABILITY, FSRS_MAX_INTERVAL_DAYS),
      difficulty: FSRS_LEGACY_DIFFICULTY,
      reps: 1,
      lapses: 0,
      lastReviewAt: dueAt > intervalMs ? dueAt - intervalMs : 0,
    };
  }
  return null;
}

// Schedule [word] for [rating] at [now] ms, matching Android's FsrsScheduler.review.
function reviewWord(word, rating, now = Date.now()) {
  const grade = fsrsGrade(rating);
  const existing = fsrsExistingState(word || {});
  let stability;
  let difficulty;
  let reps;
  let lapses;
  if (!existing) {
    stability = fsrsInitialStability(grade);
    difficulty = fsrsInitialDifficulty(grade);
    reps = 1;
    lapses = grade === 1 ? 1 : 0;
  } else {
    const elapsedDays = existing.lastReviewAt > 0
      ? Math.max(0, (now - existing.lastReviewAt) / DAY_MS)
      : Math.max(0, (word.intervalMs || 0) / DAY_MS);
    const retrievability = fsrsForgettingCurve(elapsedDays, existing.stability);
    difficulty = fsrsNextDifficulty(existing.difficulty, grade);
    if (elapsedDays < 1) stability = fsrsShortTermStability(existing.stability, grade);
    else if (grade === 1) stability = fsrsNextForgetStability(existing.difficulty, existing.stability, retrievability);
    else stability = fsrsNextRecallStability(existing.difficulty, existing.stability, retrievability, grade);
    reps = existing.reps + 1;
    lapses = grade === 1 ? existing.lapses + 1 : existing.lapses;
  }
  const intervalMs = grade === 1 ? FSRS_AGAIN_MS : fsrsNextIntervalDays(stability) * DAY_MS;
  return {
    ...word,
    dueAt: now + intervalMs,
    intervalMs,
    fsrsStability: stability,
    fsrsDifficulty: difficulty,
    fsrsReps: reps,
    fsrsLapses: lapses,
    fsrsLastReviewAt: now,
  };
}

// Next review interval after [rating] for a word with [previous] ms interval, as Android's reviewInterval.
function reviewInterval(previous, rating) {
  return reviewWord({ dueAt: 0, intervalMs: Math.max(0, previous || 0) }, rating, 0).intervalMs;
}

// The same word from the same line gets the same id, so saving it again updates it instead of adding a copy.
const wordId = (word, sentence) => `${word}\n${sentence}`;

// Every saved word, newest first. Words saved before ids and review data existed get them here.
async function savedWords() {
  const { words = [] } = await chrome.storage.local.get('words');
  return words.map((w) => ({
    dueAt: 0, intervalMs: 0, pos: 'other', fsrsStability: null, fsrsDifficulty: null, fsrsReps: 0, fsrsLapses: 0, fsrsLastReviewAt: 0,
    ...w, id: w.id || wordId(w.word, w.sentence),
  }));
}

async function saveWord(entry) {
  const words = await savedWords();
  const id = wordId(entry.word, entry.sentence);
  const old = words.find((w) => w.id === id);
  const word = {
    ...entry, id, added: old ? old.added : Date.now(),
    dueAt: old ? old.dueAt : 0, intervalMs: old ? old.intervalMs : 0,
    fsrsStability: old ? old.fsrsStability : null, fsrsDifficulty: old ? old.fsrsDifficulty : null,
    fsrsReps: old ? old.fsrsReps : 0, fsrsLapses: old ? old.fsrsLapses : 0, fsrsLastReviewAt: old ? old.fsrsLastReviewAt : 0,
  };
  if (!entry.notes && old?.notes) word.notes = old.notes; // saving again keeps the notes, as the app's mergeResaved
  await chrome.storage.local.set({ words: [word, ...words.filter((w) => w.id !== id)] });
}

async function updateWord(id, change) {
  const words = await savedWords();
  await chrome.storage.local.set({ words: words.map((w) => (w.id === id ? { ...w, ...change } : w)) });
}

async function deleteWord(id) {
  const words = await savedWords();
  await chrome.storage.local.set({ words: words.filter((w) => w.id !== id) });
}

// Practice transfer in the Android app's formats (docs/practice-transfer.md there, data/PracticeTransfer.kt),
// so words move between the phone and the browser.
const MAX_TRANSFER_RECORDS = 20_000;
const MAX_NOTES = 5000;
const LANGUAGE_TAG = /^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$/;
const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/;
const TSV_COLUMNS = ['word', 'meaning', 'reading', 'wordLanguage', 'meaningLanguage', 'sentence', 'translatedSentence', 'source', 'startMs', 'endMs', 'deck', 'sourceTitle', 'notes', 'thirdSentence', 'thirdLanguage'];

// One saved word as Android's encodeWord writes it.
function androidWord(w) {
  const startMs = Math.round((w.time || 0) * 1000);
  const endMs = Math.max(startMs, Math.round((w.end ?? w.time ?? 0) * 1000));
  return {
    id: w.id, word: w.word, reading: null, wordLanguage: w.lang || 'en', meaningLanguage: w.target || 'fa', meaning: w.translation || w.word,
    sentence: w.sentence || '', translatedSentence: w.sentenceTr || null, videoId: w.videoId || null, startMs, endMs, translated: false,
    online: VIDEO_ID.test(w.videoId || '') && endMs > startMs, dueAt: w.dueAt || 0, intervalMs: w.intervalMs || 0, deck: null,
    sourceTitle: w.title || null, ...(w.notes && { notes: w.notes }),
    ...(Number.isFinite(w.fsrsStability) && w.fsrsStability > 0 && { fsrsStability: w.fsrsStability }),
    ...(Number.isFinite(w.fsrsDifficulty) && w.fsrsDifficulty >= FSRS_MIN_DIFFICULTY && w.fsrsDifficulty <= FSRS_MAX_DIFFICULTY && { fsrsDifficulty: w.fsrsDifficulty }),
    ...(w.fsrsReps > 0 && { fsrsReps: Math.trunc(w.fsrsReps) }),
    ...(w.fsrsLapses > 0 && { fsrsLapses: Math.trunc(w.fsrsLapses) }),
    ...(w.fsrsLastReviewAt > 0 && { fsrsLastReviewAt: Math.trunc(w.fsrsLastReviewAt) }),
  };
}

const exportBackup = (words) => JSON.stringify({ format: 'DualSubReplay', version: 1, words: words.map(androidWord) }, null, 2);

function exportAnkiTsv(words) {
  const quote = (value) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const rows = words.map(androidWord).map((w) =>
    [w.word, w.meaning, '', w.wordLanguage, w.meaningLanguage, w.sentence, w.translatedSentence, w.videoId ? `https://www.youtube.com/watch?v=${w.videoId}` : '',
      w.startMs, w.endMs, '', w.sourceTitle, w.notes, '', ''].map(quote).join('\t'));
  return `#separator:Tab\n#html:false\n#columns:${TSV_COLUMNS.join('\t')}\n${rows.join('\n')}`;
}

// An Android (or DualSub) JSON backup's words in this extension's shape; [partOfSpeech] colors them.
// Invalid records are counted and skipped, with Android's validateTransferWord rules.
function parseBackup(text, partOfSpeech) {
  const json = JSON.parse(text.replace(/^﻿/, ''));
  if (json.format !== 'DualSubReplay' || json.version !== 1 || !Array.isArray(json.words)) throw new Error('Unsupported backup format or version.');
  if (json.words.length > MAX_TRANSFER_RECORDS) throw new Error('Import exceeds 20,000 records.');
  let invalid = 0;
  const words = [];
  for (const j of json.words) {
    const valid = j && typeof j.id === 'string' && j.id.trim() && typeof j.word === 'string' && j.word.trim() && typeof j.meaning === 'string' && j.meaning.trim() &&
      LANGUAGE_TAG.test(j.wordLanguage) && LANGUAGE_TAG.test(j.meaningLanguage) && typeof j.sentence === 'string' &&
      Number.isFinite(j.startMs) && j.startMs >= 0 && Number.isFinite(j.endMs) && j.endMs >= j.startMs &&
      (j.videoId == null || j.videoId === '' || VIDEO_ID.test(j.videoId)) && !(j.dueAt < 0) && !(j.intervalMs < 0);
    if (!valid) {
      invalid++;
      continue;
    }
    const fsrsStability = Number.isFinite(j.fsrsStability) && j.fsrsStability > 0 ? j.fsrsStability : null;
    const fsrsDifficulty = Number.isFinite(j.fsrsDifficulty) && j.fsrsDifficulty >= FSRS_MIN_DIFFICULTY && j.fsrsDifficulty <= FSRS_MAX_DIFFICULTY ? j.fsrsDifficulty : null;
    words.push({
      id: j.id, word: j.word, pos: partOfSpeech(j.word, j.wordLanguage), translation: j.meaning, meanings: [], sentence: j.sentence,
      sentenceTr: j.translatedSentence || '', lang: j.wordLanguage, target: j.meaningLanguage, videoId: j.videoId || null,
      title: typeof j.sourceTitle === 'string' ? j.sourceTitle.replace(/\s+/g, ' ').trim().slice(0, 200) : '',
      time: j.startMs / 1000, end: j.endMs / 1000, added: Date.now(), dueAt: j.dueAt || 0, intervalMs: j.intervalMs || 0,
      fsrsStability, fsrsDifficulty,
      fsrsReps: Number.isFinite(j.fsrsReps) && j.fsrsReps > 0 ? Math.trunc(j.fsrsReps) : 0,
      fsrsLapses: Number.isFinite(j.fsrsLapses) && j.fsrsLapses > 0 ? Math.trunc(j.fsrsLapses) : 0,
      fsrsLastReviewAt: Number.isFinite(j.fsrsLastReviewAt) && j.fsrsLastReviewAt > 0 ? Math.trunc(j.fsrsLastReviewAt) : 0,
      notes: String(j.notes || j.personalNotes || '').slice(0, MAX_NOTES), // personalNotes: Triple Sub Replay's backups, as Android reads them
    });
  }
  return { words, invalid };
}

// [incoming] added to [existing]; a word whose id is already saved keeps the saved copy (Android's keep-existing default).
function mergeImport(existing, incoming) {
  const ids = new Set(existing.map((w) => w.id));
  const added = [];
  for (const w of incoming) if (!ids.has(w.id)) ids.add(w.id), added.push(w); // the first of duplicates in one file wins
  return { words: [...added, ...existing], added: added.length, duplicates: incoming.length - added.length };
}

async function importBackup(text, partOfSpeech) {
  const { words: incoming, invalid } = parseBackup(text, partOfSpeech);
  const result = mergeImport(await savedWords(), incoming);
  await chrome.storage.local.set({ words: result.words });
  return { added: result.added, duplicates: result.duplicates, invalid };
}

globalThis.DualSub = Object.assign(globalThis.DualSub || {}, {
  DAY_MS, RATINGS, reviewInterval, reviewWord, savedWords, saveWord, updateWord, deleteWord,
  exportBackup, exportAnkiTsv, parseBackup, mergeImport, importBackup,
});
