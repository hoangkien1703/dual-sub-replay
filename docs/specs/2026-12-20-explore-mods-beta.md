# Explore (beta): User Mods System (`.dsrmod`) — GitHub Build First

**Date:** 2026-12-20
**Status:** In progress. Owner decision 2026-12-21: build all three tiers in the GitHub build, one PR per tier (Section 8).
**Target build:** `github` flavor only (compiled out of `play` flavor)

---

## 1. Goal

Add an experimental **Mods (beta)** system under **Explore (beta)** in the **GitHub build** so users can import and run self-contained `.dsrmod` packages created by themselves, the community, or an AI assistant.

Android does not allow installed APKs to modify their own compiled code at runtime, and Google Play prohibits self-updating or loading remote executable code (`.dex`, `.jar`, `.so`). Instead, this mod system uses two safe mechanisms:

1. **Tier 1 — Data-driven UI & AI configs** (`theme.json`, `actions.json`): pure JSON parsed, clamped, and validated in Kotlin.
2. **Tier 2 — Sandboxed WebView mini-widgets** (`widget/index.html`, CSS, JS): interactive HTML/CSS/JS tools running in a dedicated, cookieless WebView with a narrow permission-checked Kotlin message bridge.

Testing this exclusively in the **GitHub build** first lets us iterate on the mod contract and UX without risking Google Play policy rejections.

---

## 2. Non-Goals (v1)

* **No Play Store inclusion:** Zero mod runtime code, strings, or WebView bridge code may be compiled into the `play` bundle (must follow `docs/specs/2026-12-06-play-strip-forbidden-code.md` and pass `tools/check_play_bundle.py` and `tools/check_play_manifest.py`).
* **No executable Android payloads:** Reject `.dex`, `.jar`, `.so`, `.apk`, `.class`, or native binaries.
* **No mod scripts in the YouTube or web browser screens:** Never inject user/mod JavaScript into `WebBrowserScreen.kt` or `YouTubeBrowserScreen.kt`. Those WebViews share authenticated `CookieManager` sessions, so untrusted JS there could hijack accounts or exfiltrate session tokens. Tier 3 page scripts run only in their own guest browser (**Section 9**).
* **No remote mod store or auto-updater in v1:** Users import local `.dsrmod` / `.zip` files via Android's Storage Access Framework (`ActivityResultContracts.OpenDocument`).
* **No direct API key exposure:** Mods never read or receive Gemini/OpenRouter/translation API keys.

---

## 3. Capability Tiers

| Tier | Package Contents | User-Facing Capabilities | Status in v1 |
| :--- | :--- | :--- | :--- |
| **Tier 1: Data-only** | `manifest.json` + optional `theme.json`, `actions.json` | Custom color palettes, subtitle size/opacity presets, custom quick-action prompt chips in the AI assistant | **In scope** |
| **Tier 2: Sandboxed Widget** | `manifest.json` + `widget/index.html`, CSS, JS | Mini quiz games, grammar/sentence visualizers, line flashcard drills, custom transcript review tools | **In scope** |
| **Tier 3: Site Adapters & Userscripts** | Declarative site rules (`site-adapter.json`) or host-scoped JS in a guest WebView | Site-specific subtitle extractors or page tweaks | **In scope (owner 2026-12-21)**, with the guards in Section 9 |

### 3.1 The Mods setting (owner 2026-12-21)

* **Settings → Explore (beta) → Mods** sits next to Floating window (PiP) and PiP subtitles, GitHub build only, never in the TV layout.
* The learner picks what mods may do, one level at a time: **Off** (the default), **Themes and AI questions** (tier 1), **Widgets** (tiers 1–2) or **Page scripts** (tiers 1–3). Each level includes the ones before it. The choice (`mods_tier`) stays on the device: it is never shared or backed up.
* Choosing **Page scripts** first shows a warning that says what page scripts can read and change, that they run only in a separate browser with its own sign-ins, and never on YouTube, Google, sign-in or banking pages. Nothing changes unless the learner taps **Turn on**.
* Importing a mod above the chosen level is refused with a message that names the level it needs. A mod that was added before the level went down stays in the list, paused, and shows the level it needs.
* Importing a tier 3 mod, or turning one on, shows the sites it wants to change; the learner allows each site (Section 9).
* The Mods page (from the setting or the Explore card) imports mods, turns each one on or off, removes it, puts back the app's own colours and turns every mod off.

