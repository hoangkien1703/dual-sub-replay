// A test page script for the mod browser. It runs only on example.com, and only after the learner allows that site.
// window.dsrMod is all it gets from the app: postCaption(text) and postSubtitles(vttOrSrtText). Nothing comes back.
var lines = Array.prototype.map.call(document.querySelectorAll('h1, p'), function (el) {
  return el.textContent.replace(/\s+/g, ' ').trim();
}).filter(Boolean);
var next = 0;
function show() {
  if (!lines.length) return;
  window.dsrMod.postCaption(lines[next % lines.length]);
  next += 1;
}
show();
setInterval(show, 3000);
