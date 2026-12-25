package com.kienhoang.dualsubreplay.ui

import android.view.MotionEvent
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import org.json.JSONObject
import kotlin.math.abs

/** A finger that went this far sideways meant to move a row (dp, which is also the page's px). */
private const val SWIPE_DP = 36f

/** Android may take the touch away from the page as soon as something else claims it, so less counts then. */
private const val TAKEN_SWIPE_DP = 8f

/** Longer than the page needs to settle after the finger left. */
private const val LOOK_AFTER_SWIPE_MS = 600L

/** A few lines say what is wrong; more would push other problems out of the log. */
private const val MAX_REPORTS = 5

/**
 * YouTube's rows of videos (such as History on its You page) did not move sideways in the app while they did in
 * Chrome (owner report 2026-12-25, docs/specs/2026-12-26-stuck-video-rows.md). The GitHub build moves such a row
 * itself; the Play build ([IS_PLAY_BUILD]) leaves YouTube's page as it is.
 */
internal fun movesStuckRows(playStore: Boolean = IS_PLAY_BUILD): Boolean = !playStore

/**
 * Watches sideways swipes on a row of videos and only steps in when the row stays where it is: first by scrolling
 * it, and when the page scrolls it straight back, by sliding its videos along. A row is found by its shape (links
 * side by side, wider than the screen), not by YouTube's names. The page's own events are never held back, so
 * scrolling up and down, taps and long presses stay as they are. `take()` tells what the last swipe met, once.
 * GitHub build only: see [movesStuckRows].
 */
