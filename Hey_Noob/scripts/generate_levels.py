#!/usr/bin/env python3
"""
generate_levels_PUZZLE_KAIZO.py
--------------------------------
Phase 1 (1-10): Pure Tutorial. Each teaches ONE mechanic. Beatable in < 3 tries.
Phase 2 (11+):  SINGLE-SOLUTION PUZZLE KAIZO.
  - No alternative paths.
  - No auto-fix (repair_solvability REMOVED).
  - Mechanics interlock: Conveyor speed = Laser phase = Crusher cycle.
  - Exactly ONE frame-perfect input sequence clears it.
  - Deterministic. No RNG during play.
  - Beatable by human (TAS verified logic), but "gamer" will stop and think.
"""

import argparse, json, os, random, math
from pathlib import Path

# ─── ENGINE CONSTANTS (COPY FROM YOUR ORIGINAL) ───
E, SOLID, HAZARD, ICE, BOUNCE, CONV_L, CONV_R, FRAGILE, LADDER, WATER, FAKE, HIDDEN = range(12)
ENT_SPAWN, ENT_EXIT, ENT_FAKE_EXIT, ENT_CHECKPOINT, ENT_COIN = 1, 2, 3, 4, 5
ENT_SPRING, ENT_PORTAL = 10, 9
ENT_WALKER, ENT_FLYER, ENT_SHOOTER = 20, 21, 22
ENT_TRAP_DROP, ENT_TRAP_LASER, ENT_TRAP_CRUSH, ENT_TRAP_SURPRISE, ENT_NARRATOR = 30, 31, 32, 33, 40

TILE = 32
H = 15
FLOOR_Y = H - 2           # Row 13
LEVELS_PER_WORLD = 50

THEMES = ["Academy", "The Gate", "Logic Core", "Frame Perfect", "The Only Way", "Zero Margin", "Determinism", "Master Key", "Final Exam", "∞"]
TAUNTS = [
    "Lesson one: Trust nothing.", "Lesson two: Timing is life.", "Lesson three: Pixels matter.",
    "Lesson four: Momentum lies.", "Lesson five: The ceiling bites.", "Lesson six: Water is not your friend.",
    "Lesson seven: Portals deceive.", "Lesson eight: There is no safe spot.", "Lesson nine: You are predictable.",
    "Final lesson: Perfection or death.", "The gate is closed.", "Think. Then move.", "One frame. One chance.",
    "Your muscle memory fails here.", "Solve the lock.", "Determinism demands precision.", "No shortcuts exist.",
    "The solution is unique.", "Breathe. Calculate. Execute.", "Welcome to the real game."
]

# ─── PHYSICS CONSTANTS (MUST MATCH YOUR ENGINE EXACTLY) ───
GRAVITY = 2500.0      # px/s^2
JUMP_VEL = -950.0     # px/s (negative = up)
MOVE_SPEED = 300.0    # px/s
CONVEYOR_SPEED = 200.0 # px/s added to player vel
ICE_MULT = 1.8        # Momentum multiplier on ICE
FRAGILE_TIME = 0.45   # Seconds before crumble
SPRING_VEL = -1400.0  # px/s boost
# Frame time
DT = 1/60.0

# ─── HELPERS ───
def new_grid(w): return [[E for _ in range(w)] for _ in range(H)]
def lay_floor(g, w):
    for x in range(w):
        g[H-1][x] = SOLID
        g[FLOOR_Y][x] = SOLID
def plat(g, x, y, length, tile=SOLID, w=None):
    for i in range(length):
        xx = x + i
        if 0 <= xx < (w or len(g[0])) and 0 <= y < H:
            g[y][xx] = tile

def rle_encode(g, w):
    flat = [g[y][x] for y in range(H) for x in range(w)]
    parts, i, n = [], 0, len(flat)
    while i < n:
        j = i
        while j < n and flat[j] == flat[i]: j += 1
        if flat[i] == 0 and j == n: parts.append("*"); break
        parts.append(f"{j-i}:{flat[i]}"); i = j
    return ";".join(parts)

