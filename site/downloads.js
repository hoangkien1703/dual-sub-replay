// Shows the combined total of GitHub release downloads and Google Play installs in
// [data-download-count] elements.
// Only real GitHub downloads count (owner pick 2026-11-11): APKs and update patches of published
// releases, not update-info.json (the app's daily update check), .sha256 files or the preview
// prerelease. tools/download_badge.py counts GitHub the same way and adds Google Play installs
// daily into download-stats.json and downloads.json.
(function () {
  var targets = document.querySelectorAll('[data-download-count]');
  if (!targets.length || !window.fetch) return;

  var CACHE_KEY = 'dualsub-download-count-v3';
  var COUNTED = ['.apk', '.patch'];
  var CACHE_MS = 60 * 60 * 1000;
  var API = 'https://api.github.com/repos/hoangkien1703/dual-sub-replay/releases?per_page=100&page=';

  function show(total) {
    var formatted = total.toLocaleString(document.documentElement.lang || 'en');
    targets.forEach(function (el) {
      el.textContent = formatted + (el.getAttribute('data-suffix') || '');
      el.hidden = false;
    });
  }

  try {
    var cached = JSON.parse(localStorage.getItem(CACHE_KEY) || 'null');
    if (cached && Date.now() - cached.at < CACHE_MS) return show(cached.total);
  } catch (e) {}

  function count(page, total) {
    return fetch(API + page)
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (releases) {
        releases.forEach(function (release) {
          if (release.prerelease || release.draft) return;
          release.assets.forEach(function (asset) {
            var counted = COUNTED.some(function (suffix) {
              return asset.name.slice(-suffix.length) === suffix;
            });
            if (counted) total += asset.download_count;
          });
        });
        return releases.length === 100 && page < 10 ? count(page + 1, total) : total;
      });
  }

  // The Pages workflow publishes daily GitHub + Play totals in download-stats.json and the
  // README badge in downloads.json. Show the daily total right away, then add the live GitHub
  // count to the daily Play count once GitHub finishes paginating.
  var scriptSrc = document.currentScript && document.currentScript.src
    ? document.currentScript.src
    : location.href;
  var statsUrl = new URL('download-stats.json', scriptSrc);
  var badgeUrl = new URL('downloads.json', scriptSrc);
  var liveShown = false;

  var statsPromise = fetch(statsUrl).then(function (r) {
    if (!r.ok) throw new Error(r.status);
    return r.json();
  }).then(function (data) {
    if (!data || typeof data.total !== 'number') return null;
    if (!liveShown && data.total > 0) show(data.total);
    return data;
  }).catch(function () {
    return fetch(badgeUrl).then(function (r) {
      if (r.ok) return r.json();
    }).then(function (data) {
      if (data && typeof data.message === 'string' && !liveShown && targets[0].hidden) {
        show(data.message);
      }
      return null;
    }).catch(function () { return null; });
  });

  count(1, 0).then(function (githubTotal) {
    if (!githubTotal) return;
    return statsPromise.then(function (stats) {
      var playTotal = stats && typeof stats.play === 'number' && stats.play > 0 ? stats.play : 0;
      var combined = githubTotal + playTotal;
      if (stats && typeof stats.total === 'number' && stats.total > combined) {
        combined = stats.total;
      }
      liveShown = true;
      show(combined);
      try { localStorage.setItem(CACHE_KEY, JSON.stringify({ total: combined, at: Date.now() })); } catch (e) {}
    });
  }).catch(function () {});
})();

// When the GitHub app is installed, Chrome hands the github.com APK link to it and the app's
// in-app browser never finishes the download. Once a visitor has tapped a download link and
// comes back to the page, show the [data-download-backup] links to the site's own APK copy.
(function () {
  var backups = document.querySelectorAll('[data-download-backup]');
  if (!backups.length) return;

  var STATE_KEY = 'dualsub-download-tapped';
  var tapped = false;

  function reveal() {
    backups.forEach(function (el) { el.hidden = false; });
  }

  try {
    if (sessionStorage.getItem(STATE_KEY)) reveal();
  } catch (e) {}

  document.addEventListener('click', function (event) {
    var link = event.target.closest && event.target.closest('a[href$="/releases/latest/download/DualSub-Replay.apk"]');
    if (!link) return;
    tapped = true;
    try { sessionStorage.setItem(STATE_KEY, '1'); } catch (e) {}
  });

  function onReturn() {
    if (tapped && document.visibilityState === 'visible') reveal();
  }
  document.addEventListener('visibilitychange', onReturn);
  window.addEventListener('pageshow', onReturn);
  window.addEventListener('focus', onReturn);
})();