internal val WEB_STUCK_ROW_SCRIPT: String =
    """
    (function() {
      const host = window.location.hostname.toLowerCase().replace(/\.${'$'}/, '');
      if (window.location.protocol !== 'https:' ||
          !(host === 'youtube.com' || host.endsWith('.youtube.com'))) return false;
      if (window.__dualSubStuckRow) return true;
      const slidBy = new WeakMap();
      let touch = null;
      let last = null;
      let seen = false;
      const left = function(el) { return el.getBoundingClientRect().left; };
      const label = function(el) {
        const name = el.classList && el.classList[0] ? '.' + el.classList[0] : '';
        return (el.localName + name).slice(0, 40);
      };
      const edges = function(items) {
        let from = Infinity, to = -Infinity;
        items.forEach(function(item) {
          const box = item.getBoundingClientRect();
          if (!box.width) return;
          from = Math.min(from, box.left);
          to = Math.max(to, box.right);
        });
        return { from: from, to: to };
      };
      const findRow = function(target) {
        for (let strip = target; strip && strip !== document.body && strip !== document.documentElement;
            strip = strip.parentElement) {
          if (strip.getBoundingClientRect().height > window.innerHeight * 0.75) return null;
          const items = Array.from(strip.children).filter(function(child) {
            return child.matches('a[href]') || child.querySelector('a[href]');
          });
          if (items.length < 2) continue;
          const span = edges(items);
          if (span.to - span.from < window.innerWidth * 1.1) continue;
          let row = strip;
          while (row && row !== document.body && getComputedStyle(row).overflowX === 'visible') row = row.parentElement;
          if (!row || row === document.body || row === document.documentElement) return null;
          if (row.getBoundingClientRect().height > window.innerHeight * 0.75) return null;
          return { row: row, strip: strip, items: items };
        }
        return null;
      };
      const hasRoom = function(found, towards) {
        const span = edges(found.items);
        const box = found.row.getBoundingClientRect();
        return towards < 0 ? span.to > box.right + 4 : span.from < box.left - 4;
      };
      const scrollRow = function(now) {
        now.row.scrollTo({ left: now.scrolledFrom - now.dragged, behavior: 'instant' });
      };
      const slideRow = function(now) {
        const by = Math.max(-now.roomAfter, Math.min(now.roomBefore, now.dragged));
        slidBy.set(now.strip, now.slidFrom + by);
        const movers = now.strip === now.row ? Array.from(now.strip.children) : [now.strip];
        movers.forEach(function(mover) { mover.style.translate = (now.slidFrom + by) + 'px'; });
      };
      const help = function(now) {
        if (now.how === '') {
          if (Math.abs(now.dragged) < 28 || performance.now() - now.since < 90) return;
          if (Math.abs(left(now.target) - now.startedAt) > 3) { now.how = 'page'; return; }
          now.how = 'scroll';
          now.scrolledFrom = now.row.scrollLeft;
          now.helpedAt = now.dragged;
        } else if (now.how === 'scroll' && Math.abs(now.dragged - now.helpedAt) > 8 &&
            Math.abs(left(now.target) - now.startedAt) <= 3) {
          const span = edges(now.items);
          const box = now.row.getBoundingClientRect();
          now.how = 'slide';
          now.slidFrom = slidBy.get(now.strip) || 0;
          now.roomAfter = Math.max(0, span.to - box.right);
          now.roomBefore = Math.max(0, box.left - span.from);
        }
        if (now.how === 'scroll') scrollRow(now);
        if (now.how === 'slide') slideRow(now);
      };
      const listen = { capture: true, passive: true };
      document.addEventListener('touchstart', function(event) {
        seen = true;
        const finger = event.touches[0];
        const ok = event.touches.length === 1 && event.target instanceof Element;
        touch = ok ? { target: event.target, x: finger.clientX, y: finger.clientY, moves: 0, how: '' } : null;
      }, listen);
      document.addEventListener('touchmove', function(event) {
        if (!touch) return;
        const finger = event.touches[0];
        touch.moves += 1;
        if (!touch.since) {
          const dx = finger.clientX - touch.x;
          const dy = finger.clientY - touch.y;
          if (Math.max(Math.abs(dx), Math.abs(dy)) < 12) return;
          if (Math.abs(dx) < Math.abs(dy) * 1.5) { touch = null; return; }
          const found = findRow(touch.target);
          touch.since = performance.now();
          touch.room = !!found && hasRoom(found, dx);
          if (found) Object.assign(touch, found);
          touch.startedAt = left(touch.target);
          touch.x = finger.clientX;
        }
        touch.dragged = finger.clientX - touch.x;
        if (touch.row && touch.room && touch.row.isConnected) help(touch);
      }, listen);
      window.addEventListener('touchmove', function(event) {
        if (touch && event.defaultPrevented) touch.stopped = true;
      }, { passive: true });
      const finish = function(cancelled) {
        if (touch && touch.since) {
          touch.cancelled = cancelled;
          last = touch;
        }
        touch = null;
      };
      document.addEventListener('touchend', function() { finish(false); }, listen);
      document.addEventListener('touchcancel', function() { finish(true); }, listen);
      const heldBackBy = function(target) {
        for (let el = target; el; el = el.parentElement) {
          const action = getComputedStyle(el).touchAction;
          if (action !== 'auto' && action !== 'manipulation') return action + ' at ' + label(el);
        }
        return 'free';
      };
      window.__dualSubStuckRow = {
        take: function() {
          const swipe = last;
          const answer = { seen: seen, sideways: !!swipe, feed: window.location.pathname.startsWith('/feed/') };
          last = null;
          seen = false;
          if (!swipe) return answer;
          answer.how = swipe.how;
          answer.moves = swipe.moves;
          answer.stopped = !!swipe.stopped;
          answer.cancelled = swipe.cancelled;
          answer.moved = Math.abs(left(swipe.target) - swipe.startedAt) > 3;
          answer.held = heldBackBy(swipe.target);
          if (!swipe.row) return answer;
          answer.row = label(swipe.row);
          answer.room = swipe.room;
          answer.overflow = getComputedStyle(swipe.row).overflowX;
          answer.wide = swipe.row.scrollWidth;
          answer.shown = swipe.row.clientWidth;
          return answer;
        }
      };
      return true;
    })();
    """.trimIndent()