---

## 4. `.dsrmod` Package Contract

A `.dsrmod` file is a standard ZIP archive (users can rename `.zip` to `.dsrmod`, and the importer accepts both `.dsrmod` and `.zip`).

### 4.1 Archive Layout

```text
my-study-mod.dsrmod (ZIP)
├── manifest.json       # Required
├── theme.json          # Optional (Tier 1)
├── actions.json        # Optional (Tier 1)
└── widget/             # Optional (Tier 2)
    ├── index.html      # Required when "widget" capability is declared
    ├── style.css
    └── app.js
```

### 4.2 `manifest.json` Schema

```json
{
  "schemaVersion": 1,
  "id": "kien.jlpt_line_quiz",
  "name": "JLPT Line Quiz",
  "version": "1.0.0",
  "author": "hoangkien1703",
  "description": "Quick fill-in-the-blank quiz from the current video's subtitles.",
  "minAppVersion": 1,
  "capabilities": ["theme", "actions", "widget"],
  "permissions": ["read_subtitles", "control_playback"],
  "widgetEntry": "widget/index.html"
}
```

**Validation rules:**
* `schemaVersion`: must equal `1` (keep the parser version-dispatched so future `schemaVersion: 2` can add Tier 3 fields cleanly).
* `id`: required, lowercase alphanumeric + dots/underscores/hyphens only (`^[a-z0-9][a-z0-9._-]{2,63}$`).
* `name`: required, 1–60 chars, trimmed.
* `version`: required, 1–24 chars (semver recommended).
* `capabilities`: non-empty subset of `["theme", "actions", "widget"]` in v1. Unknown or future capabilities (e.g., `site_adapter`, `userscript`) must fail closed with a clear user-facing message (e.g., *"This mod requires a newer version of DualSub Replay."*).
* `permissions`: optional subset of `["read_subtitles", "control_playback", "ask_ai"]`. Unknown permissions must be rejected on import (fail closed).
* `widgetEntry`: defaults to `"widget/index.html"` when `"widget"` is in `capabilities`; must be a relative path inside `widget/` with no `..`.

### 4.3 `theme.json` Schema (Tier 1)

```json
{
  "palette": {
    "surface": "#121826",
    "onSurface": "#F1F5F9",
    "accent": "#38BDF8"
  },
  "subtitles": {
    "primarySizeSp": 18,
    "secondarySizeSp": 15,
    "secondaryOpacity": 0.85,
    "boxOpacity": 0.65
  }
}
```

**Kotlin guardrails (enforced before applying):**
* **Strict allowlist:** Ignore unknown keys; only apply supported color/subtitle fields.
* **Hex validation:** Accept `#RRGGBB` (or `#AARRGGBB` where appropriate); reject malformed strings.
* **Range clamping:** Clamp font sizes (e.g., `12f..36f` sp) and opacities (`0.25f..1.0f`) so a bad config cannot make subtitles invisible or break the overlay.
* **WCAG contrast check:** Compute contrast ratio between `onSurface` and `surface` in Kotlin. Reject or auto-adjust pairs below `4.5:1`.
* **Built-in themes boundary:** Mod themes override standard surface/accent/subtitle values only; they must never unlock or mimic the app's built-in branded or animated themes.
* **What v1 applies (built 2026-12-21):** the three palette colours (all three are needed; text below 4.5:1 switches to black or white, an accent below 3:1 takes the text colour) and `subtitles.boxOpacity` (clamped 25–100%). The box darkness fills in only while the learner has not set their own. Size keys are read and ignored, because the app's own Text size setting decides sizes. Only one theme mod is on at a time.
* **One-tap Reset:** Always provide a visible **Reset mod appearance** button in the Mods UI (and when a theme mod is active) so users can revert immediately.