// Enhance GitHub star visibility without crowding the hero:
// 1) Mirror the localized "Star on GitHub" label onto the navbar GitHub pill and show the live star count on the closing button.
// 2) Show a lightweight, dismissible post-download star prompt right after a visitor taps an APK download link.
(function () {
  var REPO_URL = 'https://github.com/hoangkien1703/dual-sub-replay';
  var TOAST_DISMISSED_KEY = 'dualsub-star-toast-dismissed';
  var STAR_TOAST_TEXT = {
    'en': 'Downloading Linami… Enjoying it? Support the project on GitHub.',
    'vi': 'Đang tải Linami… Thấy hữu ích? Hãy tặng 1 sao trên GitHub để ủng hộ nhé.',
    'zh-cn': '正在下载 Linami… 觉得好用？欢迎在 GitHub 点个 Star 支持我们。',
    'zh-tw': '正在下載 Linami… 覺得好用嗎？歡迎在 GitHub 給顆星支持我們。',
    'ja': 'Linami をダウンロード中… 気に入ったら GitHub でスターをお願いします。',
    'ko': 'Linami 다운로드 중… 마음에 드셨다면 GitHub 스타로 응원해 주세요.',
    'es': 'Descargando Linami… ¿Te gusta? Apoya el proyecto con una estrella en GitHub.',
    'pt-br': 'Baixando o Linami… Gostou? Apoie o projeto com uma estrela no GitHub.',
    'de': 'Linami wird heruntergeladen… Gefällt es dir? Unterstütze das Projekt mit einem Stern auf GitHub.',
    'fr': 'Téléchargement de Linami… Vous aimez ? Soutenez le projet avec une étoile sur GitHub.',
    'ru': 'Скачивание Linami… Нравится? Поддержите проект звездой на GitHub.',
    'id': 'Mengunduh Linami… Suka aplikasinya? Dukung proyek ini dengan bintang di GitHub.',
    'az': 'Linami yüklənir… Bəyəndiniz? Layihəni GitHub-da ulduzla dəstəkləyin.'
  };

  var finalStarBtn = document.querySelector('.final a[href="' + REPO_URL + '"]');
  var starLabel = (finalStarBtn && finalStarBtn.textContent.trim()) || '★ Star on GitHub';
  var navGh = document.querySelector('.nav2 .gh');
  if (navGh) {
    navGh.setAttribute('aria-label', starLabel);
    navGh.setAttribute('title', starLabel);
  }

  // Add the live star count to the closing section's Star on GitHub button once motion.js populates [data-stars].
  if (finalStarBtn && !finalStarBtn.querySelector('[data-stars]')) {
    var countEl = document.createElement('span');
    countEl.className = 'star-count';
    countEl.setAttribute('data-stars', '');
    countEl.hidden = true;
    finalStarBtn.appendChild(countEl);
  }

  function langKey() {
    var raw = (document.documentElement.getAttribute('lang') || 'en').toLowerCase();
    if (Object.prototype.hasOwnProperty.call(STAR_TOAST_TEXT, raw)) return raw;
    var base = raw.split('-')[0];
    return Object.prototype.hasOwnProperty.call(STAR_TOAST_TEXT, base) ? base : 'en';
  }

  var toast = null;
  function dismissToast() {
    if (!toast) return;
    toast.hidden = true;
    try { sessionStorage.setItem(TOAST_DISMISSED_KEY, '1'); } catch (e) {}
  }

  function showStarToast() {
    if (!document.body.classList.contains('home')) return;
    try {
      if (sessionStorage.getItem(TOAST_DISMISSED_KEY)) return;
    } catch (e) {}
    if (!toast) {
      toast = document.createElement('div');
      toast.className = 'star-toast';
      toast.id = 'star-toast';
      toast.setAttribute('role', 'status');
      toast.setAttribute('aria-live', 'polite');

      var msg = document.createElement('p');
      msg.textContent = STAR_TOAST_TEXT[langKey()];

      var actions = document.createElement('div');
      actions.className = 'star-toast-actions';

      var cta = document.createElement('a');
      cta.className = 'star-toast-cta';
      cta.href = REPO_URL;
      cta.textContent = starLabel;
      cta.addEventListener('click', dismissToast);

      var close = document.createElement('button');
      close.className = 'star-toast-close';
      close.type = 'button';
      close.setAttribute('aria-label', 'Close');
      close.textContent = '✕';
      close.addEventListener('click', dismissToast);

      actions.appendChild(cta);
      actions.appendChild(close);
      toast.appendChild(msg);
      toast.appendChild(actions);
      document.body.appendChild(toast);

      document.addEventListener('keydown', function (event) {
        if (event.key === 'Escape' && toast && !toast.hidden) dismissToast();
      });
    }
    toast.hidden = false;
  }

  document.addEventListener('click', function (event) {
    var link = event.target.closest && event.target.closest('a[href$="/releases/latest/download/DualSub-Replay.apk"]');
    if (!link) return;
    showStarToast();
  });
})();