private const val TAKE_LAST_SWIPE_SCRIPT = "window.__dualSubStuckRow ? window.__dualSubStuckRow.take() : null"

/** A sideways swipe as Android gave it to the page: [taken] when Android took it away again. */
internal data class SidewaysSwipe(
    val moves: Int,
    val taken: Boolean,
)

/** Tells a sideways swipe with one finger from every other touch; it only watches. Distances in px. */
internal class SidewaysSwipeWatch(
    private val swipePx: Float,
    private val takenSwipePx: Float,
) {
    private var down: Pair<Float, Float>? = null
    private var moves = 0

    fun onTouch(
        action: Int,
        x: Float,
        y: Float,
    ): SidewaysSwipe? {
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                down = x to y
                moves = 0
            }
            MotionEvent.ACTION_MOVE -> moves += 1
            MotionEvent.ACTION_POINTER_DOWN -> down = null
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val (fromX, fromY) = down ?: return null
                down = null
                val taken = action == MotionEvent.ACTION_CANCEL
                val across = abs(x - fromX)
                val enough = across >= (if (taken) takenSwipePx else swipePx) && across > abs(y - fromY) * SIDEWAYS_RATIO
                return if (enough) SidewaysSwipe(moves, taken) else null
            }
        }
        return null
    }

    private companion object {
        const val SIDEWAYS_RATIO = 1.5f
    }
}

/**
 * The problem log's line for a [swipe] that a row did not follow by itself, from the page's [raw] answer; null when
 * nothing was wrong. YouTube's element names and sizes only: never a title, a channel, a link or an account.
 */
internal fun stuckRowProblem(
    swipe: SidewaysSwipe,
    raw: String?,
): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    val page = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val feed = page.optBoolean("feed")
    val touch =
        buildString {
            append("moves ${swipe.moves}/${page.optInt("moves")}")
            if (swipe.taken) append(", taken by Android")
            if (page.optBoolean("cancelled")) append(", cancelled")
            if (page.optBoolean("stopped")) append(", stopped by page")
        }
    if (!page.optBoolean("seen")) return "page got no touch; $touch".takeIf { feed }
    if (!page.optBoolean("sideways")) return null
    val moved = page.optBoolean("moved")
    val held = "held ${page.optString("held")}"
    val row = page.optString("row")
    if (row.isEmpty()) return "no row found; $touch; $held".takeIf { feed && !moved }
    val helped = page.optString("how").takeIf { it == "scroll" || it == "slide" }
    val result =
        when {
            !page.optBoolean("room") -> return null
            helped == null -> if (moved) return null else "stuck"
            moved -> "moved by our $helped"
            else -> "stuck after our $helped"
        }
    return "$result; $touch; $row ${page.optString("overflow")} ${page.optInt("wide")}/${page.optInt("shown")}; $held"
}

/** Notes rows that did not follow a sideways swipe in the problem log, a few times at most per page view. */
internal fun OffScreenPlaybackWebView.noteStuckRows(
    report: (String) -> Unit = { ProblemLog.record(ProblemArea.ROW_SWIPE, it) },
) {
    val density = resources.displayMetrics.density
    val watch = SidewaysSwipeWatch(SWIPE_DP * density, TAKEN_SWIPE_DP * density)
    var reports = 0
    touchWatch = { event ->
        val swipe = watch.onTouch(event.actionMasked, event.x, event.y)
        if (swipe != null && reports < MAX_REPORTS) {
            postDelayed({
                if (isAttachedToWindow && isYouTubeWebUrl(url.orEmpty())) {
                    evaluateJavascript(TAKE_LAST_SWIPE_SCRIPT) { raw ->
                        stuckRowProblem(swipe, raw)?.let {
                            reports += 1
                            report(it)
                        }
                    }
                }
            }, LOOK_AFTER_SWIPE_MS)
        }
    }
}
