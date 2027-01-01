# More offline translation languages (Traditional Chinese + Mozilla Firefox models)

## Status

Approved for implementation (owner, 2026-12-31: "ok do all what you recommend and create 1 PR so i can let Claude Merge it").

## Context & goals

- **Problem / trigger:** Google ML Kit supports only 59 offline languages, leaving 43 of the app's 102 translation languages unavailable in the Google Play build (which translates on-device only today) and in the GitHub build's "On this device only" mode. In particular, Azerbaijani (`az`) is one of the app's 9 interface languages and was explicitly requested by Play users.
- **Measured baseline (2026-12-30/31):**
  - Public `v1.13.6` universal ARM APK: **24.0 MB** (CI stretch limit **28 MB**, hard limit **32 MB**).
  - Offline benchmark on FLORES-200 `en→az` (cloud 4-vCPU Xeon, not a phone): legacy small models (`OPUS-MT`, `Argos`, `SMaLL-100`, `M2M100-418M`) scored **22.7–30.6 chrF++** with hallucinations and repetition loops; **Mozilla Firefox Translations v3.1 `base-memory` `en→az`** (23.0 MiB compressed, MPL 2.0) scored **43.07 chrF++ / 13.25 BLEU** at **64.9 ms/sentence** (single-threaded WASM), outperforming even the 1.29 GB `Hy-MT3-1.8B` LLM (**41.68 chrF++**, 3.63 s/sentence, 1.8 GB RAM).
  - `com.hankcs:hanlp:portable-1.8.6` (already in `learnerData` for `t2s.txt`) contains `data/dictionary/tc/s2t.txt` + `t2tw.txt` (**~417 KB** compressed, Apache 2.0).
- **Goals:**
  - Expand offline translation on **both Google Play and GitHub builds** from **59 → 66 languages** at \$0 server cost, keeping the release APK under the 28 MB stretch target:
    1. **Chinese (Traditional) `zh-TW`:** Convert ML Kit's Simplified Chinese (`zh`) output using HanLP's `s2t.txt` + `t2tw.txt` (works on 32-bit and 64-bit devices, no extra model download beyond ML Kit `zh`).
    2. **Six Mozilla Firefox Translations languages (`az` Azerbaijani, `bs` Bosnian, `eu` Basque, `ml` Malayalam, `sr` Serbian, `ug` Uyghur):** Add Mozilla's Bergamot/Marian native engine (`libdualsub_bergamot.so`, `arm64-v8a` ~3 MB compressed, 16 KB ELF page-aligned; `x86_64` in `debug` only for CI emulator tests). Language packs (~13–24 MB per direction) download **strictly on demand** from Mozilla Remote Settings with SHA-256 verification.
  - Keep PR CI and Play bundle builds fast with zero `.github/workflows/**` edits.
