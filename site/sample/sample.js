const $ = (s) => document.querySelector(s),
  $$ = (s) => Array.from(document.querySelectorAll(s));
const motion = !matchMedia('(prefers-reduced-motion: reduce)').matches;
let visible = true;
const v = $('#clip'),
  app = $('#app'),
  aside = $('aside'),
  panel = $('#panel');
// Each three-second clip has one phrase, four translations, and a prepared explanation.
const cues = [
  [
    'We made it just in time.',
    'Chúng ta đã đến vừa kịp lúc.',
    'Llegamos justo a tiempo.',
    'On est arrivés juste à temps.',
    '我们刚好赶上了。',
    '“Made it” means arrived. “Just in time” means they arrived only moments before it would have been too late.',
  ],
  [
    'Look at those waves!',
    'Nhìn những con sóng kia kìa!',
    '¡Mira esas olas!',
    'Regarde ces vagues !',
    '看那些海浪！',
    '“Look at” directs attention. “Those” points to several things some distance from the speaker.',
  ],
  [
    'I could stay here all night.',
    'Mình có thể ở đây cả đêm.',
    'Podría quedarme aquí toda la noche.',
    'Je pourrais rester ici toute la nuit.',
    '我可以在这里待一整晚。',
    '“I could stay here all night” expresses how much the speaker loves this place. It does not have to be a literal plan.',
  ],
];
const dict = {
  we: 'The speaker and one or more other people.',
  made: '“Made it” means arrived successfully.',
  it: 'In “made it”, this refers to reaching the destination.',
  just: 'Only moments before it would be too late.',
  in: '“In time” means early enough.',
  time: '“Just in time” means almost too late.',
  look: 'Turn your eyes toward something.',
  at: 'Indicates what to look toward.',
  those: 'Several things over there.',
  waves: 'Ridges of water moving across the sea.',
  i: 'The person speaking.',
  could: 'Here, it expresses something you would happily do.',
  stay: 'Remain somewhere.',
  here: 'In this place.',
  all: 'The entire length of something.',
  night: 'The time between sunset and sunrise.',
};
// Normalize punctuation before dictionary lookup.
const clean = (w) => w.toLowerCase().replace(/[.!]/g, '');
let soundChosen = false,
  saved = new Set(),
  recentLines = [],
  guided = motion,
  index = 0,
  anchor,
  continueAfter = false,
  stage = 0,
  pausedOffscreen = false;
