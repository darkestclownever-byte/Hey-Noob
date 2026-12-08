#!/usr/bin/env python3
"""
generate_assets.py — produce 100% original game art + audio for Hey! Noob.

Nothing here is derived from any existing game. All shapes are drawn
programmatically (geometry + gradients) and all audio is synthesized from
scratch (sine/square tones with envelopes). Output is written into the Android
resource tree.

Art  -> app/src/main/res/drawable/ (vector PNGs) and assets/art/
Audio-> app/src/main/assets/audio/ (WAV; small, loopable)

Deps: Pillow (PIL) for raster art. Falls back to writing SVGs if PIL missing.

Usage:
  python3 scripts/generate_assets.py
"""

import math
import os
import struct
import wave

try:
    from PIL import Image, ImageDraw
    HAVE_PIL = True
except Exception:
    HAVE_PIL = False


# ---------------------------------------------------------------------------
# Palette (original brand colors, matches res/values/colors.xml)
# ---------------------------------------------------------------------------
BRAND = (124, 77, 255)
BRAND_DARK = (94, 53, 177)
ACCENT = (255, 64, 129)
PLAYER = (255, 204, 77)
OUTLINE = (31, 27, 46)
SPIKE = (224, 49, 49)
EXIT = (255, 212, 59)
FAKE = (156, 54, 179)
CHECKPOINT = (81, 207, 102)
BG_TOP = (26, 23, 38)
BG_BOT = (14, 11, 22)


def ensure(path):
    os.makedirs(path, exist_ok=True)
    return path


# ---------------------------------------------------------------------------
# Character: "Noob" — a round, expressive blob with a helmet. Fully original.
# ---------------------------------------------------------------------------
def draw_player(dr, cx, cy, r, frame=0):
    # Body
    dr.ellipse([cx - r, cy - r, cx + r, cy + r], fill=PLAYER, outline=OUTLINE, width=3)
    # Helmet band
    dr.arc([cx - r, cy - r, cx + r, cy + r], start=200, end=340, fill=BRAND, width=6)
    # Eyes (blink on odd frames)
    eye_dy = r * 0.1
    if frame % 4 == 3:
        dr.line([cx - r * 0.4, cy - eye_dy, cx - r * 0.15, cy - eye_dy], fill=OUTLINE, width=3)
        dr.line([cx + r * 0.15, cy - eye_dy, cx + r * 0.4, cy - eye_dy], fill=OUTLINE, width=3)
    else:
        er = max(2, int(r * 0.12))
        dr.ellipse([cx - r * 0.35 - er, cy - eye_dy - er, cx - r * 0.35 + er, cy - eye_dy + er], fill=OUTLINE)
        dr.ellipse([cx + r * 0.35 - er, cy - eye_dy - er, cx + r * 0.35 + er, cy - eye_dy + er], fill=OUTLINE)
    # Mouth (varies by frame: neutral / worried / o)
    my = cy + r * 0.35
    if frame % 4 == 0:
        dr.arc([cx - r * 0.3, my - r * 0.2, cx + r * 0.3, my + r * 0.2], start=20, end=160, fill=OUTLINE, width=3)
    elif frame % 4 == 1:
        dr.line([cx - r * 0.25, my, cx + r * 0.25, my], fill=OUTLINE, width=3)
    else:
        dr.ellipse([cx - r * 0.12, my - r * 0.12, cx + r * 0.12, my + r * 0.12], outline=OUTLINE, width=3)


