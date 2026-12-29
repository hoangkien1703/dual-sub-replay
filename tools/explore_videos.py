#!/usr/bin/env python3
"""
Checks the videos shown in Explore and measures how fast and how hard a video is
(docs/specs/2026-12-24-explore-video-shelves.md, GitHub build only).

The list is remote-config/explore/explore-videos.json. Phones read it from `main`, so a video is added, fixed or taken out
with a normal PR and no new APK. The rules below mirror src/github/.../data/ExploreVideos.kt.

    check [FILE]                  prints every rule the list breaks; exits 1 if there is one
    measure LANGUAGE TRANSCRIPT   prints the pace (and, for English, the word level) of one video
    links [FILE]                  prints each video's address, to open and check by hand

TRANSCRIPT is the text you copy from "Show transcript" under the video on YouTube: a time, then the words said there.

Where a level comes from:
- "maker": the channel says it (its A1..C2 playlist, "HSK 3" or "for beginners" in the title). We copy it.
- "measured": nobody says it, so `measure` works it out. English only, because it needs a word list with levels.
  Never below B1: these videos are made for native speakers, and the CEFR expects those from B1 on.
Pace is always measured, never guessed.
"published" is the year and month YouTube shows under the video, or only the year; "Newest first" sorts by it.
"""

import argparse
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LIST = ROOT / "remote-config/explore/explore-videos.json"
LEARNER_DATA = ROOT / "app/src/main/learner-data"
MAX_BYTES = 256 * 1024
MAX_VIDEOS = 1000
MAX_TITLE = 120
MAX_CHANNEL = 60

LANGUAGES = ("en", "ja", "de", "fr", "es", "zh", "ko", "ru")
CEFR = ("A1", "A2", "B1", "B2", "C1", "C2")
# A level is one step of a scale learners know, two neighbouring steps ("A2-B1"), or the maker's own word when they
# gave no step. We never turn one scale into another, since nobody agrees how HSK or JLPT match the CEFR.
SCALES = (CEFR, ("N5", "N4", "N3", "N2", "N1"), ("HSK1", "HSK2", "HSK3", "HSK4", "HSK5", "HSK6"))
SCALE_LANGUAGES = {"N": "ja", "H": "zh"}
BANDS = ("beginner", "intermediate", "advanced")
LEVELS = BANDS + tuple(
    level for scale in SCALES for level in scale + tuple(f"{low}-{high}" for low, high in zip(scale, scale[1:]))
)
PACES = ("slow", "normal", "fast")
TOPICS = ("life", "food_travel", "science", "work", "society", "culture", "stories")
LEVEL_SOURCES = ("maker", "measured")
VIDEO_ID = re.compile(r"[A-Za-z0-9_-]{11}")
PUBLISHED = re.compile(r"20[0-9]{2}(-(0[1-9]|1[0-2]))?")
FIELDS = {"id", "language", "level", "level_from", "pace", "seconds", "published", "topic", "title", "channel"}

# Slow below the first number, fast from the second one, in words a minute while somebody speaks. Languages written
# without spaces count characters (Japanese, Chinese) or syllable blocks (Korean). English: lectures and radio run at
# about 125 to 170 words a minute and conversation faster (Tauroza & Allison 1990). The other rows are set the same
# way and checked on this list's own easiest and hardest videos. Russian: what makers call "slow Russian" runs up to
# about 105 words a minute, and a talk its makers call "fast" (iPCCcBAVpC8, not in the list) at 151.
PACE_LIMITS = {
    "en": (120, 170),
    "de": (110, 155),
    "fr": (125, 175),
    "es": (120, 170),
    "ru": (110, 150),
    "ja": (230, 340),
    "zh": (170, 250),
    "ko": (200, 300),
}
# Quiet stretches longer than this after a caption line starts are not speech, so music and pictures don't slow a video.
LONGEST_LINE_SECONDS = 12
# Share of the words said that must be within a level before we call the video that level. People follow spoken
# stories well when they know 90 to 95% of the words (van Zeeland & Schmitt 2013), and at 90% the result agrees best
# with the levels BBC Learning English and Easy English give their own videos.
WORD_COVERAGE = 0.90
FEWEST_WORDS = 150