### 4.4 `actions.json` Schema (Tier 1)

Adds custom quick-action chips to the AI assistant panel (`AiAssistantActionChips.kt` / `AiAssistantSuggestions.kt`).

```json
{
  "actions": [
    {
      "id": "pitch_accent_hint",
      "label": "Break down grammar & nuance",
      "promptTemplate": "Explain the grammar and natural nuance of this line for a learner:\nLine: {{currentLine}}\nTranslation: {{translation}}"
    }
  ]
}
```

**Guardrails:**
* Max **8 actions per mod**; `label` max 40 chars; `promptTemplate` max 1,000 chars.
* Supported template placeholders (substituted safely as plain text in Kotlin): `{{currentLine}}`, `{{translation}}`, `{{videoTitle}}`, `{{spokenLanguage}}`, `{{targetLanguage}}`.
* Display a subtle **Mod** badge/label on chips coming from mods so users can distinguish built-in actions from mod actions.
* Mod actions send prompts through the existing AI assistant flow (with existing user-configured provider, rate limits, and reporting UI).

### 4.5 Tier 2 Widget JS Bridge Contract

Widgets communicate with Kotlin strictly via `WebViewCompat.addWebMessageListener` (exposed as a global object such as `window.dsrModBridge`), **never** via `@JavascriptInterface` / `addJavascriptInterface`.

**Message envelope (JSON string):**
* Request (JS -> Kotlin):
  ```json
  { "requestId": "req-1", "method": "getCurrentLine", "params": {} }
  ```
* Response (Kotlin -> JS):
  ```json
  { "requestId": "req-1", "ok": true, "data": { "text": "...", "translation": "...", "startMs": 12000, "endMs": 15400 } }
  ```
  or on error / missing permission:
  ```json
  { "requestId": "req-1", "ok": false, "error": "PERMISSION_DENIED" }
  ```

**Allowed v1 bridge methods:**

| Method | Required Permission | Behavior |
| :--- | :--- | :--- |
| `getContext` | *(none)* | Returns active video title, current playback position (`positionMs`), duration, spoken/target language codes, and mod metadata. |
| `getCurrentLine` | `read_subtitles` | Returns the active subtitle cue (`text`, `translation`, `startMs`, `endMs`) or `null`. |
| `getTranscript` | `read_subtitles` | Returns up to `limit` (clamped `1..200`) cues around the current playback position. |
| `seekTo` | `control_playback` | Seeks the active player to `positionMs` (clamped `0..durationMs`). |
| `setPlaying` | `control_playback` | Plays or pauses the active player (`playing: Boolean`). |
| `askAi` | `ask_ai` | Sends a bounded text prompt (`<= 1,500` chars) through Kotlin's existing `AiChatClient` / assistant pipeline with a cooldown (e.g., max 1 in-flight request, rate-limited). Returns plain text only; API keys stay inside Kotlin. |

---

## 5. Security & Sandboxing Requirements (Non-Negotiable)

### 5.1 Flavor Isolation (`github` vs `play`)

* Put all mod implementation code (importer, store, theme validator, UI, sandboxed WebView runner) in `app/src/github/java/com/kienhoang/dualsubreplay/...` and GitHub-only strings in `app/src/github/res/...` (if needed).
* Put minimal interface/model seams in `app/src/main/java/com/kienhoang/dualsubreplay/mods/` (or keep Play stubs in `app/src/play/java/com/kienhoang/dualsubreplay/mods/`).
* In `app/src/play`, `ExploreModsFeature.isSupported` returns `false` and all entrypoints are compile-time no-ops so `tools/check_play_bundle.py` and `tools/check_play_manifest.py` stay 100% green.

