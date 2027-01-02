// A sample save stays in this browser. Never read app data or send the words to a service.
(function () {
  const collection = document.querySelector('#collection');
  const list = collection.querySelector('ul');
  const sample = document.querySelector('.sample iframe');
  const reduce = matchMedia('(prefers-reduced-motion: reduce)');

  function display(words) {
    list.replaceChildren();
    collection.hidden = !words.length;
    document.querySelector('#word-total').textContent = words.length;
    for (const word of words) {
      const item = document.createElement('li');
      item.textContent = word;
      list.append(item);
    }
  }

  if (sample) {
    const listen = document.querySelector('#listen');
    function openInvite() {
      if (location.hash !== '#listen') return;
      sample.contentWindow.postMessage('invite', location.origin);
      sample.parentElement.scrollIntoView({ block: 'center' });
    }
    sample.addEventListener('load', openInvite, { once: true });
    window.addEventListener('hashchange', openInvite);
    openInvite();
    listen.onclick = () => sample.contentWindow.postMessage('challenge', location.origin);
    window.addEventListener('message', (event) => {
      if (event.origin !== location.origin || event.source !== sample.contentWindow) return;
      if (event.data === 'rewind') {
        window.dispatchEvent(new Event('subtitle-replay'));
      } else if (event.data === 'light' || event.data === 'dark') {
        document.body.classList.toggle('daylight', event.data === 'light');
      } else if (Array.isArray(event.data)) {
        display(
          event.data.filter((word) => typeof word === 'string' && /^[a-z]{1,24}$/.test(word)).slice(0, 20),
        );
      }
    });
    // The frame and the deferred parent scripts can finish in either order.
    sample.contentWindow.postMessage('read-words', location.origin);
  } else {
    const button = document.querySelector('.save-word');
    const title = document.querySelector('#wword');
    const words = new Set();
    const key = 'dualsub-demo-words';
    try {
      for (const word of JSON.parse(localStorage.getItem(key) || '[]')) {
        if (typeof word === 'string' && Object.hasOwn(window.DEMO_DATA.words, word)) words.add(word);
      }
    } catch {
      /* Storage can be unavailable. */
    }
    function refresh() {
      const saved = words.has(title.textContent.toLowerCase());
      button.textContent = saved ? button.dataset.remove : button.dataset.save;
    }
    new MutationObserver(refresh).observe(title, { childList: true });
    button.onclick = () => {
      const word = title.textContent.toLowerCase();
      if (words.has(word)) words.delete(word);
      else words.add(word);
      refresh();
      display([...words]);
      try {
        localStorage.setItem(key, JSON.stringify([...words]));
      } catch {}
    };
    display([...words]);
  }

  if (reduce.matches) return;
  window.addEventListener('subtitle-replay', () => {
    const phone = sample || document.querySelector('#phone');
    phone.animate([{ boxShadow: '0 0 0 1px #86efff' }, { boxShadow: '0 0 0 36px #0079ff00' }], {
      duration: 650,
    });
  });
})();