CLOCK = re.compile(r"^(?:(\d+):)?(\d{1,2}):(\d{2})")
SPOKEN_CLOCK = re.compile(r"^(?:\d+ hours?,? ?)?(?:\d+ minutes?,? ?)?(?:\d+ seconds?)?")
NOTE = re.compile(r"\[[^\]]*\]|\([^)]*\)|（[^）]*）|♪")


def transcript_lines(text: str) -> list[tuple[int, str]]:
    """The (second, words) lines of a transcript copied from YouTube, whose times stand before or above the words."""
    lines: list[tuple[int, str]] = []
    for raw in text.splitlines():
        line = raw.strip()
        clock = CLOCK.match(line)
        if clock:
            hours, minutes, seconds = (int(part or 0) for part in clock.groups())
            words = SPOKEN_CLOCK.sub("", line[clock.end():].strip(), count=1).strip()
            lines.append((hours * 3600 + minutes * 60 + seconds, words))
        elif lines and line:
            spoken = SPOKEN_CLOCK.match(line)
            words = line[spoken.end():].strip() if spoken and spoken.end() else line
            second, before = lines[-1]
            lines[-1] = (second, f"{before} {words}".strip())
    return [(second, NOTE.sub(" ", words).strip()) for second, words in lines]


def spoken_units(language: str, text: str) -> int:
    """Words, or characters and syllable blocks for languages whose words have no spaces between them."""
    if language in ("ja", "zh", "ko"):
        return sum(1 for char in text if unicodedata.category(char) == "Lo" or char == "ー")
    return len(re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\d+", text))


def units_per_minute(language: str, lines: list[tuple[int, str]]) -> int:
    """How many words are said in a minute of speech; pauses with no words are left out."""
    units = 0
    seconds = 0
    for (start, words), (following, _) in zip(lines, lines[1:]):
        said = spoken_units(language, words)
        if said and following > start:
            units += said
            seconds += min(following - start, LONGEST_LINE_SECONDS)
    return round(units * 60 / seconds) if seconds else 0


def pace(language: str, per_minute: int) -> str:
    slow, fast = PACE_LIMITS[language]
    return "slow" if per_minute < slow else "fast" if per_minute >= fast else "normal"


def english_levels() -> dict[str, str]:
    """Each English word's lowest level in the word list the app uses (CEFR-J 1.5, A1 to B2)."""
    levels: dict[str, str] = {}
    for line in (LEARNER_DATA / "en-levels.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("#") or not line.strip():
            continue
        word, _, level = line.rsplit(" ", 2)
        if word not in levels or level < levels[word]:
            levels[word] = level
    return levels


def english_word_level(word: str, levels: dict[str, str]) -> str | None:
    """The level of a word or of the dictionary word it comes from; None when the list has neither."""
    word = word.lower().replace("’", "'")
    word = word.removesuffix("n't") if word.endswith("n't") else word.split("'")[0]
    found = [levels[form] for form in dictionary_forms(word) if form in levels]
    return min(found) if found else None


def dictionary_forms(word: str) -> list[str]:
    forms = [word]
    if word in IRREGULAR_FORMS:
        forms.append(IRREGULAR_FORMS[word])
    for ending, endings in (("ies", ("y",)), ("ied", ("y",)), ("es", ("", "e")), ("s", ("",)), ("ed", ("", "e")),
                            ("ing", ("", "e")), ("er", ("", "e")), ("est", ("", "e")), ("ly", ("",))):
        if word.endswith(ending) and len(word) > len(ending) + 1:
            stem = word[: -len(ending)]
            forms.extend(stem + new for new in endings)
            if len(stem) > 2 and stem[-1] == stem[-2]:
                forms.append(stem[:-1])
    return forms


# The commonest forms no ending rule reaches; the app itself reads a full list that only its build unpacks.
IRREGULAR_FORMS = {
    form: base
    for base, forms in {
        "be": "am is are was were been", "have": "has had", "do": "did done", "say": "said",
        "make": "made", "get": "got gotten", "take": "took taken", "come": "came", "see": "saw seen",
        "know": "knew known", "think": "thought", "give": "gave given", "find": "found", "tell": "told",
        "become": "became", "leave": "left", "feel": "felt", "bring": "brought", "begin": "began begun",
        "keep": "kept", "hold": "held", "write": "wrote written", "stand": "stood", "hear": "heard", "mean": "meant",
        "meet": "met", "run": "ran", "pay": "paid", "sit": "sat", "speak": "spoke spoken", "lie": "lay lain",
        "lead": "led", "grow": "grew grown", "lose": "lost", "fall": "fell fallen", "send": "sent", "build": "built",
        "understand": "understood", "draw": "drew drawn", "break": "broke broken", "spend": "spent", "rise": "rose risen",
        "drive": "drove driven", "buy": "bought", "wear": "wore worn", "choose": "chose chosen", "eat": "ate eaten",
        "drink": "drank drunk", "sleep": "slept", "fly": "flew flown", "teach": "taught", "catch": "caught",
        "sell": "sold", "win": "won", "sing": "sang sung", "swim": "swam swum", "forget": "forgot forgotten",
        "fight": "fought", "throw": "threw thrown", "show": "shown", "hide": "hid hidden", "ride": "rode ridden",
        "wake": "woke woken", "steal": "stole stolen", "shake": "shook shaken", "feed": "fed", "shoot": "shot",
        "man": "men", "woman": "women", "child": "children", "person": "people", "foot": "feet", "tooth": "teeth",
        "mouse": "mice", "life": "lives", "wife": "wives", "leaf": "leaves", "good": "better best", "bad": "worse worst",
        "I": "me my mine", "he": "him his", "she": "her hers", "we": "us our ours", "they": "them their theirs",
        "you": "your yours", "it": "its", "this": "these", "that": "those", "a": "an",
        "can": "cannot could ca", "will": "wo", "go": "went gone gonna", "want": "wanna", "okay": "ok",
    }.items()
    for form in forms.split()
}


# Sounds people make while they think, and caption words for them: not vocabulary.
FILLERS = {"uh", "um", "hmm", "mm", "ah", "oh", "er", "huh", "yeah"}


def english_level(text: str, pace_name: str) -> tuple[str, dict[str, float]] | None:
    """
    The easiest level whose words, with all easier ones, are at least 90% of the words said; C1 when even B2 is not
    enough. Never below B1, since only a maker can say a video is for beginners. Fast speech counts one step harder and
    is never below B2, because the CEFR expects a B1 listener to need slow and clear speech. Words said once that no
    list has (mostly names) are left out.
    """
    levels = english_levels()
    counts = Counter(word.lower() for word in re.findall(r"[A-Za-z]+(?:['’][A-Za-z]+)*", text))
    for filler in FILLERS:
        del counts[filler]
    if sum(counts.values()) < FEWEST_WORDS:
        return None
    by_level: Counter[str] = Counter()
    for word, times in counts.items():
        level = english_word_level(word, levels)
        if level is None and times == 1:
            continue
        by_level[level or "C1"] += times
    total = sum(by_level.values())
    coverage: dict[str, float] = {}
    running = 0
    for level in CEFR[:4]:
        running += by_level[level]
        coverage[level] = running / total
    step = next((CEFR.index(level) for level in CEFR[:4] if coverage[level] >= WORD_COVERAGE), CEFR.index("C1"))
    step = max(step, CEFR.index("B1"))
    if pace_name == "fast":
        step = min(max(step + 1, CEFR.index("B2")), CEFR.index("C1"))
    return CEFR[step], coverage


def list_problems(raw: bytes) -> list[str]:
    """Every rule the list breaks. The app skips a broken entry; here one stops the PR."""
    if len(raw) > MAX_BYTES:
        return [f"The list is larger than {MAX_BYTES} bytes"]
    try:
        root = json.loads(raw)
    except ValueError as error:
        return [f"Not JSON: {error}"]
    if not isinstance(root, dict) or root.get("schema") != 1 or not isinstance(root.get("videos"), list):
        return ["Needs \"schema\": 1 and a \"videos\" list"]
    videos = root["videos"]
    problems = []
    if len(videos) > MAX_VIDEOS:
        problems.append(f"More than {MAX_VIDEOS} videos")
    seen = set()
    for index, video in enumerate(videos):
        if not isinstance(video, dict):
            problems.append(f"Video {index + 1}: not an object")
            continue
        name = f"Video {index + 1} ({video.get('id')})"
        for field in sorted(FIELDS - video.keys()):
            problems.append(f"{name}: {field} is missing")
        for field in sorted(video.keys() - FIELDS):
            problems.append(f"{name}: {field} is not a field we use")
        if not isinstance(video.get("id"), str) or not VIDEO_ID.fullmatch(video["id"]):
            problems.append(f"{name}: id must be the 11 characters after watch?v=")
        elif video["id"] in seen:
            problems.append(f"{name}: listed twice")
        seen.add(str(video.get("id")))
        for field, allowed in (("language", LANGUAGES), ("level", LEVELS), ("level_from", LEVEL_SOURCES),
                               ("pace", PACES), ("topic", TOPICS)):
            if video.get(field) not in allowed:
                problems.append(f"{name}: {field} must be one of {', '.join(allowed)}")
        scale_language = SCALE_LANGUAGES.get(str(video.get("level"))[:1])
        if scale_language and video.get("language") != scale_language:
            problems.append(f"{name}: {video['level']} is a level for {scale_language}")
        if video.get("level_from") == "measured" and video.get("language") != "en":
            problems.append(f"{name}: only English levels can be measured; use a video whose maker gives its level")
        seconds = video.get("seconds")
        if type(seconds) is not int or not 30 <= seconds <= 4 * 3600:
            problems.append(f"{name}: seconds must be a whole number from 30 to 14400")
        published = video.get("published")
        if not isinstance(published, str) or not PUBLISHED.fullmatch(published):
            problems.append(f"{name}: published must be the year, or the year and month, such as 2024 or 2026-11")
        for field, longest in (("title", MAX_TITLE), ("channel", MAX_CHANNEL)):
            text = video.get(field)
            if not isinstance(text, str) or not text.strip() or text != text.strip() or len(text) > longest:
                problems.append(f"{name}: {field} must be 1 to {longest} characters with no space around it")
            elif any(unicodedata.category(char) in ("Cc", "Zl", "Zp") for char in text) or "://" in text:
                problems.append(f"{name}: {field} must be plain text on one line, without an address")
    return problems


def measure(language: str, text: str) -> dict:
    lines = transcript_lines(text)
    per_minute = units_per_minute(language, lines)
    result = {"per_minute": per_minute, "pace": pace(language, per_minute) if per_minute else None}
    if language == "en" and per_minute:
        level = english_level(" ".join(words for _, words in lines), result["pace"])
        if level:
            result["level"] = level[0]
            result["words_within"] = {name: round(share, 3) for name, share in level[1].items()}
    return result


def main(arguments: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("check", "links"):
        commands.add_parser(name).add_argument("file", nargs="?", type=Path, default=LIST)
    measuring = commands.add_parser("measure")
    measuring.add_argument("language", choices=LANGUAGES)
    measuring.add_argument("transcript", type=Path)
    options = parser.parse_args(arguments)
    if options.command == "measure":
        print(json.dumps(measure(options.language, options.transcript.read_text(encoding="utf-8")), indent=2))
        return 0
    raw = options.file.read_bytes()
    problems = list_problems(raw)
    if options.command == "links" and not problems:
        for video in json.loads(raw)["videos"]:
            print(f"https://www.youtube.com/watch?v={video['id']}  {video['language']} {video['level']}  {video['title']}")
        return 0
    for problem in problems:
        print(problem)
    if not problems:
        print(f"{len(json.loads(raw)['videos'])} videos, all rules kept")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
