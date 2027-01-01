package com.kienhoang.dualsubreplay.ui

/**
 * Installed at document start so a site's selection handlers can't swallow a long press first.
 * No bridge. Only the Android view asks for a hit after a finger tap or Android selection.
 */
internal const val ENABLE_WEB_SELECTION = """
(() => {
  if (window.top !== window || window.__linamiTextHit) return;
  const prose = 'p,article,main,section,blockquote,li,figcaption,h1,h2,h3,h4,h5,h6,td,dd,dt,div,span,b,strong,i,em,small,mark,u,s,sub,sup';
  const controls = 'a,button,input,textarea,select,option,label,form,nav,video,audio,canvas,svg,summary,' +
    '[contenteditable],[role=button],[role=link],[role=textbox],[role=slider],[role=menuitem],[role=tab],' +
    '[role=navigation],[role=toolbar],[aria-hidden=true],[hidden],[draggable=true]';
  const readable = el => el && !el.isContentEditable && !el.closest(controls) &&
      el.closest(prose) && !el.closest('[inert]');
  // A selection is a deliberate choice, so links and buttons inside a paragraph may be part of it. Typed text never is.
  const typed = 'input,textarea,select,form,[contenteditable],[role=textbox]';
  const selectable = el => el && !el.isContentEditable && !el.closest(typed) && el.closest(prose) && !el.closest('[inert]');
  const sentenceBlock = el => el.closest('p,h1,h2,h3,h4,h5,h6,li,blockquote,.dsr-bilingual-tr') || el;
  function around(block,text) {
    const begin = Math.max(0,block.indexOf(text)-160);
    return block.slice(begin,begin+400);
  }
  function install() {
    if (!document.head || document.getElementById('linami-web-selection')) return;
    const style = document.createElement('style');
    style.id = 'linami-web-selection';
    // Links within a paragraph too, or a copied or translated sentence would silently lose those words.
    style.textContent = ':is(' + prose + '):not(:is(' + controls + '),:is(' + controls + ') *),' +
        ':is(p,li,blockquote,td,dd,figcaption) :is(a,a *)' +
        '{-webkit-user-select:text!important;user-select:text!important;-webkit-touch-callout:default!important}' +
        '::highlight(linami-word){background:rgba(68,169,244,.42)}';
    document.head.appendChild(style);
  }
  install();
  document.addEventListener('DOMContentLoaded', install, {once:true});
  function textAt(node) { return node?.nodeType === 3 ? node.parentElement : node; }
  function protect(event) {
    if (!event.isTrusted) return;
    const target = event.type === 'copy' ? textAt(getSelection()?.anchorNode) : textAt(event.target);
    if (readable(target) && !document.activeElement?.matches('input,textarea,[contenteditable]')) {
      event.stopImmediatePropagation();
    }
  }
  for (const type of ['selectstart','copy','contextmenu']) window.addEventListener(type,protect,true);
  // Restore selection on touched text even if the page used an inline !important rule.
  window.addEventListener('pointerdown',event=>{
    const el=textAt(event.target);
    if (!event.isTrusted || !readable(el)) return;
    if (getComputedStyle(el).userSelect==='none') el.style.setProperty('user-select','text','important');
  },{capture:true,passive:true});
  function meta(el) {
    const lang = el.closest('[lang]')?.lang || '';
    return {lang:lang.slice(0,32),translated:!!el.closest('.dsr-bilingual-tr')};
  }
  // The declared language is often the menus', so Android checks it against the page's own prose around the text.
  function near(el) {
    const block = sentenceBlock(el);
    const walk = document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);
    const read = step => {
      let text = '';
      walk.currentNode = block;
      for (let i=0; i<200 && text.length<300 && walk[step](); i++) {
        const node = walk.currentNode, parent = node.parentElement;
        if (!/\p{L}/u.test(node.data) || !readable(parent) || parent.closest('script,style,noscript,.dsr-bilingual-tr')) continue;
        text += node.data.trim().slice(0,300) + '\n';
      }
      return text.slice(0,300);
    };
    return read('nextNode') + '\n' + read('previousNode');
  }
  window.__linamiTextHit = (fx,fy) => {
    const sel = getSelection();
    if (!sel) return null;
    if (fx === null) {
      const el = textAt(sel.anchorNode);
      if (sel.isCollapsed || !selectable(el) || !selectable(textAt(sel.focusNode))) return null;
      const text = sel.toString().trim();
      if (!text || text.length > 400 || !sel.rangeCount) return null;
      const range = sel.getRangeAt(0);
      // Readable endpoints alone do not exclude a form in the middle of the selection.
      const root = range.commonAncestorContainer;
      if (root.nodeType === 1) {
        for (const control of root.querySelectorAll(typed)) {
          if (range.intersectsNode(control)) return null;
        }
      }
      const start = textAt(range.startContainer);
      const first = meta(start);
      if (first.translated !== meta(textAt(range.endContainer)).translated) return null;
      return {text,line:around(sentenceBlock(start).innerText || text,text),near:near(start),...first};
    }
    if (!sel.isCollapsed) return null;
    const v = window.visualViewport;
    const w = v?.width || innerWidth, h = v?.height || innerHeight;
    const left = v?.offsetLeft || 0, top = v?.offsetTop || 0;
    const x = fx*w+left, y = fy*h+top;
    const el = document.elementFromPoint(x,y);
    if (!readable(el)) return null;
    const caret = document.caretRangeFromPoint(x,y);
    const node = caret?.startContainer;
    if (node?.nodeType !== 3 || !el.contains(node) || !readable(node.parentElement)) return null;
    const raw = node.data, pos = caret.startOffset;
    if (raw.length > 48000) return null;
    const letter = /[\p{L}\p{M}\p{N}]/u;
    const range = document.createRange();
    // A caret is a boundary. A tap on the right half of the last glyph can yield the next offset.
    for (const i of [pos,pos-1]) {
      if (i<0 || i>=raw.length || !letter.test(raw[i])) continue;
      range.setStart(node,i); range.setEnd(node,i+1);
      const rect = range.getBoundingClientRect();
      if (x<rect.left-1 || x>rect.right+1 || y<rect.top || y>rect.bottom) continue;
      let a=i,b=i+1;
      if (Intl.Segmenter && /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}\p{Script=Thai}]/u.test(raw[i])) {
        const hit = new Intl.Segmenter(undefined,{granularity:'word'}).segment(raw).containing(i);
        a=hit.index; b=a+hit.segment.length;
      } else {
        const part = /[\p{L}\p{M}\p{N}'’-]/u;
        while (a>0 && part.test(raw[a-1])) a--;
        while (b<raw.length && part.test(raw[b])) b++;
        while (a<i && !letter.test(raw[a])) a++;
        while (b>i+1 && !letter.test(raw[b-1])) b--;
      }
      if (b-a>64) return null;
      range.setStart(node,a); range.setEnd(node,b);
      if (window.CSS?.highlights && window.Highlight) CSS.highlights.set('linami-word',new Highlight(range));
      const text = raw.slice(a,b);
      return {text,line:around(sentenceBlock(el).innerText || raw,text),near:near(el),...meta(el)};
    }
    return null;
  };
})();
"""

internal const val CLEAR_WEB_WORD = "window.CSS?.highlights?.delete('linami-word')"