### 5.2 Zip Extraction Hardening (`ModArchiveImporter`)

Before moving a mod into active storage, extract into a temporary staging directory and verify:
1. **Zip Slip protection:** Resolve every entry's canonical path and verify it strictly starts with `stagingDir.canonicalPath + File.separator`. Reject entries containing `..`, backslashes, leading `/`, or symlinks.
2. **Resource caps:**
   * Max archive entries: **50 files**
   * Max total uncompressed size: **5 MB**
   * Max single file size: **2 MB**
   * Streaming byte counter while inflating (do **not** trust `ZipEntry.size` alone — protects against zip bombs).
3. **File extension allowlist:** Only allow `.json`, `.html`, `.css`, `.js`, `.svg`, `.png`, `.webp`, `.txt`, `.woff2`. Immediately abort and delete staging dir on any other extension (especially `.dex`, `.jar`, `.so`, `.apk`, `.class`).
4. **Atomic install:** Only after `manifest.json` and any declared `theme.json` / `actions.json` pass schema validation, atomically replace `noBackupFilesDir/explore/mods/<mod-id>/`.

### 5.3 Sandboxed WebView Hardening (`ModWidgetSheet`)

1. **Dedicated WebView instance:** Never reuse the `Explore` web browser or YouTube WebView.
2. **Synthetic origin via `WebViewAssetLoader`:**
   * Map the mod's `widget/` directory to a synthetic origin such as `https://mod.dsr.local/<mod-id>/` using a custom `WebViewAssetLoader.PathHandler` that validates path boundaries inside `<mod-id>/widget/`.
   * Never load via `file://` or `content://`.
3. **Zero external network access:**
   * In `shouldInterceptRequest`, serve only paths handled by the mod's `WebViewAssetLoader`. Return an empty `403` `WebResourceResponse` for **every** other host/URL (blocks silent data exfiltration, external scripts, beacons, and tracking pixels).
   * Attach strict response headers including CSP:
     `Content-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'none'; object-src 'none'; frame-ancestors 'none'; base-uri 'none';`
4. **Strict WebView settings:**
   * `javaScriptEnabled = true`
   * `domStorageEnabled = false` (or isolated per-mod storage via bridge later; off in v1)
   * `allowFileAccess = false`
   * `allowContentAccess = false`
   * `setSupportMultipleWindows(false)`
   * `setGeolocationEnabled(false)`
   * `CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)` (do **not** toggle global `setAcceptCookie(false)` because that would break logged-in tabs in `YouTubeBrowserScreen` / `WebBrowserScreen`).
   * Block all navigation in `shouldOverrideUrlLoading` (return `true` for anything outside `https://mod.dsr.local/<mod-id>/`, explicitly rejecting `intent://`, `file://`, `content://`, `javascript:`).
5. **Origin-restricted bridge:**
   * Register `WebViewCompat.addWebMessageListener` with `allowedOriginRules = setOf("https://mod.dsr.local")`.
   * Check `isMainFrame` and verify the mod's declared `permissions` on every call.

### 5.4 Crash Safety & Recovery

* Store mods under `File(context.noBackupFilesDir, "explore/mods")` (matching `exploreStore` in `ExplorePage.kt`).
* Wrap manifest loading, theme application, action loading, and widget initialization in `runCatching`.
* If a mod throws during load or render, automatically mark it `disabled` with `lastError`, show a non-crashing error badge in the Mods list, and never block app startup.
* Provide a **Disable all mods** / **Reset** action in the Mods screen.

---

## 6. Kotlin Architecture & Repo Touchpoints

### 6.1 Proposed Package Layout

