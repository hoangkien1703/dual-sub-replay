"""README video from Kien's screen recording, framed in Deep Ocean.

Usage: python3 readme_video_rec.py <recording.mp4> <recording2.mp4> <work_dir>
Extracts the chosen clips, composites each frame into a phone on the Deep Ocean
background with a heading, adds intro and outro cards, writes <work_dir>/f/NNNNN.png.
"""
import os
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

REC, REC2, WORK = sys.argv[1], sys.argv[2], sys.argv[3]
W, H, FPS = 720, 1280, 30
BG = (3, 10, 17)
TEXT = (234, 243, 248)
MUTED = (147, 171, 189)
ACCENT = (19, 198, 215)
FONT = "/usr/share/fonts/opentype/inter/"
f_eye = ImageFont.truetype(FONT + "Inter-SemiBold.otf", 26)
f_head = ImageFont.truetype(FONT + "Inter-ExtraBold.otf", 50)
f_title = ImageFont.truetype(FONT + "Inter-ExtraBold.otf", 74)
f_small = ImageFont.truetype(FONT + "Inter-SemiBold.otf", 30)

# (start s, end s, speed, eyebrow, headline, source)
CLIPS = [
    (68.0, 74.5, 1.0, "ENGLISH → CHINESE", "Two lines, word by word", 1),
    (62.0, 67.0, 1.0, "REPLAY", "Tap a line to hear it again", 1),
    (77.0, 83.0, 1.0, "WORD CARD", "Tap a word for its meaning", 1),
    (87.0, 101.0, 2.0, "WRITING", "Learn to write each character", 1),
    (1.5, 8.5, 1.25, "ENGLISH → VIETNAMESE", "Save words to practice later", 2),
]
INTRO, OUTRO, FADE = 2.2, 2.6, 0.4
PHONE_W, RADIUS, BORDER, PHONE_TOP = 470, 40, 9, 228


def ease(t):
    t = max(0.0, min(1.0, t))
    return 1 - (1 - t) ** 3


def mix(c, a):
    return tuple(int(BG[i] + (c[i] - BG[i]) * a) for i in range(3))


def background():
    img = Image.new("RGB", (W, H), BG)
    glow = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(glow)
    d.ellipse((W * 0.25, -H * 0.25, W * 1.45, H * 0.35), fill=(11, 58, 106))
    d.ellipse((-W * 0.6, H * 0.6, W * 0.7, H * 1.3), fill=(6, 50, 74))
    glow = glow.filter(ImageFilter.GaussianBlur(160))
    return Image.blend(img, glow, 0.85)


BGIMG = background()


def centered(d, y, text, font, fill):
    w = d.textlength(text, font=font)
    d.text(((W - w) / 2, y), text, font=font, fill=fill)


def extract():
    """Dump each clip's frames at FPS (speed applied), scaled to the phone width."""
    out = []
    for i, (a, b, sp, _e, _h, src) in enumerate(CLIPS):
        d = os.path.join(WORK, f"c{i}")
        os.makedirs(d, exist_ok=True)
        if not os.listdir(d):
            subprocess.run([
                "ffmpeg", "-v", "error", "-y", "-ss", str(a), "-to", str(b), "-i", REC if src == 1 else REC2, "-an",
                "-vf", f"setpts=PTS/{sp},fps={FPS},scale={PHONE_W}:-2:flags=lanczos",
                os.path.join(d, "%05d.png")], check=True)
        out.append(sorted(os.path.join(d, x) for x in os.listdir(d)))
    return out


def phone_frame(shot):
    s = Image.open(shot).convert("RGB")
    fr = Image.new("RGBA", (s.width + 2 * BORDER, s.height + 2 * BORDER), (0, 0, 0, 0))
    d = ImageDraw.Draw(fr)
    d.rounded_rectangle((0, 0, fr.width - 1, fr.height - 1), RADIUS + BORDER, fill=(10, 24, 34, 255), outline=(60, 120, 150, 255), width=2)
    mask = Image.new("L", s.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, s.width - 1, s.height - 1), RADIUS, fill=255)
    fr.paste(s, (BORDER, BORDER), mask)
    return fr


def clip_frame(frames, i, k):
    eye, head = CLIPS[i][3], CLIPS[i][4]
    t = k / FPS
    img = BGIMG.copy().convert("RGBA")
    fr = phone_frame(frames[min(k, len(frames) - 1)])
    rise = int(36 * (1 - ease(t / 0.6))) if i == 0 else 0
    img.alpha_composite(fr, ((W - fr.width) // 2, PHONE_TOP + rise))
    d = ImageDraw.Draw(img)
    a = ease(t / 0.5)
    ty = 62 + int(22 * (1 - a))
    centered(d, ty, eye, f_eye, mix(ACCENT, a))
    hf = f_head
    while d.textlength(head, font=hf) > W - 60:
        hf = ImageFont.truetype(FONT + "Inter-ExtraBold.otf", hf.size - 2)
    centered(d, ty + 42, head, hf, mix(TEXT, a))
    return img.convert("RGB")


def intro_frame(t):
    img = BGIMG.copy()
    d = ImageDraw.Draw(img)
    a1, a2, a3 = ease(t / 0.6), ease((t - 0.35) / 0.6), ease((t - 0.9) / 0.6)
    centered(d, 470 + int(30 * (1 - a1)), "Dual subtitles.", f_title, mix(TEXT, a1))
    centered(d, 560 + int(30 * (1 - a2)), "Tap to replay.", f_title, mix(ACCENT, a2))
    centered(d, 700 + int(20 * (1 - a3)), "DualSub Replay for YouTube", f_small, mix(MUTED, a3))
    return img


def outro_frame(t):
    img = BGIMG.copy()
    d = ImageDraw.Draw(img)
    a1, a2 = ease(t / 0.6), ease((t - 0.4) / 0.6)
    centered(d, 500 + int(30 * (1 - a1)), "DualSub Replay", f_title, mix(TEXT, a1))
    bw, bh = 420, 84
    bx, by = (W - bw) // 2, 640 + int(20 * (1 - a2))
    d.rounded_rectangle((bx, by, bx + bw, by + bh), 42, fill=mix(ACCENT, a2))
    label = "Free on Android"
    lw = d.textlength(label, font=f_small)
    d.text(((W - lw) / 2, by + 23), label, font=f_small, fill=mix((2, 16, 22), a2))
    return img


def main():
    clips = extract()
    segs = [("intro", int(INTRO * FPS))] + [(i, len(c)) for i, c in enumerate(clips)] + [("outro", int(OUTRO * FPS))]

    def render(kind, k):
        if kind == "intro":
            return intro_frame(k / FPS)
        if kind == "outro":
            return outro_frame(k / FPS)
        return clip_frame(clips[kind], kind, k)

    os.makedirs(os.path.join(WORK, "f"), exist_ok=True)
    nf = int(FADE * FPS)
    n = 0
    for si, (kind, length) in enumerate(segs):
        for k in range(length):
            img = render(kind, k)
            # fade only around the title cards; clips cut straight into each other
            nxt = segs[si + 1][0] if si + 1 < len(segs) else None
            if nxt is not None and (kind == "intro" or nxt == "outro") and k >= length - nf:
                img = Image.blend(img, render(nxt, 0), ease((k - (length - nf)) / nf))
            img.save(os.path.join(WORK, "f", f"{n:05d}.png"))
            n += 1
    print("frames", n, "seconds", n / FPS)


if __name__ == "__main__":
    main()
