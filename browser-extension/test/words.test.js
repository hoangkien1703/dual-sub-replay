// Run all tests: node --test (from the extension folder)
const assert = require('node:assert');
require('../data/words.js');
const { tokens, meanings, partOfSpeech } = globalThis.DualSub;

const words = (text, lang) => tokens(text, lang).filter((t) => t.word).map((t) => t.text);
assert.deepStrictEqual(words("I don't know, really.", 'en'), ["I", "don't", 'know', 'really']);
assert.ok(words('ご飯を食べる', 'ja').length >= 3); // Japanese has no spaces; the segmenter still splits it
assert.strictEqual(tokens('a, b', 'not a lang!').map((t) => t.text).join(''), 'a, b');

// The page uses DOMParser; this stand-in removes tags until none is left, as ai.js's cleanRow does.
const strip = (html) => {
  for (let before = null; before !== html; ) {
    before = html;
    html = html.replace(/<[^>]+>/g, '');
  }
  return html.trim();
};
const wiki = {
  en: [
    { partOfSpeech: 'Verb', language: 'English', definitions: [{ definition: 'to <a>move</a> fast' }, { definition: '<span></span>' }] },
    { partOfSpeech: 'Noun', language: 'English', definitions: [{ definition: 'a race' }] },
  ],
  ja: [{ partOfSpeech: 'Verb', language: 'Japanese', definitions: [{ definition: 'to eat' }] }],
};
assert.deepStrictEqual(meanings(wiki, 'en-US', strip), [
  { pos: 'Verb', defs: ['to move fast'] },
  { pos: 'Noun', defs: ['a race'] },
]);
assert.deepStrictEqual(meanings(wiki, 'ja', strip), [{ pos: 'Verb', defs: ['to eat'] }]);
assert.strictEqual(meanings({ mul: [{ partOfSpeech: 'Symbol', language: 'Translingual', definitions: [{ definition: 'x' }] }] }, 'fr', strip).length, 0);

// Part of speech, as the Android app's LanguageAwareTokenizer fallback rules.
const pos = (text, lang) => tokens(text, lang).filter((t) => t.word).map((t) => `${t.text}:${t.pos}`);
assert.deepStrictEqual(pos('The lazy dog quickly ran to them and barked', 'en'), [
  'The:particle', 'lazy:adjective', 'dog:noun', 'quickly:adverb', 'ran:noun', 'to:preposition', 'them:pronoun', 'and:conjunction', 'barked:verb',
]);
assert.strictEqual(partOfSpeech('It’s', 'en-GB'), 'noun'); // curly apostrophe is normalized, the word stays whole
assert.strictEqual(partOfSpeech('は', 'ja'), 'particle');
assert.strictEqual(partOfSpeech('食べる', 'ja'), 'verb');
assert.strictEqual(partOfSpeech('楽しい', 'ja'), 'adjective');
assert.strictEqual(partOfSpeech('casa', 'es'), 'other'); // no rules yet for other languages

// A mouse selection grows to whole words and drops the spaces at its ends.
{
  const { selectedTokens } = globalThis.DualSub;
  const line = tokens('I wrote three papers.', 'en'); // I, ' ', wrote, ' ', three, ' ', papers, '.'
  assert.deepStrictEqual(selectedTokens(line, 4, 16), [2, 6]); // 'ote three pa' → wrote … papers
  assert.deepStrictEqual(selectedTokens(line, 1, 3), [2, 2]); // ' w' → wrote
  assert.deepStrictEqual(selectedTokens(line, 0, 21), [0, 6]); // the whole line, without the full stop
  assert.strictEqual(selectedTokens(line, 20, 21), null); // only the full stop
}
