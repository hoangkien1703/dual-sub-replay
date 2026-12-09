// Fades sections in as they scroll into view, and shows the Google Play tester count.
// Without this script (or with "reduce motion" on) everything is simply visible.
(function () {
  var items = document.querySelectorAll('.reveal');
  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (reduce || !('IntersectionObserver' in window)) {
    items.forEach(function (el) { el.classList.add('in'); });
    return;
  }
  var observer = new IntersectionObserver(function (entries) {
    entries.forEach(function (entry) {
      if (!entry.isIntersecting) return;
      entry.target.classList.add('in');
      observer.unobserve(entry.target);
    });
  }, { rootMargin: '0px 0px -8% 0px', threshold: 0.12 });
  items.forEach(function (el) { observer.observe(el); });
})();

// testers.json is the shields.io endpoint file that pages.yml publishes ("6 of 12"). Once Google's
// 12 testers are in, it also counts down Google's 14 days ("12 of 12 · 9 days left", then
// "12 of 12 · 14 days done"); pages.yml rebuilds it every day, and the bar fills as the days pass.
(function () {
  var meter = document.querySelector('[data-testers]');
  if (!meter || !window.fetch) return;
  var testDays = 14;
  fetch(meter.getAttribute('data-testers-src'), { cache: 'no-cache' })
    .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
    .then(function (data) {
      var message = data.message || '';
      var match = /(\d+) of (\d+)/.exec(message);
      if (!match) return;
      var lang = document.documentElement.lang || 'en';
      var count = +match[1], goal = +match[2];
      var left = /(\d+) days? left/.exec(message);
      var done = /days done/.test(message);
      var label = meter.getAttribute('data-label');
      var progress = count / goal;
      if (done && meter.hasAttribute('data-label-done')) {
        label = meter.getAttribute('data-label-done');
        progress = 1;
      } else if (left && meter.hasAttribute('data-label-left')) {
        label = meter.getAttribute('data-label-left').replace('{days}', (+left[1]).toLocaleString(lang));
        progress = Math.max((testDays - left[1]) / testDays, 0.04);
      }
      meter.querySelector('p').textContent = label
        .replace('{n}', count.toLocaleString(lang))
        .replace('{goal}', goal);
      meter.style.setProperty('--progress', Math.max(0, Math.min(progress, 1)));
      meter.hidden = false;
    })
    .catch(function () {});
})();

// Language picker and root suggestion bar: remember manual choices, close the picker
// on outside click or Escape, and suggest a matching language on `/` without redirecting.
(function () {
  function saveChoice(code) {
    if (!code) return;
    try { localStorage.setItem('dualsub-site-lang', code); } catch (e) {}
    try { sessionStorage.setItem('dualsub-site-lang', code); } catch (e) {}
  }

  function savedChoice() {
    try {
      return localStorage.getItem('dualsub-site-lang') || sessionStorage.getItem('dualsub-site-lang') || '';
    } catch (e) {
      return '';
    }
  }

  var pickers = document.querySelectorAll('details.lang-picker');
  if (pickers.length) {
    pickers.forEach(function (picker) {
      picker.addEventListener('click', function (event) {
        var link = event.target.closest && event.target.closest('a[data-site-lang]');
        if (!link) return;
        saveChoice(link.getAttribute('data-site-lang'));
      });
    });

    document.addEventListener('click', function (event) {
      pickers.forEach(function (picker) {
        if (picker.open && !picker.contains(event.target)) picker.open = false;
      });
    });

    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape') return;
      pickers.forEach(function (picker) {
        if (!picker.open) return;
        picker.open = false;
        var summary = picker.querySelector('summary');
        if (summary) summary.focus();
      });
    });
  }

  var bar = document.getElementById('lang-bar');
  if (!bar || savedChoice()) return;

  function suggestionFor(code) {
    switch (code) {
      case 'vi': return { code: 'vi', href: 'vi/', lang: 'vi', hreflang: 'vi', text: 'Xem bằng Tiếng Việt →' };
      case 'zh-cn': return { code: 'zh-cn', href: 'zh-cn/', lang: 'zh-CN', hreflang: 'zh-Hans', text: '查看简体中文版 →' };
      case 'zh-tw': return { code: 'zh-tw', href: 'zh-tw/', lang: 'zh-TW', hreflang: 'zh-Hant', text: '查看繁體中文版 →' };
      case 'ja': return { code: 'ja', href: 'ja/', lang: 'ja', hreflang: 'ja', text: '日本語で見る →' };
      case 'ko': return { code: 'ko', href: 'ko/', lang: 'ko', hreflang: 'ko', text: '한국어로 보기 →' };
      case 'es': return { code: 'es', href: 'es/', lang: 'es', hreflang: 'es', text: 'Ver en Español →' };
      case 'pt-br': return { code: 'pt-br', href: 'pt-br/', lang: 'pt-BR', hreflang: 'pt-BR', text: 'Ver em Português (Brasil) →' };
      case 'de': return { code: 'de', href: 'de/', lang: 'de', hreflang: 'de', text: 'Auf Deutsch ansehen →' };
      case 'fr': return { code: 'fr', href: 'fr/', lang: 'fr', hreflang: 'fr', text: 'Voir en Français →' };
      case 'ru': return { code: 'ru', href: 'ru/', lang: 'ru', hreflang: 'ru', text: 'Открыть на русском →' };
      case 'id': return { code: 'id', href: 'id/', lang: 'id', hreflang: 'id', text: 'Lihat dalam Bahasa Indonesia →' };
      case 'az': return { code: 'az', href: 'az/', lang: 'az', hreflang: 'az', text: 'Azərbaycan dilində bax →' };
      default: return null;
    }
  }

  function detectTarget() {
    var langs = navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || ''];
    var map = { vi: 'vi', ja: 'ja', ko: 'ko', es: 'es', pt: 'pt-br', de: 'de', fr: 'fr', ru: 'ru', id: 'id', 'in': 'id', az: 'az' };
    for (var i = 0; i < langs.length; i++) {
      var raw = String(langs[i] || '').toLowerCase().replace(/_/g, '-');
      if (!raw) continue;
      var parts = raw.split('-');
      var primary = parts[0];
      if (primary === 'en') return '';
      if (primary === 'zh') {
        var trad = parts.indexOf('hant') !== -1 || (parts.indexOf('hans') === -1 && (parts.indexOf('tw') !== -1 || parts.indexOf('hk') !== -1 || parts.indexOf('mo') !== -1));
        return trad ? 'zh-tw' : 'zh-cn';
      }
      if (Object.prototype.hasOwnProperty.call(map, primary)) return map[primary];
    }
    return '';
  }

  var match = suggestionFor(detectTarget());
  if (!match) return;

  var link = bar.querySelector('.lang-bar-link');
  var close = bar.querySelector('.lang-bar-close');
  if (!link || !close) return;

  link.setAttribute('href', match.href);
  link.setAttribute('lang', match.lang);
  link.setAttribute('hreflang', match.hreflang);
  link.setAttribute('data-site-lang', match.code);
  link.textContent = match.text;
  link.addEventListener('click', function () { saveChoice(match.code); });

  close.addEventListener('click', function () {
    saveChoice('en');
    bar.hidden = true;
  });

  bar.hidden = false;
})();


