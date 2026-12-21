// Line flash quiz: a sample Mods (beta) widget. It talks to the app only through window.dsrModBridge.
(function () {
  "use strict";
  var bridge = window.dsrModBridge;
  var pending = {};
  var nextId = 1;
  var cue = null;

  function call(method, params) {
    return new Promise(function (resolve, reject) {
      if (!bridge) { reject(new Error("NO_BRIDGE")); return; }
      var requestId = "req-" + nextId++;
      pending[requestId] = { resolve: resolve, reject: reject };
      bridge.postMessage(JSON.stringify({ requestId: requestId, method: method, params: params || {} }));
    });
  }

  if (bridge) {
    bridge.onmessage = function (event) {
      var answer;
      try { answer = JSON.parse(event.data); } catch (e) { return; }
      var waiting = pending[answer.requestId];
      if (!waiting) return;
      delete pending[answer.requestId];
      if (answer.ok) waiting.resolve(answer.data); else waiting.reject(new Error(answer.error));
    };
  }

  var status = document.getElementById("status");
  var line = document.getElementById("line");
  var translation = document.getElementById("translation");

  function load() {
    translation.classList.add("hidden");
    call("getCurrentLine").then(function (data) {
      cue = data;
      if (!cue) {
        status.textContent = "Play a video with subtitles, then tap New line.";
        line.textContent = "";
        translation.textContent = "";
        return;
      }
      status.textContent = "What does this line mean?";
      line.textContent = cue.text;
      translation.textContent = cue.translation || "(no translation yet)";
    }).catch(function (error) {
      status.textContent = "The app said: " + error.message;
    });
  }

  document.getElementById("reveal").addEventListener("click", function () {
    translation.classList.remove("hidden");
  });
  document.getElementById("replay").addEventListener("click", function () {
    if (!cue) return;
    call("seekTo", { positionMs: cue.startMs }).then(function () {
      return call("setPlaying", { playing: true });
    }).catch(function (error) { status.textContent = "The app said: " + error.message; });
  });
  document.getElementById("next").addEventListener("click", load);

  load();
})();
