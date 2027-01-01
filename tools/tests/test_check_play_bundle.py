from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import check_play_bundle


def encode_uleb128(value: int) -> bytes:
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def make_dex(strings: list[str]) -> bytes:
    """Builds a minimal DEX file with a valid header and string_ids pool."""
    header_size = 112
    string_ids_off = header_size
    data_off = string_ids_off + len(strings) * 4
    offsets = []
    blob = bytearray()
    for text in strings:
        offsets.append(data_off + len(blob))
        raw = text.encode("utf-8")
        blob.extend(encode_uleb128(len(text)))
        blob.extend(raw)
        blob.append(0)
    header = bytearray(header_size)
    header[0:8] = b"dex\n035\x00"
    struct.pack_into("<II", header, 56, len(strings), string_ids_off)
    id_table = b"".join(struct.pack("<I", off) for off in offsets)
    return bytes(header) + id_table + bytes(blob)


def make_aab(path: Path, dex_map: dict[str, list[str]]) -> Path:
    with zipfile.ZipFile(path, "w") as archive:
        for name, strings in dex_map.items():
            archive.writestr(name, make_dex(strings))
    return path


class PlayBundleTests(unittest.TestCase):
    def test_clean_play_bundle_passes(self):
        with tempfile.TemporaryDirectory() as tmp:
            bundle = make_aab(
                Path(tmp) / "app-play.aab",
                {
                    "base/dex/classes.dex": [
                        "Lcom/kienhoang/dualsubreplay/MainActivity;",
                        "https://m.youtube.com/",
                        # ML Kit's Google Play Services check reads getAllSessions only, never Session/SessionParams.
                        "Landroid/content/pm/PackageInstaller;",
                        "Landroid/content/pm/PackageInstaller$SessionInfo;",
                    ]
                },
            )
            mapping = Path(tmp) / "mapping.txt"
            mapping.write_text(
                "com.kienhoang.dualsubreplay.MainActivity -> a.a:\n"
                "com.kienhoang.dualsubreplay.update.AppUpdater -> a.b:\n",
                encoding="utf-8",
            )
            problems, dex_count, string_count = check_play_bundle.bundle_problems(bundle, mapping)
            self.assertEqual([], problems)
            self.assertEqual(1, dex_count)
            self.assertEqual(4, string_count)

    def test_every_forbidden_category_is_caught_in_dex(self):
        samples = [
            "Landroid/content/pm/PackageInstaller$Session;",
            "Landroid/content/pm/PackageInstaller$SessionParams;",
            "https://github.com/hoangkien1703/dual-sub-replay/releases/latest/download/update-info.json",
            "https://github.com/sponsors/hoangkien1703",
            "DSRPATCH",
            "return fetch(url.toString(), options)",
            "window.__dualSubLineAudio = recorder;",
            "if (window.__dualSubAdSkip) return true;",
            ".ytp-ad-skip-button",
            "sponsor.ajay.app",
            "window.__dualSubAlwaysVisible = true;",
            "Lcom/kienhoang/dualsubreplay/playback/WebVideoPlaybackService;",
            "https://api.bilibili.com/x/player/wbi/v2?",
            "window.__dualSubBiliHide = true;",
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent",
            "window.__dualSubLiveAudio = tap;",
            "This audio is a few seconds of a live stream's sound. Write subtitles",
            "https://www.youtube.com/youtubei/v1/player?key=",
            "\\\"INNERTUBE_API_KEY\\\":\\\"([^\\\"]+)\\\"",
            "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            "const key = '__dualSubPageTokenV1';",
            "return fetch('/youtubei/v1/att/get?prettyPrint=false', {",
            "return fetch('/api/jnn/v1/GenerateIT', {",
            "url.hostname === 'www.google.com' && url.pathname.indexOf('/js/th/') === 0",
            "O43z0dpjhgX20SCx4KAo",
            "url.searchParams.set('pot', token);",
            "return fetch('/youtubei/v1/get_panel?prettyPrint=false', {",
            "return send({ panelId: 'PAmodern_transcript_view', params: params })",
            "const key = '__dualSubTranscriptRequestV1';",
            "https://mod.dsr.local/",
            "DualSubWebBridge",
            "if (window.__dsrWebVideoHookInstalled) return;",
            "(function(){ if (window.__dsrBilingual?.stop) window.__dsrBilingual.stop(); })();",
        ]
        for sample in samples:
            with self.subTest(sample=sample):
                strings = check_play_bundle.dex_strings(make_dex([sample]))
                found = check_play_bundle.dex_problems(strings, "base/dex/classes.dex")
                self.assertTrue(found, f"Expected failure for {sample}")

    def test_forbidden_classes_in_r8_mapping_fail(self):
        mapping = (
            "com.kienhoang.dualsubreplay.data.SponsorSegmentSource$1 -> x.a:\n"
            "    void run() -> run\n"
            "com.kienhoang.dualsubreplay.update.AppUpdateReceiver -> x.b:\n"
            "com.kienhoang.dualsubreplay.data.BilibiliCaptionProvider -> x.c:\n"
            "com.kienhoang.dualsubreplay.assistant.AiLiveTranscriber$open$1 -> x.d:\n"
            "com.kienhoang.dualsubreplay.ui.LiveAudioCaptionReaderKt -> x.e:\n"
            "com.kienhoang.dualsubreplay.data.YouTubeCaptionProvider$fetch$1 -> x.f:\n"
            "com.kienhoang.dualsubreplay.data.YouTubePlayerClient -> x.g:\n"
            "com.kienhoang.dualsubreplay.ui.WebBrowserSession$translate$1 -> x.h:\n"
            "com.kienhoang.dualsubreplay.ui.WebPageMenuKt -> x.i:\n"
        )
        found = check_play_bundle.mapping_problems(mapping)
        self.assertEqual(8, len(found), found)

    def test_explores_youtube_shelves_are_allowed(self):
        # Owner 2026-12-31: the Play build has Explore's YouTube videos, and an empty stub where the browser would be.
        strings = check_play_bundle.dex_strings(
            make_dex(["https://raw.githubusercontent.com/hoangkien1703/dual-sub-replay/main/remote-config/explore/explore-videos.json"])
        )
        self.assertEqual([], check_play_bundle.dex_problems(strings))
        mapping = (
            "com.kienhoang.dualsubreplay.data.ExploreVideo -> x.a:\n"
            "com.kienhoang.dualsubreplay.update.ExploreVideoList -> x.b:\n"
            "com.kienhoang.dualsubreplay.ui.ExploreVideoShelvesKt -> x.c:\n"
            "com.kienhoang.dualsubreplay.ui.WebBrowserScreenKt -> x.d:\n"
        )
        self.assertEqual([], check_play_bundle.mapping_problems(mapping))

    def test_page_captions_the_play_build_keeps_pass(self):
        # The Play build still reads the captions YouTube's own player loads, and opens YouTube's results page.
        kept = [
            "url.pathname !== '/youtubei/v1/get_transcript') return null;",
            "if (token && state.addToken) state.addToken(url, token);",
            "state.askTranscript = function() { return false; };",
            "https://m.youtube.com/results?search_query=",
            "/api/timedtext",
            "ytInitialPlayerResponse",
        ]
        strings = check_play_bundle.dex_strings(make_dex(kept))
        self.assertEqual([], check_play_bundle.dex_problems(strings, "base/dex/classes.dex"))

    def test_mozilla_translation_engine_is_caught(self):
        names = ["base/lib/arm64-v8a/libtranslate_jni.so", "base/lib/arm64-v8a/libdualsub_bergamot.so"]
        problems = check_play_bundle.native_problems(names)
        self.assertEqual(1, len(problems))
        self.assertIn("libdualsub_bergamot.so", problems[0])
        self.assertEqual([], check_play_bundle.native_problems(names[:1]))

    def test_empty_archive_without_dex_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            bundle = Path(tmp) / "empty.aab"
            with zipfile.ZipFile(bundle, "w") as archive:
                archive.writestr("BundleConfig.pb", b"")
            problems, dex_count, _ = check_play_bundle.bundle_problems(bundle)
            self.assertEqual(0, dex_count)
            self.assertEqual(1, len(problems))
            self.assertIn("no DEX files found", problems[0])


if __name__ == "__main__":
    unittest.main()
