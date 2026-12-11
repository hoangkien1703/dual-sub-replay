// Subtitle size on the video, as the app's Text size and Fullscreen text size settings (ui/DualSubUiState.kt
// MIN_FONT_SCALE..MAX_FONT_SCALE and normalizeFontScale, ui/FullscreenTextSize.kt): 80% to 200%, 100% by default.
// Fullscreen follows the normal size until the user sets its own. Kept in chrome.storage.sync as textScale and
// fullscreenTextScale (absent until set).

const MIN_TEXT_SCALE = 0.8;
const MAX_TEXT_SCALE = 2;

// A stored size, kept inside the range; anything that is not a number (absent, broken) is 100%.
function normalizeTextScale(scale) {
  const value = typeof scale === 'number' ? scale : typeof scale === 'string' && scale.trim() ? Number(scale) : NaN;
  return Number.isFinite(value) ? Math.min(MAX_TEXT_SCALE, Math.max(MIN_TEXT_SCALE, value)) : 1;
}

// The fullscreen size the user set, or null while it follows the normal size.
const storedFullscreenTextScale = (scale) => (scale == null || scale === '' ? null : normalizeTextScale(scale));

// The size the overlay uses now: the fullscreen one in fullscreen, once set.
function overlayTextScale({ textScale, fullscreenTextScale } = {}, fullscreen = false) {
  const fullscreenScale = storedFullscreenTextScale(fullscreenTextScale);
  return fullscreen && fullscreenScale != null ? fullscreenScale : normalizeTextScale(textScale);
}

// "100%", as the app's label shows it.
const textScaleLabel = (scale) => `${Math.round(normalizeTextScale(scale) * 100)}%`;

// Where the subtitles sit over the video once the learner drags them: their bottom edge as a share of the player's
// height (0.02 to 0.9), kept in chrome.storage.sync as overlayLift. null (absent, broken) keeps the default place.
const MIN_OVERLAY_LIFT = 0.02;
const MAX_OVERLAY_LIFT = 0.9;
function normalizeOverlayLift(lift) {
  if (typeof lift !== 'number' || !Number.isFinite(lift)) return null;
  return Math.min(MAX_OVERLAY_LIFT, Math.max(MIN_OVERLAY_LIFT, lift));
}

globalThis.DualSub = Object.assign(globalThis.DualSub || {}, {
  normalizeOverlayLift,
  MIN_TEXT_SCALE,
  MAX_TEXT_SCALE,
  normalizeTextScale,
  storedFullscreenTextScale,
  overlayTextScale,
  textScaleLabel,
});