try {
  saved = new Set(
    JSON.parse(localStorage.getItem('dualsub-coast-words') || '[]').filter((w) => Object.hasOwn(dict, w)),
  );
} catch {}
function reportWords() {
  if (parent !== window) parent.postMessage([...saved], location.origin);
}
reportWords();
function render() {
  $('#lines').innerHTML = cues
    .map(
      (line, i) =>
        '<div class="line"><button class="replay" aria-label="Replay sentence ' +
        (i + 1) +
        '">↻</button><div>' +
        line[0]
          .split(' ')
          .map((w) => '<button class="word">' + w + '</button>')
          .join(' ') +
        '<small>' +
        line[$('select').selectedIndex + 1] +
        '</small></div></div>',
    )
    .join('');
  $$('.line').forEach(
    (row, i) =>
      (row.onclick = (e) => (e.target.matches('.word') ? define(clean(e.target.textContent)) : replay(i))),
  );
  sync();
}
function sync() {
  index = Math.min(2, Math.floor(v.currentTime / 3));
  $('progress').value = v.currentTime;
  $$('.line').forEach((el, i) => el.classList.toggle('active', i === index));
  const words = $$('.active .word'),
    n = Math.floor(((v.currentTime - index * 3 - 0.25) / [1.75, 1.45, 1.78][index]) * words.length);
  $$('.lit').forEach((el) => el.classList.remove('lit'));
  words[n]?.classList.add('lit');
  if (recentLines[0] !== index) recentLines = [index, ...recentLines.filter((x) => x !== index)];
}
function play() {
  v.play().catch(() => {
    $('#tip').textContent = 'Press play to start the lesson';
  });
}
function playing() {
  $('#play').textContent = v.paused ? '▶︎' : '❚❚';
  $('#play').setAttribute('aria-label', v.paused ? 'Play' : 'Pause');
}
function stopGuide() {
  if (!guided) return;
  guided = false;
  if (!aside.hidden) closePanel(false);
}
function replay(i) {
  if (!guided && !soundChosen) {
    v.muted = false;
    $('#mute').textContent = 'Mute';
  }
  v.currentTime = 3 * i + 0.015;
  if (motion) {
    parent.postMessage('rewind', location.origin);
    const activeRow = $$('.line')[i];
    activeRow.querySelector('small').animate(
      [
        { color: '#fff', textShadow: '0 0 14px cyan' },
        { color: '', textShadow: 'none' },
      ],
      { duration: 650 },
    );
    $$('.line')[i].animate([{ boxShadow: '0 0 0 0 #70efffcc' }, { boxShadow: '0 0 0 25px #70efff00' }], {
      duration: 630,
    });
  }
  sync();
  play();
}
function closePanel(resume = true) {
  if (quiz) {
    quiz = false;
    v.pause();
    app.classList.remove('quiz');
  }
  app.classList.remove('assisting');
  aside.hidden = $('#shade').hidden = true;
  $('#lesson-content').inert = false;
  if (resume && continueAfter && visible) play();
  if (anchor?.isConnected) anchor.focus({ preventScroll: true });
}
function openPanel(html, side = '', auto = false) {
  if (aside.hidden) {
    continueAfter = !v.paused;
    anchor = auto ? null : document.activeElement;
  }
  if (!auto) {
    v.pause();
    $('#lesson-content').inert = true;
  }
  app.classList.remove('assisting');
  aside.hidden = $('#shade').hidden = false;
  aside.className = side;
  panel.innerHTML = html;
  if (!auto) $('#close').focus({ preventScroll: true });
}
function option(label, fn) {
  const b = document.createElement('button');
  b.textContent = label;
  b.onclick = fn;
  panel.append(b);
}
function define(w, auto = false) {
  if (!Object.hasOwn(dict, w)) return;
  openPanel('<h3>' + w + '</h3><p>' + dict[w] + '</p>', 'bottom', auto);
  option(saved.has(w) ? 'Remove from vocabulary' : 'Save to vocabulary', () => {
    if (saved.has(w)) saved.delete(w);
    else saved.add(w);
    reportWords();
    if (saved.has(w)) sparkle();
    try {
      localStorage.setItem('dualsub-coast-words', JSON.stringify([...saved]));
    } catch {}
    $('#tip').textContent = saved.has(w) ? 'Saved “' + w + '” · Open ☰ to review' : 'Word removed';
    closePanel();
  });
}
function ai(auto = false) {
  const i = index;
  openPanel(
    '<h3>✦ AI assistant</h3><small>Demo · Prepared answers</small><p>' + cues[i][0] + '</p>',
    '',
    auto,
  );
  app.classList.add('assisting');
  option('Explain the current line', () => answer(cues[i][5]));
  option('How do I slow it down?', () =>
    answer('Tap the speed next to the sound control to cycle between 1×, 0.75× and 0.5×.'),
  );
  panel.insertAdjacentHTML('beforeend', '<p id="answer"></p>');
  if (auto) answer(cues[i][5]);
}
function answer(text) {
  $('#answer').textContent = text;
}
function menu() {
  openPanel('<h3>Linami</h3>', 'left');
  option('Vocabulary · ' + saved.size, () => {
    openPanel(
      '<h3>Vocabulary</h3><p>' +
        (saved.size ? 'Choose a word to review.' : 'Tap a word in the subtitles to save it here.') +
        '</p>',
      'left',
    );
    saved.forEach((w) => option(w, () => define(w)));
    option('← Menu', menu);
  });
  option('Recent lines', () => {
    openPanel('<h3>Recent lines</h3>', 'left');
    recentLines.forEach((i) =>
      option(cues[i][0], () => {
        closePanel(false);
        replay(i);
      }),
    );
    option('← Menu', menu);
  });
  option('Theme · ' + (app.classList.contains('light') ? 'Light' : 'Deep Ocean'), () => {
    parent.postMessage(app.classList.toggle('light') ? 'light' : 'dark', location.origin);
    menu();
  });
  option('Show demo again', () => {
    closePanel(false);
    stage = 0;
    guided = motion;
    v.currentTime = 0;
    play();
  });
}
$('#menu').onclick = menu;
$('#ai').onclick = () => ai();
$('#close').onclick = $('#shade').onclick = () => closePanel();
function takeControl(e) {
  if (guided && !aside.hidden && aside.contains(e.target)) {
    guided = false;
    $('#lesson-content').inert = true;
    v.pause();
    return;
  }
  stopGuide();
}
app.addEventListener('pointerdown', takeControl, true);
app.addEventListener('click', takeControl, true);
app.addEventListener('focusin', (e) => {
  if (guided && e.target.matches(':focus-visible')) takeControl(e);
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && !aside.hidden) {
    stopGuide();
    closePanel();
  }
});
$('select').onchange = () => {
  stopGuide();
  render();
};
$('#play').onclick = () => (v.paused ? play() : v.pause());
$('#mute').onclick = () => {
  soundChosen = true;
  v.muted = !v.muted;
  $('#mute').textContent = v.muted ? 'Sound on' : 'Mute';
  if (!v.muted && v.paused) play();
};
$('#speed').onclick = () => {
  v.playbackRate = v.playbackRate === 1 ? 0.75 : v.playbackRate === 0.75 ? 0.5 : 1;
  $('#speed').textContent = v.playbackRate + '×';
};
v.onplay = v.onpause = playing;
v.ontimeupdate = () => {
  sync();
  if (!guided) return;
  const t = v.currentTime;
  if (stage === 0 && t >= 5.65) {
    stage++;
    replay(1);
  } else if (stage === 1 && t >= 4.5 && t < 5.65) {
    stage++;
    define('waves', true);
  } else if (stage === 2 && t >= 6.6) {
    stage++;
    closePanel(false);
    ai(true);
  }
};
v.onended = () => {
  if (guided) {
    closePanel(false);
    guided = false;
    v.currentTime = 0;
    play();
  }
};
new IntersectionObserver(([entry]) => {
  visible = entry.isIntersecting;
  if (!visible) {
    pausedOffscreen = !v.paused;
    v.pause();
  } else if (pausedOffscreen) {
    pausedOffscreen = false;
    play();
  }
}).observe(app);
render();
async function loadLesson() {
  // A local object URL supports exact replay even when the preview host lacks byte ranges.
  try {
    const response = await fetch('lesson.mp4');
    if (!response.ok) throw Error('media unavailable');
    v.src = URL.createObjectURL(await response.blob());
  } catch {
    v.src = 'lesson.mp4';
  }
  v.addEventListener(
    'loadedmetadata',
    () => {
      if (motion && guided) {
        if (visible) play();
        else pausedOffscreen = true;
      }
    },
    { once: true },
  );
}
loadLesson();
let quiz = false;
let round = 0;
const answers = [];
const questions = [
  ['just', ['only', 'just', 'still']],
  ['those', ['those', 'these', 'the']],
  ['could', ['can', 'would', 'could']],
];
function hear() {
  v.currentTime = 3 * round;
  v.muted = false;
  soundChosen = true;
  $('#mute').textContent = 'Mute';
  play();
}
v.addEventListener('timeupdate', () => {
  if (quiz && v.currentTime >= 3 * round + 2.8) v.pause();
});

