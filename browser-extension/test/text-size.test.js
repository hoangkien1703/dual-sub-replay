// Run all tests: node --test (from the browser-extension folder)
const assert = require('node:assert');
require('../data/text-size.js');
const { MIN_TEXT_SCALE, MAX_TEXT_SCALE, normalizeTextScale, storedFullscreenTextScale, overlayTextScale, textScaleLabel } = globalThis.DualSub;

// The app's range: 80% to 200% (DualSubUiState.kt MIN_FONT_SCALE, MAX_FONT_SCALE).
assert.strictEqual(MIN_TEXT_SCALE, 0.8);
assert.strictEqual(MAX_TEXT_SCALE, 2);

// Sizes stay inside the range; nothing stored, or anything broken, is 100%.
assert.strictEqual(normalizeTextScale(1.5), 1.5);
assert.strictEqual(normalizeTextScale('1.25'), 1.25); // a range input's value is a string
assert.strictEqual(normalizeTextScale(0.2), 0.8);
assert.strictEqual(normalizeTextScale(9), 2);
for (const broken of [undefined, null, '', ' ', 'big', NaN, Infinity, {}, []]) assert.strictEqual(normalizeTextScale(broken), 1, String(broken));

// Fullscreen follows the normal size until it is set.
assert.strictEqual(storedFullscreenTextScale(undefined), null);
assert.strictEqual(storedFullscreenTextScale(null), null);
assert.strictEqual(storedFullscreenTextScale(3), 2);
assert.strictEqual(overlayTextScale({}, false), 1);
assert.strictEqual(overlayTextScale({}, true), 1);
assert.strictEqual(overlayTextScale({ textScale: 1.4 }, true), 1.4);
assert.strictEqual(overlayTextScale({ textScale: 1.4, fullscreenTextScale: 1.8 }, true), 1.8);
assert.strictEqual(overlayTextScale({ textScale: 1.4, fullscreenTextScale: 1.8 }, false), 1.4);
assert.strictEqual(overlayTextScale(undefined), 1);

// Labels as the app shows them.
assert.strictEqual(textScaleLabel(1), '100%');
assert.strictEqual(textScaleLabel(1.35), '135%');
assert.strictEqual(textScaleLabel(undefined), '100%');

// Dragged subtitles: a share of the player's height, kept between 2% and 90%; anything else keeps the default place.
{
  const { normalizeOverlayLift } = globalThis.DualSub;
  assert.strictEqual(normalizeOverlayLift(0.3), 0.3);
  assert.strictEqual(normalizeOverlayLift(-1), 0.02);
  assert.strictEqual(normalizeOverlayLift(5), 0.9);
  for (const broken of [undefined, null, '0.3', NaN, Infinity, {}]) assert.strictEqual(normalizeOverlayLift(broken), null, String(broken));
}
