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
