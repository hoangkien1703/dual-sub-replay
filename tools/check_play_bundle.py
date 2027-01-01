#!/usr/bin/env python3
"""
Checks the compiled Google Play App Bundle's DEX string pools (and optional R8 mapping) to ensure
GitHub-only features forbidden by Google Play policy are not compiled into the Play bundle
(docs/specs/2026-12-06-play-strip-forbidden-code.md).

Usage:
  check_play_bundle.py app/build/outputs/bundle/play/app-play.aab \
    --mapping app/build/outputs/mapping/play/mapping.txt
"""

import argparse
from pathlib import Path
import struct
import sys
import zipfile


# Substrings that must never appear in the Google Play bundle's DEX string tables.
FORBIDDEN_DEX_MARKERS = (
    ("github.com/sponsors/", "GitHub Sponsors"),
    # Self-updating & APK installation (ML Kit's Play Services client reads PackageInstaller.getAllSessions,
    # so check the session-creation/writing classes that only an installer uses).
    ("Landroid/content/pm/PackageInstaller$Session;", "self-updater (PackageInstaller.Session)"),
    ("Landroid/content/pm/PackageInstaller$SessionParams;", "self-updater (PackageInstaller.SessionParams)"),
    ("REQUEST_INSTALL_PACKAGES", "self-updater (install packages permission)"),
    ("AppUpdateReceiver", "self-updater (AppUpdateReceiver)"),
    ("DualSub-Replay.apk", "self-updater (GitHub APK asset)"),
    ("update-info.json", "self-updater (GitHub update-info endpoint)"),
    ("api.github.com/repos/hoangkien1703/dual-sub-replay/releases", "self-updater (GitHub releases API)"),
    ("DSRPATCH", "self-updater (APK delta patch magic)"),
    ("app-update", "self-updater (APK download folder)"),
    ("update.apk", "self-updater (downloaded APK name)"),
    ("fetch(url.toString(), options)", "caption URL retry from page script"),
    ("__dualSubLineAudio", "flashcard video audio recorder"),
    # Ad & sponsor skipping
    ("__dualSubAdSkip", "ad/sponsor skipping (page script)"),
    ("ytp-ad-skip-button", "ad skipping (YouTube Skip selector)"),
    ("sponsor.ajay.app", "sponsor skipping (SponsorBlock host)"),
    ("api/skipSegments", "sponsor skipping (SponsorBlock API)"),
    # Screen-off playback & media foreground service
    ("__dualSubAlwaysVisible", "screen-off playback (visibility override script)"),
    ("webkitVisibilityState", "screen-off playback (visibility spoofing)"),
    ("WebVideoPlaybackService", "screen-off playback (media foreground service)"),
    ("FOREGROUND_SERVICE_MEDIA_PLAYBACK", "screen-off playback (foreground service type)"),
    # Bilibili beta
    ("api.bilibili.com", "Bilibili beta (China API)"),
    ("api.bilibili.tv", "Bilibili beta (International API)"),
    ("__dualSubBiliHide", "Bilibili beta (page overlay script)"),
    # Live AI captions from a live stream's sound
    ("BidiGenerateContent", "live AI captions (Gemini live transcription socket)"),
    ("inputAudioTranscription", "live AI captions (Gemini live transcription setup)"),
    ("__dualSubLiveAudio", "live AI captions (low-latency page audio tap)"),
    ("a few seconds of a live stream's sound", "live AI captions (Gemini prompt)"),
    # YouTube's private endpoints and proof-of-origin token (docs/specs/2026-12-17-play-page-captions-only.md):
    # the Play build reads only the captions YouTube's own player loads.
    ("youtubei/v1/player", "YouTube private endpoint (app caption download via the Innertube player)"),
    ("INNERTUBE_API_KEY", "YouTube private endpoint (watch-page Innertube key)"),
    ("youtubei/v1/search", "YouTube private endpoint (Innertube search)"),
    ("__dualSubPageTokenV1", "YouTube token minting (page token script)"),
    ("youtubei/v1/att/get", "YouTube token minting (BotGuard challenge)"),
    ("/api/jnn/v1/GenerateIT", "YouTube token minting (integrity token)"),
    ("indexOf('/js/th/')", "YouTube token minting (BotGuard interpreter)"),
    ("O43z0dpjhgX20SCx4KAo", "YouTube token minting (BotGuard request key)"),
    ("youtubei/v1/get_panel", "YouTube private endpoint (transcript request)"),
    ("PAmodern_transcript_view", "YouTube private endpoint (transcript request)"),
    ("__dualSubTranscriptRequestV1", "YouTube private endpoint (transcript request script)"),
    ("searchParams.set('pot'", "YouTube token minting (proof-of-origin parameter)"),
    # Explore Mods (beta): mod files stay in the GitHub build (docs/specs/2026-12-20-explore-mods-beta.md)
    ("explore/mods", "Explore Mods beta (mod folder)"),
    ("mod.dsr.local", "Explore Mods beta (widget origin)"),
    ("dsrModBridge", "Explore Mods beta (widget bridge)"),
    ("dsrModPage", "Explore Mods beta (mod browser message object)"),
    ("dsr-mod-pages", "Explore Mods beta (mod browser profile)"),
    # Explore's website browser stays in the GitHub build (docs/specs/2026-12-31-explore-shelves-in-play-build.md);
    # Explore's YouTube video shelves are in both.
    ("DualSubWebBridge", "Explore website browser (page message object)"),
    ("__dsrWebVideoHookInstalled", "Explore website browser (video subtitle script)"),
    ("__dsrBilingual", "Explore website browser (page translation script)"),
)