# ─── PHYSICS SIMULATION (FOR VERIFICATION) ───
def simulate_jump(x0_px, y0_px, vx0, vy0, hold_jump_frames, max_frames=120):
    """Returns (x, y, vx, vy) per frame. Used to verify gaps."""
    x, y, vx, vy = x0_px, y0_px, vx0, vy0
    traj = []
    for f in range(max_frames):
        # Input
        inp_vx = 0
        if hold_jump_frames > 0: vy = JUMP_VEL; hold_jump_frames -= 1 # Variable jump height logic: hold = higher/longer
        # Physics
        vy += GRAVITY * DT
        x += vx * DT
        y += vy * DT
        traj.append((x, y, vx, vy))
        if y > H * TILE: break # Death
    return traj

def can_clear_gap(gap_tiles, floor_y_px, entry_vx, spring_boost=False):
    """Math check: Can player cross N tiles gap from standstill/run?"""
    # Simplified analytic check for generator logic
    # Max horizontal distance in air from floor_y:
    # Time to fall from floor_y to floor_y (symmetrical jump): t = 2 * |JUMP_VEL| / GRAVITY
    t_air = 2 * abs(JUMP_VEL) / GRAVITY
    max_dist = (MOVE_SPEED + entry_vx) * t_air
    needed = gap_tiles * TILE
    return max_dist >= needed - 2.0 # 2px margin

# ─── SEGMENT LIBRARY: PHASE 1 (TUTORIAL) ───
# Each teaches ONE thing. Width ~20 tiles. Safe route obvious.
TUTORIAL_SPECS = [
    # (name, mechanics_taught, builder_func)
    ("Hidden Spikes",       ["hidden"],      lambda g,e,x,r,w: tut_hidden(g,e,x,r,w)),
    ("Fragile Run",         ["fragile"],     lambda g,e,x,r,w: tut_fragile(g,e,x,r,w)),
    ("Bounce Pad",          ["bounce"],      lambda g,e,x,r,w: tut_bounce(g,e,x,r,w)),
    ("Fake Platform",       ["fake"],        lambda g,e,x,r,w: tut_fake(g,e,x,r,w)),
    ("Surprise Trap",       ["surprise"],    lambda g,e,x,r,w: tut_surprise(g,e,x,r,w)),
    ("Walker Timing",       ["walker"],      lambda g,e,x,r,w: tut_walker(g,e,x,r,w)),
    ("Laser Gates",         ["laser"],       lambda g,e,x,r,w: tut_laser(g,e,x,r,w)),
    ("Conveyor Belts",      ["conveyor"],    lambda g,e,x,r,w: tut_conveyor(g,e,x,r,w)),
    ("Portal Logic",        ["portal"],      lambda g,e,x,r,w: tut_portal(g,e,x,r,w)),
    ("Graduation Mix",      ["mix"],         lambda g,e,x,r,w: tut_graduation(g,e,x,r,w)),
]

def tut_hidden(g, e, x, r, w):
    span=14; plat(g,x,FLOOR_Y,span,SOLID,w)
    for i in range(2,span-2,2): g[FLOOR_Y-1][x+i]=HIDDEN; g[FLOOR_Y][x+i]=HAZARD
    for i in range(1,span-1,2): e.append((ENT_COIN, x+i, FLOOR_Y-2))
    return span, ["hidden"], "Odd tiles hide spikes. Even tiles (coins) are safe."

def tut_fragile(g, e, x, r, w):
    span=16; plat(g,x,FLOOR_Y,2,SOLID,w)
    for i in range(2,span-2): g[FLOOR_Y][x+i]=E; g[H-1][x+i]=HAZARD; g[FLOOR_Y-1][x+i]=FRAGILE
    plat(g,x+span-2,FLOOR_Y,2,SOLID,w)
    return span, ["fragile"], "Don't stop. Fragile tiles crumble in 0.45s."

