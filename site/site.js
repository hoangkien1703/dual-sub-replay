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

// testers.json is the shields.io endpoint file that pages.yml publishes ("6 of 12").
(function () {
  var meter = document.querySelector('[data-testers]');
  if (!meter || !window.fetch) return;
  fetch(meter.getAttribute('data-testers-src'), { cache: 'no-cache' })
    .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
    .then(function (data) {
      var match = /(\d+) of (\d+)/.exec(data.message || '');
      if (!match) return;
      var count = +match[1], goal = +match[2];
      meter.querySelector('p').textContent = meter.getAttribute('data-label')
        .replace('{n}', count.toLocaleString(document.documentElement.lang || 'en'))
        .replace('{goal}', goal);
      meter.style.setProperty('--progress', Math.min(count / goal, 1));
      meter.hidden = false;
    })
    .catch(function () {});
})();

// Language picker: remember manual choices so `/` auto-redirect never overrides them,
// and close the menu on outside click or Escape.
(function () {
  var pickers = document.querySelectorAll('details.lang-picker');
  if (!pickers.length) return;

  function saveChoice(code) {
    if (!code) return;
    try { localStorage.setItem('dualsub-site-lang', code); } catch (e) {}
    try { sessionStorage.setItem('dualsub-site-lang', code); } catch (e) {}
  }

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
})();