```text
app/src/main/java/com/kienhoang/dualsubreplay/mods/
├── ModModels.kt             # ModManifest, ModThemeConfig, ModActionItem, InstalledMod, ModPermission
└── ExploreModsFeature.kt    # Platform seam (object / expect-style facade resolved by github vs play source set)

app/src/github/java/com/kienhoang/dualsubreplay/mods/
├── ExploreModsFeatureImpl.kt # Actual GitHub implementation wired into ExploreModsFeature
├── ModArchiveImporter.kt     # Safe ZIP validation, Zip Slip / zip bomb guards, atomic unpack
├── ModStore.kt               # Persistence in noBackupFilesDir/explore/mods, enable/disable, auto-disable on error
├── ModThemeValidator.kt      # Hex parsing, range clamping, WCAG 2.1 contrast calculation
├── ExploreModsScreen.kt      # Compose UI: Import .dsrmod, mod list, permission badges, enable/disable, delete, Open
└── ModWidgetSheet.kt         # Sandboxed WebView modal + WebViewAssetLoader + WebMessageListener bridge

app/src/play/java/com/kienhoang/dualsubreplay/mods/
└── ExploreModsFeatureImpl.kt # No-op stub (isSupported = false, empty lists, empty composables)
```

**As built (2026-12-21):** the shared seam is `mods/ModOverrides.kt` in `main` (state flows for the mod palette, box darkness and AI questions, plus the plain-text prompt filler) and `ui/ModsTier.kt` (the tier setting). `ui/ExploreMods.kt` exists in both `github` (the Mods page, card, setting and runtime) and `play` (no-op stubs with the same names, `EXPLORE_MODS_BUILT = false`), the way other GitHub-only features are split. Mod text lives in `res/values*/strings_mods.xml` like other GitHub-only features' text; the Play bundle check covers code (DEX) and classes (R8 mapping).

### 6.2 Existing Files to Wire Into

* **`app/src/main/java/com/kienhoang/dualsubreplay/ui/ExplorePage.kt`**
  * When `ExploreModsFeature.isSupported` is `true`, render a **Mods (beta)** card alongside existing Explore cards (open local video, browse web) that opens `ExploreModsScreen`.
* **`app/src/main/java/com/kienhoang/dualsubreplay/ui/AppColorTheme.kt`, `SubtitleColors.kt`, `SubtitleBoxOpacity.kt`**
  * Read active validated `ModThemeConfig` (when enabled) and fall back cleanly to built-in values when disabled or reset.
* **`app/src/main/java/com/kienhoang/dualsubreplay/ui/AiAssistantActionChips.kt` / `AiAssistantSuggestions.kt`**
  * Merge enabled `ModActionItem` entries into the AI assistant quick-action list with a `Mod` indicator and safe template interpolation.
* **Playback / Subtitle State Bridge (e.g., `AppViewModel.kt` / `DualSubUiState.kt`)**
  * Expose a thin read/control adapter interface (`ModPlaybackBridge`) so `ModWidgetSheet` can answer `getContext`, `getCurrentLine`, `getTranscript`, `seekTo`, and `setPlaying` without coupling directly to internal player details.

---

## 7. Starter Mods & Mod Authoring Docs

Include two minimal sample mods under `docs/examples/mods/` (plus a short `docs/examples/mods/README.md` showing how to zip them into `.dsrmod` or prompt an AI to create one):

1. **`docs/examples/mods/ocean-high-contrast/` (Tier 1)**
   * `manifest.json` + `theme.json` + `actions.json`
   * Demonstrates WCAG-compliant high-contrast palette, larger subtitle sizing, and two custom AI quick-action buttons.
2. **`docs/examples/mods/line-flash-quiz/` (Tier 2)**
   * `manifest.json` + `widget/index.html` + `widget/style.css` + `widget/app.js`
   * Calls `getCurrentLine()` and `seekTo()` via `window.dsrModBridge` to blank out one word in the active subtitle line and let the learner tap to reveal and replay the line.

---

## 8. Implementation Phases & Verification Checklist

### PR Breakdown (owner 2026-12-21: separate PRs, each testable alone)

