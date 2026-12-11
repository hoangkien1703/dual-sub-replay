const $ = (id) => document.getElementById(id);

// The app's languages; until the user picks one, the browser's language (or English) is selected.
for (const [code, name] of DualSub.TRANSLATION_LANGUAGES) $('target').append(new Option(name, code));
chrome.storage.sync.get({ target: '', translator: 'google' }, (v) => {
  $('target').value = v.target ? DualSub.targetCode(v.target) : DualSub.defaultTarget(chrome.i18n.getUILanguage());
  $('translator').value = v.translator;
  $('ai').hidden = v.translator !== 'ai';
});
$('target').onchange = () => chrome.storage.sync.set({ target: $('target').value });
$('translator').onchange = () => {
  $('ai').hidden = $('translator').value !== 'ai';
  chrome.storage.sync.set({ translator: $('translator').value });
};

// The AI service, key and model stay in this browser (storage.local, never synced); the key goes only to that service.
for (const [id, service] of Object.entries(DualSub.AI_SERVICES)) $('service').append(new Option(service.label, id));
function showService() {
  const service = DualSub.AI_SERVICES[$('service').value];
  $('get-key').href = service.keys;
  $('model').placeholder = service.model;
  $('key-note').textContent = `Your key stays in this browser, unencrypted in the Chrome profile, and is sent only to ${service.label}.`;
}
chrome.storage.local.get({ ai: {} }, ({ ai }) => {
  $('service').value = ai.service || 'gemini';
  $('key').value = ai.key || '';
  $('model').value = ai.model || '';
  showService();
});
// Saved on change (not on each keystroke): every save makes open videos translate again.
const saveAi = () => chrome.storage.local.set({ ai: { service: $('service').value, key: $('key').value.trim(), model: $('model').value.trim() } });
$('service').onchange = () => {
  showService();
  saveAi();
};
$('key').onchange = saveAi;
$('model').onchange = saveAi;

// Subtitle size, as the app's Text size and Fullscreen text size. Fullscreen follows the normal size until it is
// moved. Saved when a slider is let go (storage.sync limits writes), shown while it moves.
let fullscreenSet = false;
for (const id of ['text-size', 'fullscreen-size']) Object.assign($(id), { min: DualSub.MIN_TEXT_SCALE, max: DualSub.MAX_TEXT_SCALE });
function showTextSize() {
  if (!fullscreenSet) $('fullscreen-size').value = $('text-size').value;
  $('text-size-value').textContent = DualSub.textScaleLabel($('text-size').value);
  $('fullscreen-size-value').textContent = DualSub.textScaleLabel($('fullscreen-size').value);
}
chrome.storage.sync.get({ textScale: 1, fullscreenTextScale: null }, (v) => {
  const fullscreen = DualSub.storedFullscreenTextScale(v.fullscreenTextScale);
  fullscreenSet = fullscreen != null;
  $('text-size').value = DualSub.normalizeTextScale(v.textScale);
  if (fullscreenSet) $('fullscreen-size').value = fullscreen;
  showTextSize();
});
$('text-size').oninput = showTextSize;
$('fullscreen-size').oninput = () => {
  fullscreenSet = true;
  showTextSize();
};
$('text-size').onchange = () => chrome.storage.sync.set({ textScale: DualSub.normalizeTextScale($('text-size').value) });
$('fullscreen-size').onchange = () => chrome.storage.sync.set({ fullscreenTextScale: DualSub.normalizeTextScale($('fullscreen-size').value) });

// Learning options, also in the panel's settings sheet on YouTube.
chrome.storage.sync.get({ blurTranslations: false, shortcuts: true, overlayLift: null }, (v) => {
  $('blur').checked = v.blurTranslations === true;
  $('shortcuts').checked = v.shortcuts !== false;
  $('reset-position').disabled = DualSub.normalizeOverlayLift(v.overlayLift) == null;
});
$('blur').onchange = () => chrome.storage.sync.set({ blurTranslations: $('blur').checked });
$('shortcuts').onchange = () => chrome.storage.sync.set({ shortcuts: $('shortcuts').checked });
$('reset-position').onclick = () => {
  chrome.storage.sync.remove('overlayLift');
  $('reset-position').disabled = true;
};

DualSub.savedWords().then((words) => ($('count').textContent = words.length));
$('open').onclick = () => chrome.tabs.create({ url: chrome.runtime.getURL('ui/saved-words.html') });
const openGuide = (e) => {
  e?.preventDefault();
  chrome.tabs.create({ url: chrome.runtime.getURL('ui/guide.html') });
};
$('guide').onclick = openGuide;
$('how').onclick = openGuide;