# Fully-qualified source class names (or exact prefixes before '$') that must not appear in the
# Play build's R8 mapping. Catching these guards against obfuscated GitHub-only classes re-entering.
FORBIDDEN_MAPPING_CLASSES = (
    "com.kienhoang.dualsubreplay.playback.WebVideoPlaybackService",
    "com.kienhoang.dualsubreplay.playback.VideoArtwork",
    "com.kienhoang.dualsubreplay.update.AppUpdateReceiver",
    "com.kienhoang.dualsubreplay.data.SponsorSegmentSource",
    "com.kienhoang.dualsubreplay.data.BilibiliCaptionProvider",
    "com.kienhoang.dualsubreplay.data.SiteCaptionProvider",
    "com.kienhoang.dualsubreplay.data.UpdatePatchesKt",
    "com.kienhoang.dualsubreplay.data.UpdateDownloadsKt",
    "com.kienhoang.dualsubreplay.data.GitHubReleaseUpdatesKt",
    "com.kienhoang.dualsubreplay.ui.AdSkipSettingsUiKt",
    "com.kienhoang.dualsubreplay.ui.SupportSponsorDialogKt",
    "com.kienhoang.dualsubreplay.ui.BilibiliWebScriptsKt",
    "com.kienhoang.dualsubreplay.assistant.AiLiveAudioCaptioner",
    "com.kienhoang.dualsubreplay.assistant.AiLiveTranscriber",
    "com.kienhoang.dualsubreplay.assistant.AiLiveTranscriberKt",
    "com.kienhoang.dualsubreplay.data.LiveAudioChunksKt",
    "com.kienhoang.dualsubreplay.data.LiveTranscriptLinesKt",
    "com.kienhoang.dualsubreplay.data.LiveTranscriptAssembler",
    "com.kienhoang.dualsubreplay.data.YouTubeCaptionProvider",
    "com.kienhoang.dualsubreplay.data.YouTubePlayerClient",
    "com.kienhoang.dualsubreplay.data.CaptionLookupTimeoutException",
    "com.kienhoang.dualsubreplay.mods.ModArchiveImporter",
    "com.kienhoang.dualsubreplay.mods.ModStore",
    "com.kienhoang.dualsubreplay.mods.ModManifestKt",
    "com.kienhoang.dualsubreplay.mods.ModThemeValidatorKt",
    "com.kienhoang.dualsubreplay.mods.ModActionsKt",
    "com.kienhoang.dualsubreplay.mods.ModLookKt",
    "com.kienhoang.dualsubreplay.mods.ModsRuntimeKt",
    "com.kienhoang.dualsubreplay.mods.ModWidgetBridge",
    "com.kienhoang.dualsubreplay.mods.ModWidgetFilesKt",
    "com.kienhoang.dualsubreplay.ui.ModWidgetSheetKt",
    "com.kienhoang.dualsubreplay.mods.ModSitesKt",
    "com.kienhoang.dualsubreplay.mods.ModPageScriptsKt",
    "com.kienhoang.dualsubreplay.ui.ModPageBrowserKt",
    "com.kienhoang.dualsubreplay.ui.WebBrowserSession",
    "com.kienhoang.dualsubreplay.ui.WebBrowserSessionKt",
    "com.kienhoang.dualsubreplay.ui.WebBrowserScriptsKt",
    "com.kienhoang.dualsubreplay.ui.WebSubtitleTracks",
    "com.kienhoang.dualsubreplay.ui.WebSubtitleTracksKt",
    "com.kienhoang.dualsubreplay.ui.WebHeardLines",
    "com.kienhoang.dualsubreplay.ui.WebHeardLinesKt",
    "com.kienhoang.dualsubreplay.ui.WebLineListKt",
    "com.kienhoang.dualsubreplay.ui.WebPageMenuKt",
    "com.kienhoang.dualsubreplay.ui.WebPanelLook",
)