* **PR A — Seam, safe storage, tier 1 and the Mods setting:** `ModOverrides` seam, `ModArchiveImporter`, `ModStore`, `ModThemeValidator`, `actions.json` AI chips, the Mods page and Explore card, and the Mods setting with its tier choice (the setting ships here because tier 1 needs it to be reachable). Sample `ocean-high-contrast` mod.
* **PR B — Tier 2 sandboxed widget runner:** `ModWidgetSheet`, `WebViewAssetLoader` synthetic origin + CSP, `WebViewCompat.addWebMessageListener` bridge + permission checks, `ModBridgePolicyTest`, sample `line-flash-quiz` mod.
  * **As built (2026-12-21):** `mods/ModWidgetBridge.kt` (the request/answer contract of section 4.5, with a 20-messages-a-second cap, one AI request in flight and at least 10 seconds between AI requests), `mods/ModWidgetFiles.kt` (origin, CSP and path rules) and `ui/ModWidgetSheet.kt` (the sheet, the WebView set up as section 5.3 says, its own WebView profile where the phone supports profiles, and the live player adapter). A widget opens from an "Open <mod name>" chip on the AI panel's line card while a YouTube video plays; the panel closes and the widget shows in a sheet with the video above it. The Mods page's Open button runs the same widget with no video behind it. A widget's `askAi` uses the learner's AI assistant service and model, plain text, with a 45-second limit. Explore's local video player is not wired to widgets yet. Without the WebView message listener feature (an old Android System WebView) the sheet says to update WebView. A widget page that crashes closes to a message; the app goes on.
* **PR C — Tier 3:** declarative site adapters first, then host-scoped userscripts in the guest browser, with per-site consent and the denylist (Section 9).
  * **As built (2026-12-21):** both steps live in one separate browser, so nothing from a mod runs in the YouTube or web browser screens: `ui/ModPageBrowser.kt` (a full-screen page whose WebView uses its own `dsr-mod-pages` profile, set before anything loads; it refuses to open without multi-profile, document-start scripts and the message listener, so it can never fall back to the shared cookies; main-frame navigation only to allowed https hosts; no permissions, pop-ups, files or third-party cookies), `mods/ModSites.kt` (host syntax, the block list, `site-adapter.json` and CSS checks) and `mods/ModPageScripts.kt` (the `window.dsrMod` helper, the app's own adapter script fed checked JSON, and the caption/subtitles/time messages, 20 a second at most). Scripts and the message object are registered only for `https://<allowed host>` origins. Hosts stay in schema version 1: older apps already refuse `site_adapter` and `userscript` as needing a newer app. A mod's sites start unticked; the learner ticks each one right after adding it or later with **Sites**, an update keeps only the ticks for sites it still names, and "Sign out of the mod browser" deletes the profile. `videoSelector` and `articleSelector` are not read yet (a mod that uses them needs a newer app). The caption bar shows the original line only; translating it is left for later.
* **Guide for mod makers (2026-12-21):** [`MODS.md`](../../MODS.md) at the repo root lists every file, field and limit the app checks, for people and their AI agents.
* **Guide for people who use mods (owner ask 2026-12-22):** [`site/mods/`](../../site/mods/index.html) shows how to add a mod in four steps, in all 13 website languages, with two ready-made mods to download and a text to ask an AI for one. A test keeps its button names equal to the app's. Accepted when: the page works on a 360 px screen, both downloads equal their folders in `docs/examples/mods/` (`tools/build_example_mods.py`), and the Mods page links to it (**How to use mods**, shown at every level, Off included, in the app's own language through `?lang=`). The page (`release:skip`) goes online before the app link (patch), so the link never opens a missing page.
* Nothing reaches the Play build: `bundlePlay` with `tools/check_play_bundle.py` and `tools/check_play_manifest.py` stays green on every PR.

### Required Automated Checks

