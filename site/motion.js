// Home page motion and the try-it phone (website redesign, docs/specs/2026-12-17-website-redesign.md).
// Everything here is extra: without this script, WebGL or GSAP the page still reads top to bottom,
// and with "reduce motion" on nothing moves (the phone demo still answers taps).
(function () {
  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var finePointer = window.matchMedia && window.matchMedia('(pointer: fine)').matches;
  var hasGsap = typeof window.gsap !== 'undefined';
  function $(sel, root) { return (root || document).querySelector(sel); }
  function $$(sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); }

  /* ---------- Ocean background (WebGL) ---------- */
  (function ocean() {
    var canvas = $('#ocean');
    if (!canvas || reduce) return;
    var gl = canvas.getContext('webgl', { antialias: false, alpha: false, powerPreference: 'low-power' });
    if (!gl) return;
    var vs = 'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}';
    var fs = [
      'precision mediump float;uniform vec2 r;uniform float t;uniform vec2 m;uniform float s;uniform float depth;',
      'float h(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}',
      'float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);',
      'return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}',
      'float fbm(vec2 p){float v=0.,a=.5;for(int i=0;i<5;i++){v+=a*n(p);p*=2.03;a*=.5;}return v;}',
      'void main(){vec2 uv=gl_FragCoord.xy/r;vec2 q=uv;q.x*=r.x/r.y;float tt=t*.04;',
      'vec2 w=vec2(fbm(q*2.+vec2(tt,-tt)),fbm(q*2.+vec2(-tt,tt*.7)+5.2));',
      'float f=fbm(q*1.6+w*1.8+vec2(0.,s*.0004));',
      'float c=pow(1.-abs(sin(q.x*6.+w.y*4.+t*.18)*cos(q.y*5.-w.x*3.-t*.12)),12.);',
      'vec3 deep=vec3(.012,.035,.075);vec3 mid=vec3(.03,.10,.22);vec3 sap=vec3(.06,.32,.73);vec3 cy=vec3(.18,.62,.96);',
      'vec3 col=mix(deep,mid,smoothstep(.2,.9,f));col=mix(col,sap*.55,smoothstep(.55,1.,f)*.6);',
      'float d=distance(uv,m);col+=cy*.16*exp(-d*d*9.);col+=cy*c*.06*smoothstep(.3,1.,uv.y);',
      'float ray=pow(max(0.,sin((uv.x-uv.y*.35)*14.+t*.25)),18.)*smoothstep(.15,1.,uv.y)*.05;',
      'col+=vec3(.4,.8,1.)*ray;col*=.75+.25*smoothstep(0.,.8,uv.y);',
      'col=mix(col,deep,.76*depth);',
      // Tiny points rise at two speeds. Page depth controls light, elapsed time controls drift.
      'for(int i=0;i<2;i++){float layer=float(i);',
      'vec2 p=q*(15.+7.*layer)+vec2(.1*sin(t*.3),-t*(.19+.15*layer)-depth*6.);',
      'vec2 cell=floor(p);float seed=h(cell);',
      'vec2 offset=.1+.8*vec2(seed,h(cell+5.));',
      'float dotLight=1.-smoothstep(.0,.055,length(fract(p)-offset));',
      'col+=cy*dotLight*step(.87,seed)*(.28+.16*sin(t+seed*60.));}',
      'gl_FragColor=vec4(col,1.);}'
    ].join('\n');
    function shader(type, src) {
      var o = gl.createShader(type);
      gl.shaderSource(o, src);
      gl.compileShader(o);
      return gl.getShaderParameter(o, gl.COMPILE_STATUS) ? o : null;
    }
    var v = shader(gl.VERTEX_SHADER, vs);
    var f = shader(gl.FRAGMENT_SHADER, fs);
    if (!v || !f) return;
    var prog = gl.createProgram();
    gl.attachShader(prog, v);
    gl.attachShader(prog, f);
    gl.linkProgram(prog);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) return;
    gl.useProgram(prog);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
    var loc = gl.getAttribLocation(prog, 'p');
    gl.enableVertexAttribArray(loc);
    gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
    var uR = gl.getUniformLocation(prog, 'r');
    var uT = gl.getUniformLocation(prog, 't');
    var uM = gl.getUniformLocation(prog, 'm');
    var uS = gl.getUniformLocation(prog, 's');
    // Drawn at a fraction of the screen size and stretched: soft by design, light on phones.
    // Android Chrome changes innerHeight while its toolbar slides. Stretch the
    // soft background for small changes instead of reallocating the WebGL buffer.
    var width = 0, height = 0;
    function size() {
      if (width === window.innerWidth && Math.abs(height - window.innerHeight) < height * 0.2) return;
      width = window.innerWidth;
      height = window.innerHeight;
      var scale = width < 700 ? 0.35 : 0.6;
      canvas.width = Math.ceil(width * scale);
      canvas.height = Math.ceil(height * scale);
      gl.viewport(0, 0, canvas.width, canvas.height);
    }
    size();
    window.addEventListener('resize', size);
    var mouse = { x: 0.7, y: 0.7, tx: 0.7, ty: 0.7 };
    window.addEventListener('pointermove', function (e) {
      mouse.tx = e.clientX / window.innerWidth;
      mouse.ty = 1 - e.clientY / window.innerHeight;
    }, { passive: true });
    var uDepth = gl.getUniformLocation(prog, 'depth');
    var previous = performance.now(), clock = 0, reverseUntil = 0;
    var bottom;
    function measure() {
      bottom = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
    }
    measure();
    new ResizeObserver(measure).observe(document.body);
    window.addEventListener('resize', measure);
    window.addEventListener('subtitle-replay', function () { reverseUntil = performance.now() + 650; });
    canvas.classList.add('on');
    function frame(now) {
      window.requestAnimationFrame(frame);
      // The slow underwater light needs only 30 fps on phones.
      if (document.hidden || (width < 700 && now - previous < 32)) return;
      mouse.x += (mouse.tx - mouse.x) * 0.05;
      mouse.y += (mouse.ty - mouse.y) * 0.05;
      gl.uniform2f(uR, canvas.width, canvas.height);
      clock += Math.min(80, now - previous) * (now < reverseUntil ? -7 : 1) / 1000;
      previous = now;
      gl.uniform1f(uT, clock);
      gl.uniform1f(uDepth, Math.min(1, Math.max(0, window.scrollY / bottom)));
      gl.uniform2f(uM, mouse.x, mouse.y);
      gl.uniform1f(uS, window.scrollY);
      gl.drawArrays(gl.TRIANGLES, 0, 3);
    }
    window.requestAnimationFrame(frame);
  })();

  /* ---------- Header and reading progress ---------- */
  (function header() {
    var nav = $('#nav');
    var bar = $('.read-progress');
    var cssProgress = window.CSS && CSS.supports && CSS.supports('animation-timeline: scroll()');
    // Phones: the bar slides away while scrolling down, so more of the page shows, and comes back as soon as the
    // reader scrolls up a little. It always shows near the top and while the language menu is open.
    var phone = window.matchMedia('(max-width: 760px)');
    var picker = nav && $('details', nav);
    var lastY = window.scrollY;
    function hideOnScroll(y) {
      if (!nav) return;
      var away = nav.classList.contains('away');
      if (!phone.matches || y < 140 || (picker && picker.open)) away = false;
      else if (y - lastY > 8) away = true;
      else if (lastY - y > 8) away = false;
      else return;
      nav.classList.toggle('away', away);
      lastY = y;
    }
    if (picker) picker.addEventListener('toggle', function () { hideOnScroll(window.scrollY); });
    function onScroll() {
      if (nav) nav.classList.toggle('solid', window.scrollY > 30);
      hideOnScroll(window.scrollY);
      if (bar && !cssProgress) {
        var max = document.documentElement.scrollHeight - window.innerHeight;
        bar.style.transform = 'scaleX(' + (max > 0 ? window.scrollY / max : 0) + ')';
      }
    }
    window.addEventListener('scroll', onScroll, { passive: true });
    onScroll();
  })();

  /* ---------- Try-it phone ---------- */
  (function demo() {
    var root = $('#demo');
    var data = window.DEMO_DATA;
    var list = $('#lines');
    if ($('.sample') || !root || !data || !list) return;
    var codes = Object.keys(data.names);
    var COLOR = { n: 'var(--pos-n)', v: 'var(--pos-v)', a: 'var(--pos-a)', p: 'var(--pos-p)', r: 'var(--pos-r)', c: 'var(--text)' };
    var lang = root.getAttribute('data-default') || 'zh-cn';
    if (!data.translations[lang]) lang = 'zh-cn';
    var current = 0;
    var timer = null;
    var wordTimer = null;
    var paused = false;
    var toast = $('#toast');
    var card = $('#wcard');
    var progress = $('#vprog');

    function escapeHtml(s) {
      return String(s).replace(/[&<>"]/g, function (ch) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch]; });
    }

    function render() {
      list.innerHTML = '';
      data.lines.forEach(function (line, i) {
        var li = document.createElement('li');
        li.className = 'ln';
        li.tabIndex = 0;
        li.setAttribute('data-i', i);
        var words = line.split(' ').map(function (part) {
          var bits = part.split('|');
          var key = bits[0].toLowerCase().replace(/[^a-z]/g, '');
          var known = Object.prototype.hasOwnProperty.call(data.words, key);
          return '<span class="w' + (known ? ' known" tabindex="0" role="button' : '') + '" data-t="' + bits[1] + '" style="--k:' + COLOR[bits[1]] + '">' + escapeHtml(bits[0]) + '</span>';
        }).join(' ');
        li.innerHTML = '<span class="pl" aria-hidden="true"></span><span class="tx"><span class="o" lang="en">' + words +
          '</span><span class="t" lang="' + data.tags[lang] + '">' + escapeHtml(data.translations[lang][i]) + '</span></span>';
        list.appendChild(li);
      });
      show(current, false);
    }

    function show(i, scroll) {
      current = (i + data.lines.length) % data.lines.length;
      $$('.ln', list).forEach(function (el, k) { el.classList.toggle('on', k === current); });
      var el = list.children[current];
      if (el && scroll !== false) {
        var top = el.offsetTop - 8;
        if (list.scrollTo) list.scrollTo({ top: top, behavior: reduce ? 'auto' : 'smooth' });
        else list.scrollTop = top;
      }
      if (progress) progress.style.width = (20 + current * 15) + '%';
      karaoke();
    }

    function karaoke() {
      window.clearInterval(wordTimer);
      $$('.w.lit', list).forEach(function (w) { w.classList.remove('lit'); });
      var words = $$('.ln.on .w', list);
      if (reduce || !words.length) return;
      var index = 0;
      wordTimer = window.setInterval(function () {
        words.forEach(function (w) { w.classList.remove('lit'); });
        if (index < words.length) words[index++].classList.add('lit');
        else window.clearInterval(wordTimer);
      }, 2600 / words.length);
    }

    function loop() {
      window.clearInterval(timer);
      if (reduce) return;
      timer = window.setInterval(function () { if (!paused) show(current + 1); }, 3400);
    }

    function flash() {
      if (!toast) return;
      toast.classList.add('show');
      window.clearTimeout(flash.t);
      flash.t = window.setTimeout(function () { toast.classList.remove('show'); }, 1600);
    }

    function ripple(el, e) {
      if (reduce || !el.animate) return;
      var r = el.getBoundingClientRect();
      var d = Math.max(r.width, r.height) * 2;
      var s = document.createElement('span');
      s.className = 'ripple';
      var x = (e.clientX || r.left + r.width / 2) - r.left - d / 2;
      var y = (e.clientY || r.top + r.height / 2) - r.top - d / 2;
      s.style.cssText = 'width:' + d + 'px;height:' + d + 'px;left:' + x + 'px;top:' + y + 'px';
      el.appendChild(s);
      var anim = s.animate([{ transform: 'scale(0)', opacity: 1 }, { transform: 'scale(1)', opacity: 0 }], { duration: 650, easing: 'ease-out' });
      anim.onfinish = function () { s.remove(); };
    }

    var lastWord = null;
    function closeCard() {
      if (!card || card.hidden) return;
      card.hidden = true;
      paused = false;
      // Keyboard users go back to the word they opened.
      if (lastWord && card.contains(document.activeElement)) lastWord.focus();
    }

    function openWord(w) {
      if (!card) return;
      var raw = w.textContent.replace(/[^A-Za-z']/g, '');
      var meanings = data.words[raw.toLowerCase()];
      if (!meanings) return;
      lastWord = w;
      $('#wword').textContent = raw;
      var pos = $('#wpos');
      pos.textContent = root.getAttribute('data-pos-' + w.getAttribute('data-t')) || '';
      pos.style.color = COLOR[w.getAttribute('data-t')];
      var mean = $('#wmean');
      mean.textContent = meanings[codes.indexOf(lang)];
      mean.setAttribute('lang', data.tags[lang]);
      card.hidden = false;
      paused = true;
      if (hasGsap && !reduce) window.gsap.fromTo(card, { opacity: 0, y: 12, scale: 0.97 }, { opacity: 1, y: 0, scale: 1, duration: 0.6, ease: 'power3.out' });
    }

    list.addEventListener('click', function (e) {
      var li = e.target.closest('.ln');
      if (!li) return;
      var w = e.target.closest('.w.known');
      if (w) {
        show(+li.getAttribute('data-i'), false);
        openWord(w);
        return;
      }
      window.dispatchEvent(new Event('subtitle-replay'));
      ripple(li, e);
      show(+li.getAttribute('data-i'), false);
      flash();
      loop();
    });
    list.addEventListener('keydown', function (e) {
      if ((e.key === 'Enter' || e.key === ' ') && (e.target.classList.contains('ln') || e.target.classList.contains('known'))) {
        e.preventDefault();
        e.target.click();
      }
    });
    document.addEventListener('click', function (e) {
      if (!e.target.closest('#wcard') && !e.target.closest('.w.known')) closeCard();
    });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closeCard(); });
    var hear = card && $('.hear', card);
    if (hear) {
      if (!('speechSynthesis' in window)) hear.hidden = true;
      hear.addEventListener('click', function () {
        var u = new SpeechSynthesisUtterance($('#wword').textContent);
        u.lang = 'en-US';
        window.speechSynthesis.cancel();
        window.speechSynthesis.speak(u);
      });
    }

    // Language chips: this page's own language first (English pages start with Chinese), then a few more.
    var chips = $('#demo-langs');
    if (chips) {
      var order = [lang, 'zh-cn', 'zh-tw', 'ja', 'es', 'vi', 'ko'];
      var seen = {};
      order.filter(function (c) { if (seen[c] || !data.names[c]) return false; seen[c] = true; return true; })
        .slice(0, 5)
        .forEach(function (code) {
          var b = document.createElement('button');
          b.type = 'button';
          b.textContent = data.names[code];
          b.setAttribute('lang', data.tags[code]);
          b.setAttribute('data-l', code);
          b.setAttribute('aria-pressed', code === lang ? 'true' : 'false');
          chips.appendChild(b);
        });
      chips.addEventListener('click', function (e) {
        var b = e.target.closest('button[data-l]');
        if (!b || b.getAttribute('data-l') === lang) return;
        function go() {
          lang = b.getAttribute('data-l');
          $$('button', chips).forEach(function (x) { x.setAttribute('aria-pressed', x === b ? 'true' : 'false'); });
          var pair = $('#pair');
          if (pair) pair.textContent = 'English → ' + data.names[lang];
          $$('.ln .t', list).forEach(function (t, i) {
            t.textContent = data.translations[lang][i];
            t.setAttribute('lang', data.tags[lang]);
          });
          closeCard();
        }
        if (document.startViewTransition && !reduce) document.startViewTransition(go);
        else go();
      });
    }
    var pairLabel = $('#pair');
    if (pairLabel) pairLabel.textContent = 'English → ' + data.names[lang];

    render();
    loop();
  })();

  /* ---------- Language marquee: duplicate the list once so it can loop ---------- */
  (function marquee() {
    $$('.marquee .track').forEach(function (track) {
      var list = $('ul', track);
      if (!list || reduce) return;
      var copy = list.cloneNode(true);
      copy.removeAttribute('class');
      copy.className = 'langs-copy';
      copy.setAttribute('aria-hidden', 'true');
      track.appendChild(copy);
      track.classList.add('moving');
    });
  })();

  /* ---------- Download bar on phones: shown once the hero is out of view, hidden near the closing download
     section and the footer (they have their own button and links) ---------- */
  (function downloadBar() {
    var bar = $('#dl-bar');
    var hero = $('.hero2');
    if (!bar || !hero || !('IntersectionObserver' in window)) return;
    var link = $('a', bar);
    var seen = {};
    var targets = [hero, $('.final'), $('footer')].filter(Boolean);
    function update() {
      var show = !targets.some(function (t) { return seen[targets.indexOf(t)]; });
      bar.classList.toggle('show', show);
      bar.setAttribute('aria-hidden', show ? 'false' : 'true');
      if (link) link.tabIndex = show ? 0 : -1;
    }
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) { seen[targets.indexOf(e.target)] = e.isIntersecting; });
      update();
    });
    targets.forEach(function (t) { io.observe(t); });
  })();

  /* ---------- GitHub stars (real number, cached for an hour; hidden if GitHub can't be reached) ---------- */
  (function stars() {
    var targets = $$('[data-stars]');
    if (!targets.length || !window.fetch) return;
    var KEY = 'dualsub-stars-v1';
    function show(n) {
      var text = n.toLocaleString(document.documentElement.lang || 'en');
      targets.forEach(function (el) { el.textContent = text; el.hidden = false; });
    }
    try {
      var cached = JSON.parse(localStorage.getItem(KEY) || 'null');
      if (cached && Date.now() - cached.at < 3600000) return show(cached.n);
    } catch (e) {}
    fetch('https://api.github.com/repos/hoangkien1703/dual-sub-replay')
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (repo) {
        if (typeof repo.stargazers_count !== 'number' || !repo.stargazers_count) return;
        show(repo.stargazers_count);
        try { localStorage.setItem(KEY, JSON.stringify({ n: repo.stargazers_count, at: Date.now() })); } catch (e) {}
      })
      .catch(function () {});
  })();

  /* ---------- Cursor light on cards ---------- */
  $$('.glow').forEach(function (c) {
    c.addEventListener('pointermove', function (e) {
      var r = c.getBoundingClientRect();
      c.style.setProperty('--mx', (e.clientX - r.left) + 'px');
      c.style.setProperty('--my', (e.clientY - r.top) + 'px');
    });
  });

  /* ---------- Feature story: the phone shows the step in view ---------- */
  (function story() {
    var box = $('.story');
    var steps = $$('.story-step');
    var shots = $$('.story-shots img');
    var dots = $$('.story-dots i');
    if (!steps.length) return;
    // With "reduce motion" on, each step shows its own pictures in place, like on a phone.
    if (reduce && box) { box.classList.add('static'); return; }
    var active = -1;
    var turn = 0;
    var timer = null;
    function stepShots(i) {
      return shots.filter(function (s) { return +s.getAttribute('data-step') === i; });
    }
    function showShot(i, k) {
      var mine = stepShots(i);
      shots.forEach(function (s) { s.classList.toggle('on', s === mine[k % mine.length]); });
    }
    function set(i) {
      if (i === active) return;
      active = i;
      turn = 0;
      showShot(i, 0);
      dots.forEach(function (d, k) { d.classList.toggle('on', k === i); });
      steps.forEach(function (s, k) { s.classList.toggle('active', k === i); });
      clearInterval(timer);
      // A step with two pictures takes turns between them while it is in view.
      if (stepShots(i).length > 1) {
        timer = setInterval(function () { turn += 1; showShot(active, turn); }, 3500);
      }
    }
    set(0);
    if (!('IntersectionObserver' in window)) return;
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) set(steps.indexOf(entry.target));
      });
    }, { rootMargin: '-45% 0px -45% 0px' });
    steps.forEach(function (s) { io.observe(s); });
  })();

  /* ---------- Tap a feature picture to see it full screen ---------- */
  (function zoom() {
    var imgs = $$('.step-shots img');
    if (!imgs.length || !window.HTMLDialogElement) return;
    var view = document.createElement('dialog');
    view.className = 'shot-view';
    var big = document.createElement('img');
    view.appendChild(big);
    document.body.appendChild(view);
    view.addEventListener('click', function () { view.close(); });
    imgs.forEach(function (img) {
      img.tabIndex = 0;
      img.setAttribute('role', 'button');
      function open() {
        big.src = img.currentSrc || img.src;
        big.alt = img.alt;
        view.showModal();
      }
      img.addEventListener('click', open);
      img.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(); }
      });
    });
  })();

  if (reduce || !hasGsap) return;
  var gsap = window.gsap;

  /* ---------- Phone tilt and float ---------- */
  var phone = $('#phone');
  if (phone && !$('.sample')) {
    gsap.to(phone, { y: -10, duration: 4.5, ease: 'sine.inOut', yoyo: true, repeat: -1 });
    var stage = $('.demo');
    if (finePointer && stage) {
      var rx = gsap.quickTo(phone, 'rotationX', { duration: 0.9, ease: 'power3' });
      var ry = gsap.quickTo(phone, 'rotationY', { duration: 0.9, ease: 'power3' });
      stage.addEventListener('pointermove', function (e) {
        var r = stage.getBoundingClientRect();
        ry(((e.clientX - r.left) / r.width - 0.5) * 14);
        rx(-((e.clientY - r.top) / r.height - 0.5) * 10);
      });
      stage.addEventListener('pointerleave', function () { rx(0); ry(0); });
    }
  }

  /* ---------- Buttons that lean toward the cursor ---------- */
  if (finePointer) {
    $$('.magnet').forEach(function (b) {
      var x = gsap.quickTo(b, 'x', { duration: 0.5, ease: 'power3' });
      var y = gsap.quickTo(b, 'y', { duration: 0.5, ease: 'power3' });
      b.addEventListener('pointermove', function (e) {
        var r = b.getBoundingClientRect();
        x((e.clientX - r.left - r.width / 2) * 0.3);
        y((e.clientY - r.top - r.height / 2) * 0.4);
      });
      b.addEventListener('pointerleave', function () { x(0); y(0); });
    });
  }

  /* ---------- Hero entrance ----------
     Done in home.css with plain CSS (hero-in, demo-in) so it starts with the first paint. Don't animate the hero
     from here: this script runs only after the page has shown, so hiding and replaying the hero caused a flash
     of the whole page (owner report 2026-12-18). */

  if (!window.ScrollTrigger) return;
  gsap.registerPlugin(window.ScrollTrigger);
  window.ScrollTrigger.config({ ignoreMobileResize: true });

  /* ---------- The path between the three steps draws as you scroll ---------- */
  var path = $('#pathline');
  if (path && path.getTotalLength) {
    var len = path.getTotalLength();
    gsap.set(path, { strokeDasharray: len, strokeDashoffset: len });
    gsap.to(path, { strokeDashoffset: 0, ease: 'none', scrollTrigger: { trigger: '.howto', start: 'top 80%', end: 'center 50%', scrub: true } });
  }

  // Animate the artwork inside each section. Keep scroll positions and swipe targets native.
  function revealOnScroll(selector, start, end) {
    $$(selector).forEach(function (el) {
      gsap.fromTo(el, { '--arrival': 0 }, {
        '--arrival': 1, ease: 'none',
        scrollTrigger: { trigger: el, start: start, end: end, scrub: finePointer ? 0.35 : true }
      });
    });
  }

  revealOnScroll('.surface', 'top top', 'bottom top');
  revealOnScroll('.story-step .num, .three li', 'top 94%', 'top 58%');
  revealOnScroll('.shot2, .step-shots, .story', 'top 98%', 'top 38%');
  revealOnScroll('.final', 'top 95%', 'center 55%');
})();