// Holiday look from Dec 15 to Jan 1 by the visitor's own date (same days as the app): the logo wears a
// Santa hat and snow, and a light snowfall drifts behind the page. No snowfall with "reduce motion" on.
// `?holiday=1` shows it on any day for checking.
(function () {
  var today = new Date();
  var month = today.getMonth();
  var day = today.getDate();
  var forced = /[?&]holiday=1\b/.test(location.search);
  if (!forced && !((month === 11 && day >= 15) || (month === 0 && day === 1))) return;

  document.querySelectorAll('.brand img').forEach(function (img) {
    img.src = img.getAttribute('src').replace(/favicon\.svg$/, 'holiday-logo.svg');
    img.classList.add('holiday-logo');
  });

  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  var canvas = document.createElement('canvas');
  canvas.className = 'holiday-snow';
  canvas.setAttribute('aria-hidden', 'true');
  document.body.appendChild(canvas);
  var context = canvas.getContext('2d');
  if (!context) return;
  var width = 0;
  var height = 0;
  function resize() {
    var ratio = window.devicePixelRatio || 1;
    width = window.innerWidth;
    height = window.innerHeight;
    canvas.width = Math.round(width * ratio);
    canvas.height = Math.round(height * ratio);
    context.setTransform(ratio, 0, 0, ratio, 0, 0);
  }
  resize();
  window.addEventListener('resize', resize);

  var flakes = [];
  var count = Math.round(Math.min(70, width / 18));
  for (var i = 0; i < count; i++) {
    flakes.push({
      x: Math.random() * width,
      y: Math.random() * height,
      r: 0.8 + Math.random() * 2,
      speed: 0.3 + Math.random() * 0.7,
      sway: Math.random() * Math.PI * 2
    });
  }
  function frame() {
    context.clearRect(0, 0, width, height);
    flakes.forEach(function (flake) {
      flake.y += flake.speed;
      flake.sway += 0.01;
      flake.x += Math.sin(flake.sway) * 0.3;
      if (flake.y > height + 4) {
        flake.y = -4;
        flake.x = Math.random() * width;
      }
      context.beginPath();
      context.arc(flake.x, flake.y, flake.r, 0, Math.PI * 2);
      context.fillStyle = 'rgba(255, 255, 255, ' + (0.35 + flake.r / 5) + ')';
      context.fill();
    });
    window.requestAnimationFrame(frame);
  }
  window.requestAnimationFrame(frame);
})();