* **Unit tests (`./gradlew :app:testGithubDebugUnitTest`):**
  * `ModArchiveImporterTest`: rejects Zip Slip (`../evil`), rejects oversized/zip-bomb streams, rejects `.dex`/`.so`/`.apk`, rejects unknown permissions, accepts valid `.dsrmod`, preserves existing mod if re-import fails.
  * `ModThemeValidatorTest`: clamps out-of-range font sizes/opacities, rejects malformed hex, rejects or fixes low-contrast pairs (`< 4.5:1`).
  * `ModBridgePolicyTest`: denies `getCurrentLine`/`getTranscript` without `read_subtitles`, denies `seekTo` without `control_playback`, denies `askAi` without `ask_ai`, rejects unknown methods.
* **GitHub build verification:**
  * `./gradlew :app:assembleGithubDebug` succeeds cleanly.
  * Manual preview APK check: import both sample `.dsrmod` files from **Explore (beta) -> Mods (beta)**, toggle theme + reset, trigger custom AI action chip, open widget quiz, verify external network calls from widget are blocked (`403` / CSP), verify broken `.dsrmod` fails gracefully without crashing.
* **Play build isolation verification:**
  * `./gradlew :app:testPlayDebugUnitTest` passes.
  * Play bundle / manifest checks (`tools/check_play_bundle.py`, `tools/check_play_manifest.py`) confirm zero mod classes, bridge symbols, or strings leak into the Play build.

---

## 9. Tier 3 (Site Adapters & Isolated Userscripts)

Owner decision 2026-12-21: tier 3 is in scope for the GitHub build, behind the **Page scripts** choice (Section 3.1). Injecting untrusted JavaScript into live web pages carries a much higher security surface, so build it in this two-step order and never open raw JS injection on authenticated tabs:

### Step 3A — Declarative Site Adapters first (`site-adapter.json`, no user JS)

Most community requests for web-page mods are *"make subtitles or bilingual reading work on site X."* That can be solved safely with a **data-only JSON adapter** consumed by our own static, audited `WebBrowserScripts.kt` / `StudyWebScripts.kt`:
* `hosts`: explicit domain allowlist (e.g., `["example-video-site.org"]`, never wildcards like `*` and never auth-sensitive Google/YouTube domains).
* `videoSelector` / `captionContainerSelector` / `articleSelector`: CSS selectors validated before use.
* `subtitleUrlPatterns`: regex/path patterns for `.vtt` / `.srt` / `.ttml` track interception.
* `customCss`: optional sanitized CSS subset (layout/hiding clutter only; no `url(...)` external loads).

### Step 3B — Host-Scoped Userscripts in an Isolated Guest WebView (optional, GitHub-only)

Userscripts must meet every one of these requirements before they run:
1. **Isolated WebView profile (never shared cookies):** Run only inside a separate AndroidX WebView `Profile` (`WebViewCompat.setProfile`) with its own ephemeral/guest cookie jar—completely isolated from `YouTubeBrowserScreen` and logged-in `WebBrowserScreen` sessions.
2. **Hard denylist of authenticated / sensitive domains:** Always block injection on `google.com`, `accounts.google.com`, `youtube.com`, `m.youtube.com`, banking/auth origins, and `localhost`.
3. **Explicit per-domain user consent:** Declare `"hosts": ["example.com"]` in `manifest.json`, show a high-visibility warning + domain list during import, and require explicit opt-in per mod and per host.
4. **No privileged native bridge:** Userscripts get only a narrow, one-way subtitle/caption submission channel (posting parsed cues to DualSub Replay's player)—no `askAi`, no settings writes, and no `addJavascriptInterface`.

### What PR A does to stay ready
* Keep `manifest.json` versioned (`schemaVersion: 1`) and parsed through a versioned reader so `schemaVersion: 2` can introduce `site_adapter` / `userscript` capabilities and `hosts` fields without breaking existing mods.
* Keep `ModStore` keyed by `modId` with a flexible metadata/permissions record so per-host grants can be attached cleanly later.
* Fail closed on unrecognized `capabilities` or `permissions` in v1 with a friendly *"requires a newer app version"* message instead of silently ignoring them.