async function shareScore() {
  const url = 'https://linamiapp.com/#listen';
  const text = 'I got ' + answers.filter(Boolean).length + '/3 on Linami’s English listening challenge. Can you catch all three words?';
  const status = $('#share-status');
  try {
    if (navigator.share) {
      await navigator.share({ text, url });
    } else {
      await navigator.clipboard.writeText(text + ' ' + url);
      status.textContent = 'Score and link copied.';
    }
  } catch (error) {
    if (error.name !== 'AbortError') status.textContent = text + ' ' + url;
  }
}
function showScore() {
  openPanel(
    '<h3>Your score · ' + answers.filter(Boolean).length + '/3</h3><p>One point for each word you caught on the first try.</p>' +
      '<div class="recap"></div><p id="share-status" role="status"></p>',
    'left',
  );
  questions.forEach(([word], i) => {
    const item = document.createElement('span');
    item.textContent = (answers[i] ? '✓ ' : '↻ ') + word;
    item.setAttribute('aria-label', word + (answers[i] ? ' correct' : ' review'));
    $('.recap').append(item);
  });
  option(navigator.share ? 'Challenge a friend' : 'Copy score and link', shareScore);
  panel.lastElementChild.className = 'invite';
  option('Try again', () => challenge());
  option('Practice for five minutes', () => {
    openPanel(
      '<h3>Five minutes by the sea</h3><ol>' +
        '<li>1 minute · Listen to the clip without reading. What did the speakers see?</li>' +
        '<li>2 minutes · Replay each line twice. Pause and say it with the same rhythm.</li>' +
        '<li>1 minute · Tap a new word and save it.</li>' +
        '<li>1 minute · Look away and retell the scene. Tomorrow, try a new video in Linami’s Explore tab.</li></ol>',
      'left',
    );
    option('Play the scene', () => {
      closePanel(false);
      replay(0);
    });
  });
  const install = document.createElement('a');
  install.textContent = 'Get Linami on Google Play';
  install.href = 'https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play';
  install.target = '_blank';
  install.rel = 'noopener noreferrer';
  panel.append(install);
}
function askWord(autoplay) {
  const [correct, choices] = questions[round];
  const prompt = cues[round][0].replace(correct, '___');
  openPanel(
    '<h3>Listen closely · ' + (round + 1) + '/3</h3><p>' + prompt +
      '</p><button id="hear">▶︎ Listen</button><small>Which word did you hear?</small>' +
      '<div id="answers"></div><p id="result" role="status"></p>',
    'left',
  );
  aside.scrollTop = 0;
  $('#hear').onclick = hear;
  for (const word of choices) {
    const button = document.createElement('button');
    button.textContent = word;
    button.onclick = () => {
      if (button.disabled) return;
      for (const answer of $$('#answers button')) answer.disabled = true;
      const right = word === correct;
      answers[round] = right;
      $('#result').textContent = (right ? 'Correct! ' : 'Listen for “' + correct + '”. ') + dict[correct];
      option(round === questions.length - 1 ? 'See my score' : 'Next sentence', () => {
        if (round === questions.length - 1) showScore();
        else {
          round++;
          askWord(true);
        }
      });
      panel.lastElementChild.focus({ preventScroll: true });
    };
    $('#answers').append(button);
  }
  if (autoplay) hear();
}
function challenge(autoplay = true) {
  stopGuide();
  pausedOffscreen = false;
  app.classList.add('quiz');
  quiz = true;
  round = 0;
  answers.length = 0;
  askWord(autoplay);
  continueAfter = false;
}
addEventListener('message', (e) => {
  if (e.origin !== location.origin || e.source !== parent) return;
  if (e.data === 'invite') challenge(false);
  if (e.data === 'challenge') challenge();
  if (e.data === 'read-words') reportWords();
});
function sparkle() {
  if (!motion) return;
  const gem = document.createElement('i');
  const start = $('.active').getBoundingClientRect(),
    target = $('#menu').getBoundingClientRect();
  gem.className = 'gem';
  app.append(gem);
  const x = start.right - 60,
    y = start.top + 20;
  gem.animate(
    [
      { transform: 'translate(' + x + 'px,' + y + 'px) rotate(45deg) scale(0)' },
      { transform: 'translate(' + x + 'px,' + (y - 30) + 'px) rotate(135deg) scale(1)', offset: 0.3 },
      {
        transform:
          'translate(' + (target.left + 10) + 'px,' + (target.top + 12) + 'px) rotate(315deg) scale(.3)',
      },
    ],
    { duration: 820, easing: 'ease-in-out' },
  ).onfinish = () => gem.remove();
}
