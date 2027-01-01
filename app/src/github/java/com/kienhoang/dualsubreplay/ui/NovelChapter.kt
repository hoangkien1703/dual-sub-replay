package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.net.URI
import kotlin.coroutines.resume

/** Snapshot only. File text, OCR results and translations never enter a website's JavaScript context. */
internal const val NOVEL_CHAPTER = """
(() => {
  const skip = 'header,footer,aside,nav,form,button,textarea,script,style,[contenteditable],[hidden],[aria-hidden=true],[translate=no],.dsr-bilingual-tr';
  const visible = el => !el.closest(skip) && el.getClientRects().length &&
    getComputedStyle(el).visibility === 'visible' && getComputedStyle(el).opacity !== '0';
  const blocks = Array.from(document.querySelectorAll('p,blockquote,h1,h2,h3,h4,li,div,section,article'))
    .filter(el => !el.querySelector('p,blockquote,h1,h2,h3,h4,li,div,section,article,input,textarea,button,[contenteditable]') &&
       visible(el) && el.innerText.trim());
  const scores = new Map();
  for (const el of blocks) {
    let parent = el.parentElement;
    for (let i=0; i<3 && parent; i++,parent=parent.parentElement) {
      const score = Math.min(el.innerText.length,500) * (el.matches('p')?3:1) / (1+i);
      scores.set(parent,(scores.get(parent)||0)+score);
    }
  }
  const root = [...scores].sort((a,b)=>b[1]-a[1])[0]?.[0] || document.body;
  const lines = [];
  let size = 0, start = -1;
  for (const el of blocks) {
    if (!root.contains(el)) continue;
    const line = el.innerText.trim();
    if (start < 0 && el.getBoundingClientRect().bottom > 0) start = lines.length;
    if ((size += line.length) > 400000 || lines.length >= 4000) break;
    lines.push(line);
  }
  const links = Array.from(document.links).filter(el => visible(el) && el.origin===location.origin);
  const chapter = (rel,match) => (links.find(a=>a.relList.contains(rel)) ||
    links.find(a=>match.test((a.getAttribute('aria-label')||a.innerText).trim())))?.href || '';
  return {lines,start,prev:chapter('prev',/^(prev(ious)?( chapter)?|chương trước|上一章|前の章|bab sebelumnya)$/i),
    next:chapter('next',/^(next( chapter)?|chương sau|chương tiếp theo|下一章|次の章|bab berikutnya)$/i)};
})()
"""

internal fun chapterLink(
    base: String,
    link: String,
): String? =
    runCatching {
        val from = URI(base)
        val to = URI(link)
        link.takeIf {
            from.scheme == "https" && to.scheme == "https" && from.host != null &&
                from.host == to.host && from.port == to.port && to.userInfo == null && !link.contains('\\') && link != base
        }
    }.getOrNull()

internal suspend fun WebView.chapter(url: String): NovelBook {
    val result =
        suspendCancellableCoroutine { continuation ->
            evaluateJavascript(NOVEL_CHAPTER) { value ->
                if (continuation.isActive) continuation.resume(value)
            }
        }
    check(this.url == url && result.length < 2500000)
    val data = JSONObject(result)
    val lines = data.getJSONArray("lines")
    val before = data.optInt("start")
    val rows = ArrayList<String>()
    var start = 0
    for (i in 0 until minOf(4000, lines.length())) {
        if (i == before) start = rows.size
        rows.addAll(novelRows(lines.getString(i)))
    }
    return NovelBook(
        rows,
        start = start,
        previous = chapterLink(url, data.optString("prev")),
        next = chapterLink(url, data.optString("next")),
    )
}