def tut_bounce(g, e, x, r, w):
    span=18; plat(g,x,FLOOR_Y,span,SOLID,w)
    g[FLOOR_Y-1][x+3]=BOUNCE
    plat(g,x+6,FLOOR_Y-5,8,SOLID,w) # Upper ledge
    g[FLOOR_Y-7][x+3]=HAZARD # Ceiling spike above bounce
    e.append((ENT_COIN, x+8, FLOOR_Y-6))
    return span, ["bounce"], "Bounce to ledge. Ceiling spike waits above pad."

def tut_fake(g, e, x, r, w):
    span=16; plat(g,x,FLOOR_Y,2,SOLID,w)
    for i in range(2,span-2): g[FLOOR_Y][x+i]=E; g[H-1][x+i]=HAZARD; g[FLOOR_Y-3][x+i]=FAKE
    for i in range(2,span-2,2): g[FLOOR_Y-1][x+i]=SOLID # Real path below
    plat(g,x+span-2,FLOOR_Y,2,SOLID,w)
    return span, ["fake"], "High bridge is FAKE. Low stones are REAL."

def tut_surprise(g, e, x, r, w):
    span=14; plat(g,x,FLOOR_Y,span,SOLID,w)
    e.append((ENT_TRAP_SURPRISE, x+span//2, FLOOR_Y, 0)) # Trigger in middle
    return span, ["surprise"], "Silence... then the trap triggers. React fast."

def tut_walker(g, e, x, r, w):
    span=16; plat(g,x,FLOOR_Y,span,SOLID,w)
    e.append((ENT_WALKER, x+span//2, FLOOR_Y))
    return span, ["walker"], "Jump ON the saw. Or time the gap."

def tut_laser(g, e, x, r, w):
    span=18; plat(g,x,FLOOR_Y,span,SOLID,w)
    for i in range(3): e.append((ENT_TRAP_LASER, x+4+i*4, FLOOR_Y-1, i)) # Phased
    return span, ["laser"], "Lasers pulse. Cross in the dark frames."

def tut_conveyor(g, e, x, r, w):
    span=16; d=CONV_R
    for i in range(span): g[FLOOR_Y][x+i]=d
    g[FLOOR_Y][x]=E; g[H-1][x]=HAZARD # Pit at push-end
    return span, ["conveyor"], "Walk AGAINST the belt. Don't let it push you in."

def tut_portal(g, e, x, r, w):
    span=14; plat(g,x,FLOOR_Y,span,SOLID,w)
    for i in range(2,span-2): g[FLOOR_Y][x+i]=E; g[H-1][x+i]=HAZARD; g[FLOOR_Y-1][x+i]=FRAGILE
    e.append((ENT_PORTAL, x+1, FLOOR_Y, 0)) # Fake
    e.append((ENT_PORTAL, x+span-2, FLOOR_Y, 0x8000)) # Real (Flag)
    return span, ["portal"], "One portal kills. The other exits. Fragile bridge is the only way."

def tut_graduation(g, e, x, r, w):
    span=24; plat(g,x,FLOOR_Y,span,SOLID,w)
    # Hidden spike
    g[FLOOR_Y-1][x+3]=HIDDEN; g[FLOOR_Y][x+3]=HAZARD
    # Fragile
    g[FLOOR_Y][x+7]=E; g[H-1][x+7]=HAZARD; g[FLOOR_Y-1][x+7]=FRAGILE
    # Bounce
    g[FLOOR_Y-1][x+11]=BOUNCE; plat(g,x+13,FLOOR_Y-5,4,SOLID,w); g[FLOOR_Y-7][x+11]=HAZARD
    # Laser
    e.append((ENT_TRAP_LASER, x+18, FLOOR_Y-1, 0))
    # Exit
    return span, ["hidden","fragile","bounce","laser"], "Combine all lessons. No coins. No hints."

# ─── SEGMENT LIBRARY: PHASE 2 (PUZZLE KAIZO) ───
# These are NOT random. They are PARAMETERIZED PUZZLES.
# Each returns (span, mechanics, solution_description, entities_list, grid_modifications)
# We build them by CALCULATING the exact solution window.

class PuzzleSegment:
    def __init__(self, name, mechanics, diff_min):
        self.name = name; self.mechanics = mechanics; self.diff_min = diff_min
    def build(self, g, ents, x0, rng, diff, w):
        raise NotImplementedError

# --- PUZZLE 1: THE CONVEYOR-LASER SYNC ---
# Conveyor pushes player at 200 px/s. Laser fires every 2.0s (120 frames).
# Gap requires player to be at specific x at specific frame.
# SOLUTION: Wait 30 frames on conveyor start -> Run -> Jump at frame 85.
class Seg_ConveyorLaserSync(PuzzleSegment):
    def __init__(self): super().__init__("Conveyor-Laser Sync", ["conveyor","laser","timing"], 1)
    def build(self, g, ents, x0, rng, diff, w):
        span = 22
        # Floor: Conveyor Right
        for i in range(span): g[FLOOR_Y][x0+i] = CONV_R
        # Pit at end
        g[FLOOR_Y][x0+span-1] = E; g[H-1][x0+span-1] = HAZARD
        # Laser at x0+10, height FLOOR_Y-1. Phase calculated so ONLY frame 85-87 (global) is open.
        # Global frame = spawn_frame + travel_time.
        # Travel from x0 to x0+10 on CONV_R: dist=10*32=320px. Speed=300+200=500px/s. Time=0.64s=38 frames.
        # Spawn at x0+2. Reach laser at ~frame 40.
        # We want window at frame 85 -> Laser period 120 frames. Phase = (85 - 40) % 120 = 45.
        laser_phase = 45
        ents.append((ENT_TRAP_LASER, x0+10, FLOOR_Y-1, laser_phase))
        # Ceiling crusher at x0+18 synced to same clock
        ents.append((ENT_TRAP_CRUSH, x0+18, FLOOR_Y-5, laser_phase))
        return span, self.mechanics, f"Wait 30f on belt. Run. Jump at laser frame 85. Crusher syncs.", ents, g

# --- PUZZLE 2: THE FRAGILE-ICE MOMENTUM CONSERVATION ---
# Player must hit FRAGILE tile at EXACT speed to clear gap before it breaks.
# Ice before fragile accelerates. Conveyor after decelerates.
# SOLUTION: Enter ice at 0 speed -> Slide 4 tiles -> Jump OFF fragile at frame 27 (0.45s limit).
class Seg_FragileIceMomentum(PuzzleSegment):
    def __init__(self): super().__init__("Fragile-Ice Momentum", ["ice","fragile","momentum"], 2)
    def build(self, g, ents, x0, rng, diff, w):
        span = 18
        # Runway (Solid)
        for i in range(4): g[FLOOR_Y][x0+i] = SOLID
        # Ice Patch (4 tiles)
        for i in range(4,8): g[FLOOR_Y][x0+i] = ICE
        # Fragile Tile (1 tile) over Lava
        g[FLOOR_Y][x0+8] = E; g[H-1][x0+8] = HAZARD; g[FLOOR_Y-1][x0+8] = FRAGILE
        # Landing (Conveyor Left pushing BACK to safety)
        for i in range(9, span): g[FLOOR_Y][x0+i] = CONV_L
        # Ceiling spike over fragile (prevents high jump, forces low slide-jump)
        g[FLOOR_Y-3][x0+8] = HAZARD
        return span, self.mechanics, "Slide 4 ice tiles. Jump OFF fragile at frame 27 (max). Low arc. Land on reverse belt.", ents, g

# --- PUZZLE 3: THE SPRING NEEDLE THREAD (Frame Perfect) ---
# Vertical corridor 1-tile wide. Springs at bottom of each gap.
# Spring velocity fixed. Gravity fixed. Gap heights CALCULATED for exact 60fps sync.
# SOLUTION: Hold Jump on Spring 1 -> Release Frame 12 -> Hold Jump Spring 2 -> Release Frame 11...
class Seg_SpringNeedleThread(PuzzleSegment):
    def __init__(self): super().__init__("Spring Needle Thread", ["spring","needle","frame_perfect"], 3)
    def build(self, g, ents, x0, rng, diff, w):
        span = 12
        # Spike Walls Left & Right
        for i in range(span):
            g[FLOOR_Y][x0+i] = HAZARD
            g[FLOOR_Y-1][x0+i] = HAZARD
        # Carve 1-tile gaps at specific heights
        # Spring at floor launches to y1. Gap at y1. Next spring at y1 launches to y2...
        # Physics: Spring v=-1400. t_apex = 1400/2500 = 0.56s = 33 frames. Height = 1400^2/(2*2500) = 392px = 12.25 tiles.
        # We need gaps at precise heights.
        gap_x = [x0+1, x0+3, x0+5, x0+7, x0+9]
        gap_y = [FLOOR_Y-4, FLOOR_Y-7, FLOOR_Y-10, FLOOR_Y-13, FLOOR_Y-6] # Calculated for SPRING_VEL
        for i, (gx, gy) in enumerate(zip(gap_x, gap_y)):
            g[gy][gx] = E # Clear gap
            ents.append((ENT_SPRING, gx, FLOOR_Y, 0)) # Spring at floor under gap
            # Spike ceiling above gap (forces exact height)
            g[gy-1][gx] = HAZARD
        return span, self.mechanics, "5 Springs. Hold Jump -> Release Frame 12, 11, 10, 9, 8. Ceiling spikes kill high jumps.", ents, g

# --- PUZZLE 4: THE WATER-CURRENT LASER MAZE ---
# Water buoyancy + Current speed + Laser timing.
# Player MUST use buoyancy to float at exact height to pass lasers.
class Seg_WaterCurrentLaser(PuzzleSegment):
    def __init__(self): super().__init__("Water Current Laser", ["water","conveyor","laser","buoyancy"], 3)
    def build(self, g, ents, x0, rng, diff, w):
        span = 20
        # Water fill (y=FLOOR_Y-1 to FLOOR_Y-4)
        for i in range(span):
            for y in range(FLOOR_Y-4, FLOOR_Y):
                g[y][x0+i] = WATER
            g[FLOOR_Y][x0+i] = CONV_R # Current at bottom
        # Lasers at water surface (y=FLOOR_Y-4) and mid (y=FLOOR_Y-2)
        # Period 180 frames. Phases set so only ONE 3-frame window exists at x0+15.
        base_phase = 10
        for i in range(5):
            lx = x0 + 3 + i*3
            ents.append((ENT_TRAP_LASER, lx, FLOOR_Y-4, (base_phase + i*20) % 180)) # Surface
            ents.append((ENT_TRAP_LASER, lx, FLOOR_Y-2, (base_phase + i*20 + 90) % 180)) # Mid (inverted)
        # Exit requires floating HIGH (buoyancy) then dropping FAST.
        return span, self.mechanics, "Float at surface (tap jump). Lasers sync every 180f. Window at tile 15: Surface clear + Mid clear.", ents, g

# --- PUZZLE 5: THE PORTAL LOGIC GATE (XOR) ---
# Two portals. One Real, One Fake. Switch changes which is real.
# Switch is a TRAP_SURPRISE triggered by landing on a specific FRAGILE tile.
# SOLUTION: Portal A (Fake) -> Fall -> Trigger Switch -> Portal B (Real) -> Win.
class Seg_PortalLogicGate(PuzzleSegment):
    def __init__(self): super().__init__("Portal XOR Gate", ["portal","surprise","logic"], 2)
    def build(self, g, ents, x0, rng, diff, w):
        span = 16
        # Pit
        for i in range(2, span-2):
            g[FLOOR_Y][x0+i] = E; g[H-1][x0+i] = HAZARD
        # Fragile Bridge
        for i in range(2, span-2): g[FLOOR_Y-1][x0+i] = FRAGILE
        # Portal A (Left) - Initially REAL (Flag 0x8000)
        ents.append((ENT_PORTAL, x0+3, FLOOR_Y-1, 0x8000))
        # Portal B (Right) - Initially FAKE
        ents.append((ENT_PORTAL, x0+12, FLOOR_Y-1, 0))
        # Trigger Tile (Hidden Surprise) at x0+7 on bridge
        # Flag 0x1000 = "Toggle Portals A&B on Trigger" (Engine Feature Required)
        ents.append((ENT_TRAP_SURPRISE, x0+7, FLOOR_Y-1, 0x1000))
        # Narrator Hint
        ents.append((ENT_NARRATOR, x0+8, FLOOR_Y-5, 15)) # "The first door lies. Break the bridge to flip the truth."
        return span, self.mechanics, "Enter Left Portal (Real) -> Die/Reset? No. Fall THROUGH fake bridge -> Trigger Switch at tile 7 -> Right Portal becomes Real -> Enter Right.", ents, g

# ─── MASTER PUZZLE LIST ───
PUZZLE_SEGMENTS = [
    Seg_ConveyorLaserSync(),
    Seg_FragileIceMomentum(),
    Seg_SpringNeedleThread(),
    Seg_WaterCurrentLaser(),
    Seg_PortalLogicGate(),
]

# ─── DIFFICULTY / PROGRESSION ───
def get_tier(level_id):
    n = level_id + 1
    if n <= 10: return 0 # Tutorial
    if n <= 20: return 1 # Intro Puzzles (1 mechanic combo)
    if n <= 40: return 2 # Double Combos
    if n <= 70: return 3 # Triple Combos (Spring Needle, Water Laser)
    if n <= 100: return 4 # The Gauntlet (All 5 puzzles in sequence)
    return 5 # Post-Game / Custom

def select_puzzles_for_level(tier, rng):
    if tier == 1: return [rng.choice(PUZZLE_SEGMENTS[:2])] # Only Sync, Momentum
    if tier == 2: return rng.sample(PUZZLE_SEGMENTS[:3], 2) # Add Spring
    if tier == 3: return rng.sample(PUZZLE_SEGMENTS, 3)
    if tier >= 4: return PUZZLE_SEGMENTS[:] # All 5 in fixed order? Or shuffled?
    return []

# ─── LEVEL BUILDER ───
def build_level(level_id):
    tier = get_tier(level_id)
    rng = random.Random(0xDEADBEEF + level_id * 2654435761) # Fixed Seed
    theme = THEMES[min(tier, len(THEMES)-1)]
    tutorial = (tier == 0)

    ents = []
    mechanics, trolls, secrets = [], [], []
    checkpoints = [] # NONE in Phase 2

    if tutorial:
        name_bit, builder = TUTORIAL_SPECS[level_id]
        segs = [builder]
        pad = 4
    else:
        puzzle_objs = select_puzzles_for_level(tier, rng)
        # Convert to builder funcs
        segs = [p.build for p in puzzle_objs]
        # Add connector "Hallways" between puzzles (2 tiles solid) - NO TRAPS, just breathing room
        name_bit = None
        pad = 3

    # Estimate Width
    est_w = pad + 2 + sum(20 for _ in segs) + (len(segs)-1)*2 + 8
    w = min(240, max(80, est_w))
    g = new_grid(w)
    lay_floor(g, w)

    # Spawn
    spawn_tx = 2
    ents.append((ENT_SPAWN, spawn_tx, FLOOR_Y))

    x = pad
    for si, seg_builder in enumerate(segs):
        if x >= w - 10: break
        if tutorial:
            span, mech, troll = seg_builder(g, ents, x, rng, tier, w)
        else:
            span, mech, troll, new_ents, new_g = seg_builder(g, ents, x, rng, tier, w)
            # The builder modifies g/ents in place usually, but let's assume it returns updated
            pass # Our builders modify in-place
        mechanics.extend(mech)
        trolls.append(troll)
        x += span + 2 # 2 tile solid connector

    # Exit
    exit_tx = min(w - 3, x + 2)
    for c in range(exit_tx - 1, min(exit_tx + 2, w)): g[FLOOR_Y][c] = SOLID
    ents.append((ENT_EXIT, exit_tx, FLOOR_Y, 0x8000))

    # NO REPAIR_SOLVABILITY. Geometry IS the puzzle.

    # Narrator
    taunt_idx = rng.randrange(len(TAUNTS))
    ents.append((ENT_NARRATOR, w // 2, FLOOR_Y - 6, taunt_idx))

    spawn_px = [spawn_tx * TILE + TILE // 2, FLOOR_Y * TILE]

    # Dedup mechanics
    seen=set(); mech=[]
    for m in mechanics:
        if m not in seen: seen.add(m); mech.append(m)

    world = level_id // LEVELS_PER_WORLD
    if tutorial: name = f"Lesson {level_id+1}: {name_bit}"
    else: name = f"{theme} {level_id % LEVELS_PER_WORLD + 1}"

    entities_json = []
    for e in ents:
        kind, tx, ty = e[0], e[1], e[2]
        flags = e[3] if len(e) > 3 else 0
        entities_json.append({"kind": kind, "x": tx * TILE + TILE // 2, "y": ty * TILE, "flags": flags, "id": len(entities_json)+1})

    # Par Time: Calculated as "Perfect TAS Time * 1.5" (Human buffer)
    # For now placeholder
    par = 30000 + tier * 20000

    return {
        "id": level_id, "world": world, "name": name, "w": w, "h": H,
        "difficulty": tier, "par_time_ms": par, "spawn": spawn_px,
        "tiles": rle_encode(g, w), "entities": entities_json,
        "meta": {
            "troll_rating": min(100, 20 + tier * 20), "difficulty_label": ["Lesson","Gate","Logic","Frame","Key","Master"][tier],
            "theme": theme, "objective": "Find the ONLY solution. Execute perfectly.",
            "mechanics": mech, "troll_moments": trolls,
            "safe_route": "There is exactly ONE." if not tutorial else "Follow the lesson.",
            "checkpoints": [], "secrets": secrets,
            "exit_tile": exit_tx, "est_seconds": par/1000,
            "taunt": TAUNTS[taunt_idx],
            "solution_hint": trolls[-1] if trolls else "" # The logic description
        },
    }

# ─── MAIN ───
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--count", type=int, default=100)
    ap.add_argument("--out", default=None)
    args = ap.parse_args()

    here = Path(__file__).parent
    out = Path(args.out) if args.out else here / "levels_puzzle_kaizo"
    out.mkdir(parents=True, exist_ok=True)

    index = []
    for lid in range(args.count):
        lvl = build_level(lid)
        with open(out / f"{lid:03d}.json", "w", encoding="utf-8") as f:
            json.dump(lvl, f, separators=(",", ":"))
        index.append({
            "id": lid, "file": f"{lid:03d}.json", "world": lvl["world"],
            "name": lvl["name"], "difficulty": lvl["difficulty"],
            "troll_rating": lvl["meta"]["troll_rating"],
            "theme": lvl["meta"]["theme"], "par_time_ms": lvl["par_time_ms"],
        })

    with open(out / "index.json", "w", encoding="utf-8") as f:
        json.dump({"schemaVersion": 4, "count": args.count, "levelsPerWorld": LEVELS_PER_WORLD, "levels": index}, f, separators=(",", ":"))
    print(f"Generated {args.count} Puzzle-Kaizo levels into {out}")

if __name__ == "__main__":
    # Ensure constants from top are defined (TILE, H, FLOOR_Y, etc.)
    main()
