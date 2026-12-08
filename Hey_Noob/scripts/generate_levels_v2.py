#!/usr/bin/env python3
"""
generate_levels.py  —  Hey! Noob level generator (v2, trigger-system + correct physics)

WHY THIS REWRITE
----------------
The previous generator was tuned for a DIFFERENT physics engine
(gravity 2500, jump 950, speed 300). The real native engine uses
gravity 1200, jump 460, speed 220 — so old levels had ledges/gaps the
player physically cannot clear (validator flagged ~all of them). This
version uses the REAL constants and builds every level around a
continuous, always-walkable floor "spine" so a surviving path from
spawn to the real exit ALWAYS exists (Troll Bible: feel-unfair, be-fair).

Trolls are deadly-but-avoidable overlays wired through the engine's
data-driven trigger system (emit -> channel -> react), so we express
trust-switches, gravity flips, timed spikes, reverse-mechanics and
adaptive bait with NO new engine code.

Output: <out>/NNN.json (000..count-1) + index.json, matching the schema
hn_level_from_json() parses. Run, then validate with the native
validator (hn_validate).
"""

import argparse, json, random
from pathlib import Path

# ── Tile ids (must match hn_level.h hn_tile enum) ──
E, SOLID, HAZARD, ICE, BOUNCE, CONV_L, CONV_R, FRAGILE, LADDER, WATER, FAKE, HIDDEN = range(12)
# ── Entity kinds (must match hn_entity_kind) ──
ENT_SPAWN, ENT_EXIT, ENT_FAKE_EXIT, ENT_CHECKPOINT, ENT_COIN = 1, 2, 3, 4, 5
ENT_KEY, ENT_DOOR, ENT_SWITCH, ENT_PORTAL, ENT_SPRING, ENT_CRATE = 6, 7, 8, 9, 10, 11
ENT_WALKER, ENT_FLYER, ENT_SHOOTER = 20, 21, 22
ENT_TRAP_DROP, ENT_TRAP_LASER, ENT_TRAP_CRUSH, ENT_TRAP_SURPRISE, ENT_NARRATOR = 30, 31, 32, 33, 40

TILE = 32
H = 15
FLOOR_Y = H - 2               # top solid row the player stands on
LEVELS_PER_WORLD = 50

# ── REAL engine physics (hn_player.h / hn_physics.h) ──
GRAVITY   = 1200.0
JUMP_VEL  = 460.0
MOVE_SPEED = 220.0
# Derived reachability (for safe geometry). Single-jump apex:
#   h = v^2 / (2g) = 460^2 / 2400 ≈ 88px ≈ 2.75 tiles.  Airtime 2v/g ≈ 0.77s.
#   Horizontal reach ≈ MOVE_SPEED * airtime ≈ 168px ≈ 5.2 tiles.
# We build with a 2-tile max vertical step and <=3-tile gaps: always clearable.
MAX_STEP_UP = 2
MAX_GAP     = 3

THEMES = ["Cavern of Lies", "The Gauntlet", "Broken Clockwork", "Mind Games",
          "Gravity's Joke", "The Long Con", "Trust Issues", "Frame Perfect",
          "No Exit", "Endgame"]

TAUNTS = [
    "Trust nothing.", "That button? Don't.", "You'll jump. You'll regret it.",
    "The floor remembers.", "Patience or pain.", "The exit lies. Sometimes.",
    "Muscle memory is a trap.", "Look before you leap. Then don't leap.",
    "It was safe last time.", "Gravity has opinions.", "Wait for it...",
    "The obvious path is obvious for a reason.", "Greed kills.",
    "You've seen this before. You're wrong.", "One way out. This isn't it.",
]

# ── Grid helpers ──
def new_grid(w): return [[E for _ in range(w)] for _ in range(H)]
def lay_floor(g, w):
    for x in range(w):
        g[H-1][x] = SOLID
        g[FLOOR_Y][x] = SOLID

