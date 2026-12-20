package com.kienhoang.dualsubreplay.ui

/**
 * Keep the page video attached and playing. A transformed ancestor would otherwise constrain
 * fixed positioning to the small watch player. Removing the stylesheet restores page layout.
 */
internal fun inlinePipScript(active: Boolean): String =
    """
    (function() {
      const host = location.hostname.toLowerCase().replace(/\.$/, '');
      if (location.protocol !== 'https:' || !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      const id = 'dual-sub-inline-pip';
      const previous = document.getElementById(id);
      if (previous && previous.tagName === 'STYLE') previous.remove();
      document.querySelectorAll('[data-dual-sub-pip]').forEach(function(node) {
        node.removeAttribute('data-dual-sub-pip');
      });
      if (!$active) return true;
      const videos = Array.from(document.querySelectorAll('video'));
      const video = videos.find(function(item) { return !item.paused && !item.ended; })
          || videos.find(function(item) { return item.readyState > 0; }) || videos[0];
      if (!video) return false;
      video.setAttribute('data-dual-sub-pip', 'video');
      for (let node = video.parentElement; node; node = node.parentElement) {
        node.setAttribute('data-dual-sub-pip', 'ancestor');
      }
      const style = document.createElement('style');
      style.id = id;
      style.textContent = `
        html { background: black !important; }
        body *:not([data-dual-sub-pip]) { visibility: hidden !important; }
        [data-dual-sub-pip="ancestor"] {
          visibility: visible !important; transform: none !important; perspective: none !important; filter: none !important;
          contain: none !important; will-change: auto !important; clip-path: none !important;
          overflow: visible !important; opacity: 1 !important; content-visibility: visible !important;
        }
        html body video[data-dual-sub-pip="video"] {
          visibility: visible !important; position: fixed !important; inset: 0 !important;
          width: 100vw !important; height: 100vh !important; transform: none !important;
          max-width: none !important; max-height: none !important; margin: 0 !important;
          object-fit: contain !important; background: black !important; z-index: 2147483647 !important;
        }`;
      document.head.appendChild(style);
      return true;
    })();
    """.trimIndent()
