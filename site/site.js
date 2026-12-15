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


// Holiday looks by the visitor's own date (same days as the app; docs/project/holiday-effects.md):
// - Christmas, Dec 15 to 31: the logo wears a Santa hat and snow, and a light snowfall drifts behind the page.
// - New Year, Jan 1 to 3: the logo wears fireworks, and a few small fireworks climb and bloom behind the page.
// - Tết, Spring Festival or Seollal: on the Vietnamese, Chinese and Korean pages only, on that culture's first three
//   days of the lunar new year, the logo wears apricot and peach blossoms, with small red and gold fireworks.
// Gentle (owner, 2026-12-15): the snow falls for about 8 s and fades, the fireworks last about 3 s, and either shows
// at most once a day per visitor. Nothing moves with "reduce motion" on; the logo still changes.
// `?holiday=christmas`, `?holiday=new-year` or `?holiday=tet` (`?holiday=1` is Christmas) shows a look on any day.
(function () {
  // First day of the lunar new year per culture, copied from LunarNewYear.kt; tools/tests/test_site.py keeps them equal.
  var LUNAR_NEW_YEAR = {
    2027: { vi: '02-06', zh: '02-06', ko: '02-07' },
    2028: { vi: '01-26', zh: '01-26', ko: '01-27' },
    2029: { vi: '02-13', zh: '02-13', ko: '02-13' },
    2030: { vi: '02-02', zh: '02-03', ko: '02-03' },
    2031: { vi: '01-23', zh: '01-23', ko: '01-23' },
    2032: { vi: '02-11', zh: '02-11', ko: '02-11' },
    2033: { vi: '01-31', zh: '01-31', ko: '01-31' },
    2034: { vi: '02-19', zh: '02-19', ko: '02-19' },
    2035: { vi: '02-08', zh: '02-08', ko: '02-08' },
    2036: { vi: '01-28', zh: '01-28', ko: '01-28' },
    2037: { vi: '02-15', zh: '02-15', ko: '02-15' },
    2038: { vi: '02-04', zh: '02-04', ko: '02-04' },
    2039: { vi: '01-24', zh: '01-24', ko: '01-24' },
    2040: { vi: '02-12', zh: '02-12', ko: '02-12' },
    2041: { vi: '02-01', zh: '02-01', ko: '02-01' },
    2042: { vi: '01-22', zh: '01-22', ko: '01-22' },
    2043: { vi: '02-10', zh: '02-10', ko: '02-10' },
    2044: { vi: '01-30', zh: '01-30', ko: '01-30' },
    2045: { vi: '02-17', zh: '02-17', ko: '02-17' },
    2046: { vi: '02-06', zh: '02-06', ko: '02-06' },
    2047: { vi: '01-26', zh: '01-26', ko: '01-26' },
    2048: { vi: '02-14', zh: '02-14', ko: '02-14' },
    2049: { vi: '02-02', zh: '02-02', ko: '02-02' },
    2050: { vi: '01-23', zh: '01-23', ko: '01-23' },
    2051: { vi: '02-11', zh: '02-11', ko: '02-11' },
    2052: { vi: '02-01', zh: '02-01', ko: '02-01' },
    2053: { vi: '02-18', zh: '02-19', ko: '02-19' },
    2054: { vi: '02-08', zh: '02-08', ko: '02-08' },
    2055: { vi: '01-28', zh: '01-28', ko: '01-28' },
    2056: { vi: '02-15', zh: '02-15', ko: '02-15' },
    2057: { vi: '02-04', zh: '02-04', ko: '02-04' },
    2058: { vi: '01-24', zh: '01-24', ko: '01-24' },
    2059: { vi: '02-12', zh: '02-12', ko: '02-12' },
    2060: { vi: '02-02', zh: '02-02', ko: '02-02' }
  };

  function lunarCulture() {
    var lang = (document.documentElement.getAttribute('lang') || '').toLowerCase().split('-')[0];
    return lang === 'vi' || lang === 'zh' || lang === 'ko' ? lang : null;
  }

  function isTet(today, culture) {
    var day = culture && LUNAR_NEW_YEAR[today.getFullYear()] && LUNAR_NEW_YEAR[today.getFullYear()][culture];
    if (!day) return false;
    var parts = day.split('-');
    var first = new Date(today.getFullYear(), Number(parts[0]) - 1, Number(parts[1]));
    var start = new Date(today.getFullYear(), today.getMonth(), today.getDate());
    var days = Math.round((start - first) / 86400000);
    return days >= 0 && days < 3;
  }

  function lookOn(today) {
    if (isTet(today, lunarCulture())) return 'tet';
    if (today.getMonth() === 0 && today.getDate() <= 3) return 'new-year';
    if (today.getMonth() === 11 && today.getDate() >= 15) return 'christmas';
    return null;
  }

  var match = /[?&]holiday=([a-z0-9-]+)/.exec(location.search);
  var forced = match ? (match[1] === '1' ? 'christmas' : match[1]) : null;
  var today = new Date();
  var look = forced || lookOn(today);
  var LOGOS = { christmas: 'holiday-logo.svg', 'new-year': 'new-year-logo.svg', tet: 'tet-logo.svg' };
  if (!LOGOS[look]) return;

  document.querySelectorAll('.brand img').forEach(function (img) {
    img.src = img.getAttribute('src').replace(/favicon\.svg$/, LOGOS[look]);
    img.classList.add('holiday-logo');
  });

  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

  // At most once a day per visitor; a forced look always plays so it can be checked.
  var key = 'dualsub-holiday-shown';
  var stamp = look + ' ' + today.getFullYear() + '-' + (today.getMonth() + 1) + '-' + today.getDate();
  try {
    if (!forced && localStorage.getItem(key) === stamp) return;
    localStorage.setItem(key, stamp);
  } catch (e) {
    // Storage off: show it on this page load only.
  }

  var canvas = document.createElement('canvas');
  canvas.className = 'holiday-sky';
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

  var draw = look === 'christmas' ? snowfall() : fireworks(look === 'tet'
    ? ['#ff5252', '#ffc107', '#ff7043']
    : ['#ffc107', '#ff4081', '#b388ff']);
  var start = null;
  function frame(now) {
    if (start === null) start = now;
    context.clearRect(0, 0, width, height);
    if (draw(now - start)) {
      window.requestAnimationFrame(frame);
    } else {
      window.removeEventListener('resize', resize);
      canvas.remove();
    }
  }
  window.requestAnimationFrame(frame);

  // Snow for 8 s, fading out over its last 1.5 s. Returns false when done.
  function snowfall() {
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
    return function (elapsed) {
      var fade = Math.max(0, Math.min(1, (8000 - elapsed) / 1500));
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
        context.fillStyle = 'rgba(255, 255, 255, ' + (0.35 + flake.r / 5) * fade + ')';
        context.fill();
      });
      return elapsed < 8000;
    };
  }

  // Three small rockets climb from the bottom with a sparkling streak, then bloom and fade: about 3 s in all.
  function fireworks(colors) {
    var rockets = [0.3, 0.72, 0.5].map(function (x, i) {
      return {
        launch: i * 450,
        x: width * x + (Math.random() - 0.5) * width * 0.08,
        top: height * (0.16 + Math.random() * 0.14),
        color: colors[i % colors.length],
        sparks: null
      };
    });
    var RISE = 750;
    var BLOOM = 1500;
    var END = rockets[rockets.length - 1].launch + RISE + BLOOM;
    function easeOut(t) { return 1 - Math.pow(1 - t, 3); }
    return function (elapsed) {
      rockets.forEach(function (rocket) {
        var t = elapsed - rocket.launch;
        if (t < 0) return;
        if (t < RISE) {
          var p = easeOut(t / RISE);
          var y = height + 10 - (height + 10 - rocket.top) * p;
          var trail = context.createLinearGradient(rocket.x, y, rocket.x, y + 46);
          trail.addColorStop(0, 'rgba(255, 236, 179, 0.9)');
          trail.addColorStop(1, 'rgba(255, 236, 179, 0)');
          context.strokeStyle = trail;
          context.lineWidth = 2;
          context.beginPath();
          context.moveTo(rocket.x, y);
          context.lineTo(rocket.x, y + 46);
          context.stroke();
          context.fillStyle = '#fff8e1';
          context.beginPath();
          context.arc(rocket.x, y, 2.2, 0, Math.PI * 2);
          context.fill();
          return;
        }
        var b = (t - RISE) / BLOOM;
        if (b >= 1) return;
        if (!rocket.sparks) {
          rocket.sparks = [];
          for (var i = 0; i < 48; i++) {
            var angle = (i / 48) * Math.PI * 2 + Math.random() * 0.12;
            rocket.sparks.push({ angle: angle, speed: i % 2 ? 0.55 + Math.random() * 0.15 : 0.85 + Math.random() * 0.15 });
          }
        }
        var reach = Math.min(90, width * 0.12) * easeOut(Math.min(1, b * 1.6));
        var drop = 26 * b * b;
        var alpha = b < 0.55 ? 1 : 1 - (b - 0.55) / 0.45;
        if (b < 0.12) {
          context.fillStyle = 'rgba(255, 255, 255, ' + (1 - b / 0.12) * 0.5 + ')';
          context.beginPath();
          context.arc(rocket.x, rocket.top, 14, 0, Math.PI * 2);
          context.fill();
        }
        context.globalAlpha = alpha;
        context.lineCap = 'round';
        rocket.sparks.forEach(function (spark, index) {
          // Each spark is a short streak that trails behind it, so the burst reads as a bloom, not a ring of dots.
          var r = reach * spark.speed;
          var tail = Math.max(0, r - 18 * (1 - b));
          var cos = Math.cos(spark.angle);
          var sin = Math.sin(spark.angle);
          var color = index % 4 === 0 ? '#fff8e1' : rocket.color;
          context.strokeStyle = color;
          context.lineWidth = 1.6;
          context.beginPath();
          context.moveTo(rocket.x + cos * tail, rocket.top + sin * tail + drop * 0.8);
          context.lineTo(rocket.x + cos * r, rocket.top + sin * r + drop);
          context.stroke();
          context.fillStyle = color;
          context.beginPath();
          context.arc(rocket.x + cos * r, rocket.top + sin * r + drop, 1.7, 0, Math.PI * 2);
          context.fill();
        });
        context.globalAlpha = 1;
      });
      return elapsed < END;
    };
  }
})();