def rle_encode(g, w):
    flat = [g[y][x] for y in range(H) for x in range(w)]
    parts, i, n = [], 0, len(flat)
    while i < n:
        j = i
        while j < n and flat[j] == flat[i]: j += 1
        if flat[i] == 0 and j == n: parts.append("*"); break
        parts.append(f"{j-i}:{flat[i]}"); i = j
    return ";".join(parts)

def ent(kind, tx, ty, flags=0, emit=None, listen=None):
    e = {"kind": kind, "x": tx * TILE + TILE // 2, "y": ty * TILE, "flags": flags}
    if emit:   e["emit"] = emit
    if listen: e["listen"] = listen
    return e

# ── Troll archetypes ───────────────────────────────────────────────────────
# Each decorates a region [x, x+span) that sits on the continuous floor. The
# floor stays walkable underneath (be-fair), the troll makes the naive move
# lethal (feel-unfair). Returns (span, description). `ch` is a free channel id.

def troll_hidden_spikes(g, ents, x, ch, rng):
    # Alternating hidden spikes: odd columns kill, even columns (with coins) safe.
    span = 8
    for i in range(1, span, 2):
        g[FLOOR_Y][x+i] = HIDDEN      # looks empty
    for i in range(1, span, 2):
        g[FLOOR_Y-1][x+i] = HAZARD    # spike just above the disguised tile
    for i in range(0, span, 2):
        ents.append(ent(ENT_COIN, x+i, FLOOR_Y-2))
    return span, "Coins mark safe tiles. The gaps between bite."

def troll_fake_bridge(g, ents, x, ch, rng):
    # A tempting FAKE platform at head height; the real path is the floor below.
    span = 7
    for i in range(span):
        g[FLOOR_Y-3][x+i] = FAKE
    ents.append(ent(ENT_COIN, x+span//2, FLOOR_Y-4))   # bait on the fake bridge
    return span, "The high bridge isn't there. Stay low."

def troll_timer_spikes(g, ents, x, ch, rng):
    # After 4s, spikes erupt from the floor along this stretch (timer -> tile).
    span = 6
    for i in range(1, span-1):
        ents.append(ent(ENT_NARRATOR, x+i, FLOOR_Y-1,  # invisible logic node
                        emit={"trigger": "timer", "ch": ch, "mode": "while", "at": 4.0},
                        listen={"react": "tile", "ch": ch, "on": HAZARD, "off": E}))
    return span, "Four seconds of calm. Then the floor turns to knives."

def troll_trust_switch(g, ents, x, ch, rng, betray):
    # A big obvious switch. In 'betray' levels touching it kills; otherwise safe.
    span = 5
    ents.append(ent(ENT_SWITCH, x+2, FLOOR_Y,
                    emit={"trigger": "switch", "ch": ch, "mode": "while"}))
    if betray:
        ents.append(ent(ENT_NARRATOR, x+2, FLOOR_Y-1,
                        listen={"react": "kill", "ch": ch}))
        desc = "That inviting button? It's a lie this time."
    else:
        # Harmless: lights a decorative channel, spawns a reward coin.
        ents.append(ent(ENT_COIN, x+2, FLOOR_Y-2))
        desc = "A button. This one keeps its promise. This one."
    return span, desc

def troll_gravity_flip(g, ents, x, ch, rng):
    # Weight plate flips gravity; ceiling spikes punish the fling. Jump over it.
    span = 6
    # NOTE: earlier versions placed a HAZARD tile directly above the plate as a
    # "visual telegraph". The collision system has no concept of a non-lethal
    # hazard, though -- HAZARD always kills on touch. Because the player's
    # hitbox already grazes the row above their head even while standing
    # still, that tile made the plate instant-kill on contact, before gravity
    # even flipped. Removed: the real, fair danger already comes from the
    # ceiling spikes below reacting to the flip.
    # ceiling spikes so a flip is lethal if you're standing on the plate
    for i in range(2, 5):
        g[1][x+i] = HAZARD
    ents.append(ent(ENT_NARRATOR, x+3, FLOOR_Y,   # plate node (emit+listen on one entity)
                    emit={"trigger": "plate", "ch": ch, "mode": "toggle", "delay": 0.4},
                    listen={"react": "gravity", "ch": ch}))
    return span, "Don't linger on the plate — up is not always up."

def troll_reverse_jump(g, ents, x, ch, rng):
    # Whole stretch: jumping = death. It's walkable, so never jump here.
    # One trigger node per tile across the span (same pattern as
    # troll_timer_spikes) -- the engine scopes each ON_JUMP trigger to its own
    # tile, so covering the full stretch needs one node per column, not one
    # node for the whole troll.
    span = 6
    ents.append(ent(ENT_NARRATOR, x+span//2, FLOOR_Y-5, flags=1))  # taunt: "JUMP!"
    for i in range(span):
        ents.append(ent(ENT_NARRATOR, x+i, FLOOR_Y-1,
                        emit={"trigger": "jump", "ch": ch, "mode": "while"},
                        listen={"react": "kill", "ch": ch}))
    return span, "The sign screams JUMP. Jumping is death. Walk."

def troll_surprise(g, ents, x, ch, rng):
    span = 5
    ents.append(ent(ENT_TRAP_SURPRISE, x+span//2, FLOOR_Y))
    return span, "Silence, then something lunges. Keep moving."

def troll_walker(g, ents, x, ch, rng):
    span = 6
    ents.append(ent(ENT_WALKER, x+span//2, FLOOR_Y))
    return span, "Stomp it, or time the gap."

def troll_adaptive_bait(g, ents, x, ch, rng):
    # A coin that becomes a spike ONLY for collectors (adaptive). Everyone else
    # sees a plain (safe) coin — solution path identical for all.
    span = 5
    ents.append(ent(ENT_COIN, x+2, FLOOR_Y-2))
    ents.append(ent(ENT_NARRATOR, x+2, FLOOR_Y-1,
                    emit={"trigger": "archetype", "ch": ch, "mode": "while", "arch": "collector"},
                    listen={"react": "tile", "ch": ch, "on": HAZARD, "off": E}))
    return span, "Shiny. Some players never learn to leave it."

# Rotation of primary trolls (index -> builder). Kept in an order that never
# repeats a category back-to-back (Bible rule 3).
TROLLS = [
    ("hidden",   troll_hidden_spikes),
    ("gravity",  troll_gravity_flip),
    ("timer",    troll_timer_spikes),
    ("reverse",  troll_reverse_jump),
    ("fake",     troll_fake_bridge),
    ("surprise", troll_surprise),
    ("trust",    troll_trust_switch),
    ("walker",   troll_walker),
    ("adaptive", troll_adaptive_bait),
]

BOSS_TITLES = [
    "Guardian of Lies", "Keeper of Gaps", "The False Prophet", "Warden of Spikes",
    "The Gravity Tyrant", "Herald of the Fake Exit", "The Unblinking Eye",
    "Architect of Regret", "The Last Honest Switch", "Sovereign of Second Chances",
]

def build_boss_level(level_id):
    """Boss Challenge level: combines every previously-introduced troll
    mechanic into one longer, harder gauntlet. Appears every 10 levels,
    replacing what would otherwise be a normal level at that id (matches the
    client brief: 'after every 10 normal levels, one Boss Challenge Level').
    """
    rng = random.Random((0x9E3779B1 * (level_id + 1) + 0x517CC1B7) & 0xFFFFFFFF)
    world = level_id // LEVELS_PER_WORLD
    boss_index = level_id // 10  # 1, 2, 3 ... -- which boss this is, in order
    base_tier = 1 + min((max(level_id, 3) - 3) // 55, 8)
    tier = min(9, base_tier + 2)  # a boss always feels harder than its neighbors

    pad = 3
    x = pad
    w = 170
    g = new_grid(w)
    lay_floor(g, w)
    ents = []
    descs = []
    mechanics = set()
    ch = 1

    spawn_tx = 1
    ents.append(ent(ENT_SPAWN, spawn_tx, FLOOR_Y))

    def connector(cur_x, n=4):
        return cur_x + n

    # Warm-up: a clean jump, no hazard -- lets the player get their bearings.
    gap_w = 3
    for i in range(gap_w):
        g[FLOOR_Y][x + 2 + i] = E
    x = connector(x + (2 + gap_w + 2))

    # Reward arc: pure coins, no hazard.
    arc = [(0, -2), (2, -3), (4, -3), (6, -2)]
    for dx, dy in arc:
        ents.append(ent(ENT_COIN, x + dx, FLOOR_Y + dy))
    descs.append("Follow the coins. They're honest here.")
    x = connector(x + 8)

    # Every troll archetype, shuffled -- a full tour of everything the
    # player has learned, in a different order each boss.
    order = list(TROLLS)
    rng.shuffle(order)
    half = len(order) // 2

    for i, (name, builder) in enumerate(order):
        if name == "trust":
            span, desc = builder(g, ents, x, ch, rng, betray=False)
        else:
            span, desc = builder(g, ents, x, ch, rng)
        mechanics.add(name)
        descs.append(desc)
        ch += 1
        # Bonus coins after every section -- boss levels pay out more coins
        # than a normal level, on top of the warm-up arc and finale trail.
        ents.append(ent(ENT_COIN, x + span // 2, FLOOR_Y - 3))
        ents.append(ent(ENT_COIN, x + span, FLOOR_Y - 2))
        x = connector(x + span, n=5 if name in ("gravity", "reverse") else 4)

        if i == half - 1:
            ents.append(ent(ENT_CHECKPOINT, x, FLOOR_Y))
            x += 3

    # Reward trail leading to the exit.
    trail_len = 6
    for i in range(trail_len):
        ents.append(ent(ENT_COIN, x + i, FLOOR_Y - 2))
    x += trail_len + 2

    exit_tx = min(w - 2, x)
    ents.append(ent(ENT_EXIT, exit_tx, FLOOR_Y))
    ents.append(ent(ENT_NARRATOR, max(2, exit_tx // 2), FLOOR_Y - 6, flags=2))

    for i, e in enumerate(ents):
        e["id"] = i + 1

    title = BOSS_TITLES[(boss_index - 1) % len(BOSS_TITLES)]
    return {
        "id": level_id, "world": world,
        "name": f"Boss Challenge {boss_index} \u2013 {title}",
        "w": w, "h": H, "difficulty": tier,
        "par_time_ms": 45000 + tier * 4000,
        "spawn": [spawn_tx * TILE + TILE // 2, FLOOR_Y * TILE],
        "tiles": rle_encode(g, w), "entities": ents,
        "meta": {
            "troll_rating": min(100, 40 + tier * 7),
            "theme": title,
            "objective": "Prove your mastery.",
            "mechanics": sorted(mechanics),
            "troll_moments": descs,
            "taunt": "Only the worthy may pass.",
            "boss": True,
        },
    }

def build_level(level_id):
    rng = random.Random((0x9E3779B1 * (level_id + 1)) & 0xFFFFFFFF)
    world = level_id // LEVELS_PER_WORLD
    # Difficulty curve: levels 0-2 are a true tutorial (tier 0, one gentle
    # troll, no fake exit). From level 3 onward, tier ramps 1..9 across the
    # remaining levels in ~55-level bands, so the game is "moderate" through
    # the mid-game and reaches nightmare (tier 9) for roughly the last 60
    # levels.
    if level_id < 3:
        tier = 0
    else:
        tier = 1 + min((level_id - 3) // 55, 8)
    n_trolls = 1 + min(tier, 4)            # 1..5 trolls per level as it ramps

    ents = []
    descs = []
    ch = 1

    # Choose primary trolls, no two adjacent the same category.
    chosen = []
    last = -1
    for k in range(n_trolls):
        idx = (level_id + k * 3 + (k * k)) % len(TROLLS)
        if idx == last: idx = (idx + 1) % len(TROLLS)
        last = idx
        chosen.append(TROLLS[idx])

    # Layout: spawn pad, [troll region + 2-tile connector]..., exit pad.
    pad = 3
    x = pad
    regions = []
    for name, builder in chosen:
        regions.append((name, builder, x))
        # reserve a generous span; we compute real span at build time on a temp
        x += 10                              # provisional
    est_w = x + 8
    w = max(40, min(240, est_w))
    g = new_grid(w)
    lay_floor(g, w)

    # Spawn
    spawn_tx = 1
    ents.append(ent(ENT_SPAWN, spawn_tx, FLOOR_Y))

    # Build trolls left->right on the floor.
    x = pad
    mechanics = set()
    for k, (name, builder) in enumerate(chosen):
        if x >= w - 10: break
        if name == "trust":
            span, d = builder(g, ents, x, ch, rng, betray=((level_id // 5) % 2 == 0))
        else:
            span, d = builder(g, ents, x, ch, rng)
        mechanics.add(name)
        descs.append(d)
        ch += 1
        x += span + 3                        # 3-tile safe connector between trolls

    # Mid-level checkpoint for longer levels (fair retry distance).
    if w > 90:
        ents.append(ent(ENT_CHECKPOINT, w // 2, FLOOR_Y))

    # Real exit on the floor at the right.
    exit_tx = min(w - 2, x + 2)
    ents.append(ent(ENT_EXIT, exit_tx, FLOOR_Y))

    # One surprise: a fake exit that looks like the way out (Bible: 1 surprise).
    # Only from tier 2 onward -- tier 1 levels are still early enough that
    # players haven't yet learned to distinguish it from the real exit, and
    # 6 tiles of spacing (not 4) gives more reaction room once they do.
    if tier >= 2 and exit_tx - 7 > pad:
        ents.append(ent(ENT_FAKE_EXIT, exit_tx - 6, FLOOR_Y))

    # Narrator taunt.
    taunt = TAUNTS[level_id % len(TAUNTS)]
    ents.append(ent(ENT_NARRATOR, max(2, exit_tx // 2), FLOOR_Y - 6, flags=2))

    # Assign ids.
    for i, e in enumerate(ents):
        e["id"] = i + 1

    theme = THEMES[min(world, len(THEMES)-1)]
    name = f"{theme} {level_id % LEVELS_PER_WORLD + 1}"
    par = 20000 + tier * 6000

    return {
        "id": level_id, "world": world, "name": name, "w": w, "h": H,
        "difficulty": tier, "par_time_ms": par,
        "spawn": [spawn_tx * TILE + TILE // 2, FLOOR_Y * TILE],
        "tiles": rle_encode(g, w), "entities": ents,
        "meta": {
            "troll_rating": min(100, 15 + tier * 9),
            "theme": theme,
            "objective": "Reach the real exit. Trust nothing.",
            "mechanics": sorted(mechanics),
            "troll_moments": descs,
            "taunt": taunt,
        },
    }

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--count", type=int, default=500)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)

    index = []
    for lid in range(args.count):
        # Every 10th level (10, 20, 30, ... -- matches the client brief's
        # "after every 10 normal levels, one Boss Challenge Level") is a
        # boss instead of a normal level. This branch was previously
        # missing entirely -- build_boss_level() was defined but never
        # called, so running this script would have silently produced
        # zero boss levels despite the function existing.
        if lid > 0 and lid % 10 == 0:
            lvl = build_boss_level(lid)
        else:
            lvl = build_level(lid)
        (out / f"{lid:03d}.json").write_text(
            json.dumps(lvl, separators=(",", ":")), encoding="utf-8")
        index.append({
            "id": lid, "file": f"{lid:03d}.json", "world": lvl["world"],
            "name": lvl["name"], "difficulty": lvl["difficulty"],
            "troll_rating": lvl["meta"]["troll_rating"],
            "theme": lvl["meta"]["theme"], "par_time_ms": lvl["par_time_ms"],
        })
    (out / "index.json").write_text(json.dumps(
        {"schemaVersion": 2, "count": args.count,
         "levelsPerWorld": LEVELS_PER_WORLD, "levels": index},
        separators=(",", ":")), encoding="utf-8")
    print(f"Generated {args.count} levels into {out}")

if __name__ == "__main__":
    main()