- **Non-goals:**
  - Covering the remaining 36 online-only languages offline (Kazakh, Uzbek, Armenian, Nepali, etc.; planned for online AI/Pro on Play).
  - 32-bit `armeabi-v7a` Bergamot builds (Marian/Ruy targets 64-bit; 32-bit devices keep ML Kit's 59 languages plus `zh-TW` = 60 offline languages cleanly without crashing).
  - Play Feature Delivery / AI Packs (avoiding dynamic-feature complexity and `FOREGROUND_SERVICE_DATA_SYNC` manifest conflicts for a ~3 MB shared engine).

## User-visible behavior & invariants

- **Behavior before / after:**
  - Play users (and GitHub users in "On this device only" mode or offline fallback) can now pick **Chinese (Traditional)** on all devices and **Azerbaijani, Bosnian, Basque, Malayalam, Serbian, Uyghur** on 64-bit devices.
  - Existing 59 ML Kit languages behave identically and never load or download Bergamot models.
  - Extra Mozilla language packs download on first use (or via *Settings → Captions & translation → Languages on this device*) and can be removed there.
  - Non-English pairs involving an extra language pivot cleanly through English (e.g., `ja → (ML Kit) → en → (Bergamot) → az`).
- **Relevant invariants (`docs/project/areas/translation.md`, `AGENTS.md`):**
  - No user-provided service key required; default GitHub engine stays Google Translate online.
  - Big in-memory data (`ChineseScriptConverter` via `BackgroundLoaded`, `BergamotTranslator` native model handles via `Releasable`) registers with `BackgroundMemory` so memory is freed when Android backgrounds the app.
  - Downloaded models live under `filesDir/translation-models/` and are excluded in `backup_rules.xml`, `data_extraction_rules.xml`, and `BackupRulesTest.kt`.
  - Play manifest and bundle checks stay green (no forbidden permissions, no foreground services, 16 KB page-aligned native library).
  - Open-source licenses (MPL 2.0 / MIT / Apache 2.0 / BSD-3-Clause) and Mozilla Remote Settings hosts are documented in `assets/licenses/translation.txt`, `THIRD_PARTY_NOTICES.md`, and `PRIVACY.md`.

## Plan

1. **Native Bergamot library:** Add audited JNI C++ bridge (`app/src/main/cpp/bergamot_jni.cpp` using raw UTF-8 `ByteArray` transfer to avoid JNI Modified-UTF-8 emoji crashes, `app/src/main/cpp/CMakeLists.txt` with `-Wl,-z,max-page-size=16384` and API 26+ weak symbol shim) and `tools/build_bergamot.sh` pinned to official `mozilla/translations` (`69455acaecbe8650cdba988dbcf7c10ca20e7c48`) and `PCRE2Project/pcre2` (`pcre2-10.44`, `6ae58beca071f13ccfed31d03b3f479ab520639b`). Compile stripped `libdualsub_bergamot.so` for `arm64-v8a` (`app/src/main/jniLibs/arm64-v8a/`) and `x86_64` (`app/src/debug/jniLibs/x86_64/` for emulator tests only).
2. **Offline Traditional Chinese (`zh-TW`):** Extract HanLP `data/dictionary/tc/s2t.txt` → `zh-s2t.txt` and `data/dictionary/tc/t2tw.txt` → `zh-t2tw.txt` in `LearnerLanguageData` (`app/build.gradle.kts`). Add `ChineseScriptConverter` (`data/ChineseScriptConverter.kt`, `BackgroundLoaded` longest-match converter) and wire `zh-TW` into `OnDeviceTranslator` and `TranslationLanguages`.
3. **Hybrid ML Kit + Bergamot on-device routing:** Add `BergamotCatalog.kt`, `BergamotModelStore.kt`, `BergamotNative.kt`, and `BergamotTranslator.kt` (`Releasable` + `BackgroundMemory`), add R8 keep rule for `BergamotNative` in `app/proguard-rules.pro`, and route `az, bs, eu, ml, sr, ug` through Bergamot (with English pivoting across ML Kit when needed) in `OnDeviceTranslator` and `LanguageDownloads`. Mark `onDevice` dynamically based on `BergamotNative.isSupported()` so 32-bit-only phones degrade cleanly to ML Kit + `zh-TW`.
4. **Backup, credits, privacy, docs, and tests:** Exclude `translation-models/` in backup XMLs and `BackupRulesTest`; update `assets/licenses/translation.txt`, `THIRD_PARTY_NOTICES.md`, `PRIVACY.md`, and `docs/project/areas/translation.md`; add unit tests for `ChineseScriptConverter`, `BergamotCatalog`, `BergamotModelStore`, `OnDeviceTranslator` routing/languages, and `TranslationLanguages`.

## Acceptance criteria

- [x] `ChineseScriptConverter` converts Simplified Chinese phrases and Taiwan regional variants to Traditional Chinese using bundled HanLP `zh-s2t.txt` + `zh-t2tw.txt`, and releases memory via `BackgroundMemory`.
- [x] `TranslationLanguages` exposes `zh-TW` as on-device everywhere and `az, bs, eu, ml, sr, ug` as on-device whenever Bergamot native is supported (66 offline languages on 64-bit, 60 on 32-bit).
- [x] `OnDeviceTranslator` routes ML Kit pairs unchanged, converts `zh-TW` on top of ML Kit `zh` (or directly from `zh`), and routes `az, bs, eu, ml, sr, ug` via Bergamot (including English pivots with ML Kit), releasing native handles on `BackgroundMemory.releaseAll()`.
- [x] `LanguageDownloads` lists, downloads, and removes the extra Bergamot languages alongside ML Kit languages, and `translation-models/` is excluded from backups.
- [x] `libdualsub_bergamot.so` (`arm64-v8a`) is 16 KB ELF page-aligned, `assembleRelease` passes `report_apk.py` (28.43 MB vs 32 MB hard limit; 426 KB over the soft 28 MB stretch note), and `bundlePlay` passes `check_play_bundle.py` and `check_play_manifest.py`.
- [ ] `formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug` passed locally; waiting on PR CI (including `device-tests` on emulator).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Native build & ELF check | `tools/build_bergamot.sh`; `readelf -l` confirms 16 KB (`0x4000`) `LOAD` alignment on `arm64-v8a` and `x86_64` | Cloud container (NDK 28.2) |
| Unit / tool tests | `./gradlew formatCheck complexityCheck testDebugUnitTest`; `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | Cloud container & PR CI |
| Lint, Release APK & Play checks | `./gradlew lintDebug assembleRelease bundlePlay`; `report_apk.py`, `check_reflection_keeps.py`, `check_play_bundle.py`, `check_play_manifest.py` | Cloud container & PR CI |
| CI / device tests | PR CI `device-tests` (`pixel2Api36DebugAndroidTest`) including `BergamotNativeLoadTest` on `x86_64` emulator | PR CI |
| Physical-device / live YouTube | Owner installs preview APK on phone, switches to "On this device only", picks Traditional Chinese and Azerbaijani, verifies download, subtitles, and word tap | Owner's phone (not run here) |

## Release intent

`release:patch` (no label — reaches the shipped APK and Play bundle).

## Results (fill after implementation)

- Implementation & deviations:
  - Built stripped `libdualsub_bergamot.so` from `mozilla/translations` (`69455acaecbe8650cdba988dbcf7c10ca20e7c48`) + `PCRE2` `10.44` (`6ae58beca071f13ccfed31d03b3f479ab520639b`) using NDK `28.2.13676358` via `tools/build_bergamot.sh`:
    - `app/src/main/jniLibs/arm64-v8a/libdualsub_bergamot.so`: 7,098,280 B raw / 2,845,745 B deflated in APK (2.72 MB gzipped), SHA-256 `dcc695cab47c3a79d5e8be72754a6f0ae855a6117a0e71994c033e3fbc58927f`, all `LOAD` segments `0x4000` (16 KB) aligned.
    - `app/src/debug/jniLibs/x86_64/libdualsub_bergamot.so` (debug/emulator tests only): 7.1 MB raw / 2.90 MB gzipped, SHA-256 `e7bc96b8ed5950b8c732390bc5806e9c02d84729890b7917038e5b37383ab882`, all `LOAD` segments `0x4000` aligned.
  - Added HanLP `zh-s2t.txt` (421,887 B compressed) + `zh-t2tw.txt` (5,100 B compressed) via `LearnerLanguageData` and `ChineseScriptConverter` (`BackgroundLoaded`) for offline `zh-TW` on all CPUs.
  - Wired hybrid ML Kit + Bergamot routing in `OnDeviceTranslator`, `BergamotTranslator` (`Releasable` via `BackgroundMemory`, evicting stale native models before loading new ones, downloading lazily without eager native RAM allocation during Wi-Fi warmup), `TranslationLanguages`, `TranslationCredit`, `DualSubApp` (hiding Google attribution on pure-Bergamot subtitle lines and word meanings), `backup_rules.xml`, `data_extraction_rules.xml`, `proguard-rules.pro`, licenses, and docs.
  - Deviation from soft stretch target: universal release APK measured **28,426,246 bytes (28.43 MB)** — passes the 32 MB hard limit (`report_apk.py: PASS`), 426 KB over the soft 28 MB stretch note because `libdualsub_bergamot.so` adds 2.85 MB and HanLP `zh-s2t`/`zh-t2tw` add 0.43 MB (Play AAB splits by ABI, so 32-bit devices download only the 0.43 MB tables).
- Validation (passed / failed / not run):
  - **Passed locally:** `tools/build_bergamot.sh` + `llvm-readelf -l` (16 KB `LOAD` alignment); `./gradlew formatCheck complexityCheck testDebugUnitTest` (0 code smells, all unit tests passed); `./gradlew lintDebug`; `./gradlew assembleRelease -PtestReleaseSigning=true assembleDebugAndroidTest`; `python3 tools/report_apk.py` (28.43 MB, PASS); `python3 tools/check_reflection_keeps.py` + `dexdump` check confirming all 4 `BergamotNative` JNI methods survived R8; `./gradlew bundlePlay` + `tools/check_play_manifest.py` + `tools/check_play_bundle.py`; `python3 -m unittest discover -s tools/tests -p 'test_*.py'` (302 OK, 8 skipped for optional `bsdiff4`).
  - **Pending / not run locally:** PR CI (`device-tests` on `x86_64` API 36 emulator including `BergamotNativeLoadTest`) and physical-device / live-YouTube verification on owner's phone.
- Review follow-up (2027-01-01):
  - Found by running the engine on a PC with the app's settings: Marian ends the whole process on a damaged or missing model file, before the JNI `catch` runs. `BergamotModelStore` now checks each file's SHA-256 once per app start before the engine opens it, downloads a damaged file again, and syncs a download to storage before renaming it.
  - A downloaded model stays in use, offline too, after Mozilla lists a newer version (`installed.json` beside the files). Before, the app dropped it and downloaded 13 to 34 MB again without asking. Removing and downloading the language gets the newer version.
  - An unreadable model list (for example a Wi-Fi sign-in page) is no longer saved for seven days.
  - For the next engine rebuild (needs the NDK): call `marian::setThrowExceptionOnAbort(true)` when the library loads, so any other engine error reaches the JNI `catch`; add `-ffile-prefix-map`, because the current library contains the build folder's path and a rebuild elsewhere gives a different SHA-256; have `tools/build_bergamot.sh` compare with the recorded SHA-256.
  - Sample subtitle lines to all six languages translate on a PC at 12 to 30 ms each, Japanese to Azerbaijani at about 67 ms. Idioms are often literal, and lines that pivot through English lose more ("she broke up" became "she fell apart").
- Google Play (2027-01-01): the Play build leaves the Mozilla engine and its six languages out and keeps Traditional
  Chinese, see [play-without-mozilla-engine](2027-01-01-play-without-mozilla-engine.md). The release library now lives in
  `app/src/github/jniLibs/arm64-v8a/`.