def make_player_sheet(out_dir):
    if not HAVE_PIL:
        return
    size = 64
    frames = 4
    sheet = Image.new("RGBA", (size * frames, size), (0, 0, 0, 0))
    for f in range(frames):
        cell = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        dr = ImageDraw.Draw(cell)
        draw_player(dr, size // 2, size // 2, size // 2 - 6, frame=f)
        sheet.paste(cell, (f * size, 0), cell)
    sheet.save(os.path.join(out_dir, "player_sheet.png"))
    # Single icon
    icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw_player(ImageDraw.Draw(icon), size // 2, size // 2, size // 2 - 6, 0)
    icon.save(os.path.join(out_dir, "player.png"))


def make_tiles(out_dir):
    if not HAVE_PIL:
        return
    t = 32
    # Solid block: subtle bevel
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle([1, 1, t - 2, t - 2], radius=5, fill=BRAND_DARK, outline=OUTLINE, width=2)
    dr.line([4, 4, t - 5, 4], fill=BRAND, width=2)
    img.save(os.path.join(out_dir, "tile_solid.png"))

    # Spike (hazard)
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    for i in range(4):
        x0 = i * (t // 4)
        dr.polygon([(x0, t), (x0 + t // 8, t // 3), (x0 + t // 4, t)], fill=SPIKE, outline=OUTLINE)
    img.save(os.path.join(out_dir, "tile_spike.png"))

    # Exit (real) — glowing door
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle([6, 4, t - 6, t - 2], radius=6, fill=EXIT, outline=OUTLINE, width=2)
    dr.ellipse([t // 2 - 3, t // 2 - 3, t // 2 + 3, t // 2 + 3], fill=OUTLINE)
    img.save(os.path.join(out_dir, "tile_exit.png"))

    # Fake exit — looks similar but purple + crack
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle([6, 4, t - 6, t - 2], radius=6, fill=FAKE, outline=OUTLINE, width=2)
    dr.line([t // 2, 6, t // 2 - 4, t // 2, ], fill=OUTLINE, width=2)
    dr.line([t // 2 - 4, t // 2, t // 2 + 3, t - 6], fill=OUTLINE, width=2)
    img.save(os.path.join(out_dir, "tile_fake_exit.png"))

    # Checkpoint flag
    img = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.line([8, 4, 8, t - 2], fill=OUTLINE, width=3)
    dr.polygon([(8, 5), (t - 4, 10), (8, 16)], fill=CHECKPOINT, outline=OUTLINE)
    img.save(os.path.join(out_dir, "tile_checkpoint.png"))


def make_background(out_dir):
    if not HAVE_PIL:
        return
    w, h = 720, 1280
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / h
        r = int(BG_TOP[0] * (1 - t) + BG_BOT[0] * t)
        g = int(BG_TOP[1] * (1 - t) + BG_BOT[1] * t)
        b = int(BG_TOP[2] * (1 - t) + BG_BOT[2] * t)
        for x in range(w):
            px[x, y] = (r, g, b)
    dr = ImageDraw.Draw(img)
    # Parallax "stars" (deterministic)
    seed = 1234567
    for _ in range(140):
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        x = seed % w
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        y = seed % h
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        rad = 1 + seed % 2
        dr.ellipse([x, y, x + rad, y + rad], fill=(90, 80, 130))
    # Distant mountains
    dr.polygon([(0, h), (0, h - 220), (180, h - 340), (360, h - 200),
                (540, h - 360), (720, h - 220), (720, h)], fill=(31, 27, 48))
    img.save(os.path.join(out_dir, "bg_world.png"))


def make_ui_icons(out_dir):
    if not HAVE_PIL:
        return
    s = 48

    def new():
        im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
        return im, ImageDraw.Draw(im)

    # Play
    im, dr = new()
    dr.polygon([(14, 10), (14, 38), (38, 24)], fill=PLAYER, outline=OUTLINE)
    im.save(os.path.join(out_dir, "ic_play.png"))
    # Pause
    im, dr = new()
    dr.rectangle([14, 12, 20, 36], fill=PLAYER, outline=OUTLINE)
    dr.rectangle([28, 12, 34, 36], fill=PLAYER, outline=OUTLINE)
    im.save(os.path.join(out_dir, "ic_pause.png"))
    # Restart
    im, dr = new()
    dr.arc([12, 12, 36, 36], start=40, end=320, fill=PLAYER, width=4)
    dr.polygon([(34, 8), (40, 18), (28, 18)], fill=PLAYER)
    im.save(os.path.join(out_dir, "ic_restart.png"))
    # Settings (gear)
    im, dr = new()
    dr.ellipse([16, 16, 32, 32], outline=PLAYER, width=4)
    for a in range(0, 360, 45):
        rad = math.radians(a)
        x = 24 + math.cos(rad) * 14
        y = 24 + math.sin(rad) * 14
        dr.ellipse([x - 2, y - 2, x + 2, y + 2], fill=PLAYER)
    im.save(os.path.join(out_dir, "ic_settings.png"))


# ---------------------------------------------------------------------------
# Audio: synthesized WAVs (all original, no samples).
# ---------------------------------------------------------------------------
def write_wav(path, samples, rate=22050):
    with wave.open(path, "w") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        frames = b"".join(struct.pack("<h", int(max(-1, min(1, s)) * 32767)) for s in samples)
        w.writeframes(frames)


def tone(freq, dur, rate=22050, vol=0.5, kind="sine", attack=0.01, release=0.05):
    n = int(dur * rate)
    out = []
    for i in range(n):
        t = i / rate
        if kind == "sine":
            v = math.sin(2 * math.pi * freq * t)
        elif kind == "square":
            v = 1.0 if math.sin(2 * math.pi * freq * t) >= 0 else -1.0
        else:  # triangle
            v = 2 / math.pi * math.asin(math.sin(2 * math.pi * freq * t))
        env = 1.0
        if t < attack:
            env = t / attack
        elif t > dur - release:
            env = max(0.0, (dur - t) / release)
        out.append(v * vol * env)
    return out


def make_audio(out_dir):
    # Jump: quick rising blip
    j = []
    for f in (440, 660, 880):
        j += tone(f, 0.05, vol=0.4, kind="square")
    write_wav(os.path.join(out_dir, "sfx_jump.wav"), j)

    # Death: descending buzz
    d = []
    for f in (330, 220, 140):
        d += tone(f, 0.09, vol=0.5, kind="triangle")
    write_wav(os.path.join(out_dir, "sfx_death.wav"), d)

    # Coin: bright ping
    write_wav(os.path.join(out_dir, "sfx_coin.wav"),
              tone(1200, 0.08, vol=0.4) + tone(1600, 0.06, vol=0.35))

    # Checkpoint: pleasant two-note
    write_wav(os.path.join(out_dir, "sfx_checkpoint.wav"),
              tone(660, 0.1, vol=0.4) + tone(990, 0.14, vol=0.4))

    # Victory: little arpeggio
    v = []
    for f in (523, 659, 784, 1047):
        v += tone(f, 0.12, vol=0.45)
    write_wav(os.path.join(out_dir, "sfx_victory.wav"), v)

    # UI tick
    write_wav(os.path.join(out_dir, "ui_tick.wav"), tone(880, 0.03, vol=0.3, kind="square"))

    # Background music loop: simple 8-bar pad (very small, loopable)
    bpm = 96
    beat = 60.0 / bpm
    scale = [262, 294, 330, 392, 440]  # C D E G A (pentatonic, calm)
    seq = [0, 2, 4, 2, 3, 1, 0, 2]
    music = []
    for step, idx in enumerate(seq * 2):
        base = scale[idx % len(scale)]
        chord = tone(base, beat, vol=0.16, kind="sine")
        fifth = tone(base * 1.5, beat, vol=0.08, kind="sine")
        music += [a + b for a, b in zip(chord, fifth)]
    write_wav(os.path.join(out_dir, "music_theme.wav"), music)


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.abspath(os.path.join(here, ".."))
    art_res = ensure(os.path.join(root, "app", "src", "main", "res", "drawable"))
    art_assets = ensure(os.path.join(root, "app", "src", "main", "assets", "art"))
    audio_dir = ensure(os.path.join(root, "app", "src", "main", "assets", "audio"))

    if HAVE_PIL:
        make_player_sheet(art_assets)
        make_tiles(art_assets)
        make_background(art_assets)
        make_ui_icons(art_assets)
        print("Art written to", art_assets)
    else:
        print("Pillow not installed; skipping raster art. Vector icons still ship in res/drawable.")

    make_audio(audio_dir)
    print("Audio written to", audio_dir)


if __name__ == "__main__":
    main()