# Native libraries that stay in the GitHub build (docs/specs/2027-01-01-play-without-mozilla-engine.md).
FORBIDDEN_NATIVE_LIBRARIES = (("libdualsub_bergamot.so", "Mozilla offline translation engine"),)


def _read_uleb128(data: bytes, pos: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        if pos >= len(data):
            raise ValueError("Truncated ULEB128 in DEX string table")
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if not (byte & 0x80):
            return result, pos
        shift += 7
        if shift > 35:
            raise ValueError("Malformed ULEB128 in DEX string table")


def dex_strings(data: bytes) -> list[str]:
    """Extracts every string from a DEX file's string_ids table."""
    if len(data) < 64 or not data.startswith(b"dex\n"):
        raise ValueError("Not a valid DEX file")
    string_count, string_ids_off = struct.unpack_from("<II", data, 56)
    if string_ids_off + string_count * 4 > len(data):
        raise ValueError("DEX string_ids table exceeds file length")
    strings: list[str] = []
    for index in range(string_count):
        string_data_off = struct.unpack_from("<I", data, string_ids_off + index * 4)[0]
        _, text_start = _read_uleb128(data, string_data_off)
        text_end = data.index(b"\x00", text_start)
        strings.append(data[text_start:text_end].decode("utf-8", errors="replace"))
    return strings


def dex_problems(strings: list[str], source_name: str = "classes.dex") -> list[str]:
    found: list[str] = []
    for needle, label in FORBIDDEN_DEX_MARKERS:
        if any(needle in item for item in strings):
            found.append(f"{source_name}: forbidden {label} ({needle})")
    return found


def mapping_problems(mapping_text: str) -> list[str]:
    present: set[str] = set()
    for line in mapping_text.splitlines():
        if not line or line.startswith((" ", "\t", "#")):
            continue
        source_class = line.split(" -> ", 1)[0].strip()
        for forbidden in FORBIDDEN_MAPPING_CLASSES:
            if source_class == forbidden or source_class.startswith(forbidden + "$"):
                present.add(forbidden)
    return [f"mapping.txt: forbidden class {name}" for name in sorted(present)]


def native_problems(names: list[str]) -> list[str]:
    return [
        f"{name}: forbidden {label}"
        for name in sorted(names)
        for library, label in FORBIDDEN_NATIVE_LIBRARIES
        if name.rsplit("/", 1)[-1] == library
    ]


def bundle_problems(archive_path: Path, mapping_path: Path | None = None) -> tuple[list[str], int, int]:
    found: list[str] = []
    dex_count = 0
    string_count = 0
    with zipfile.ZipFile(archive_path, "r") as archive:
        found.extend(native_problems(archive.namelist()))
        dex_entries = sorted(
            name
            for name in archive.namelist()
            if name.endswith(".dex") and (name.startswith("base/dex/") or "/" not in name)
        )
        if not dex_entries:
            return [*found, f"{archive_path.name}: no DEX files found"], 0, 0
        for entry in dex_entries:
            dex_count += 1
            strings = dex_strings(archive.read(entry))
            string_count += len(strings)
            found.extend(dex_problems(strings, entry))
    if mapping_path is not None:
        found.extend(mapping_problems(mapping_path.read_text(encoding="utf-8")))
    return found, dex_count, string_count


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.strip().splitlines()[0])
    parser.add_argument("bundle", type=Path, help="Path to the Play .aab (or .apk) to inspect")
    parser.add_argument("--mapping", type=Path, default=None, help="Optional R8 mapping.txt to check")
    args = parser.parse_args()
    found, dex_count, string_count = bundle_problems(args.bundle, args.mapping)
    if found:
        print("The Google Play bundle must not contain:", *found, sep="\n- ")
        return 1
    checked_mapping = f" and {args.mapping.name}" if args.mapping else ""
    print(
        f"Play bundle DEX OK: {dex_count} DEX file(s), {string_count:,} string(s){checked_mapping}; "
        f"no self-updater, ad/sponsor skipping, screen-off service, Bilibili beta, live AI captions, "
        f"YouTube token, private YouTube endpoint, Explore Mods or website browser code."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
