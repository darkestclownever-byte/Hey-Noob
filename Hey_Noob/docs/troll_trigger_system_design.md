# Hey! Noob — Data-Driven Trigger System — Technical Design v1

> Ye document Troll Design Bible v1.0 ko engine mein implement karne ki neev hai.
> Goal: 15 pressure-plate variants, 10 door types, 14 trap types, aur har "surprise"
> mechanic ko **naye enums ke bina** — ek generic emit → channel → react model se banana.

## 1. Core idea: Signal Channels (decoupling layer)

Emitter (jo condition detect karta hai) aur Actuator (jo effect deta hai) — dono
ek doosre ko directly nahi jaante. Beech mein **channels** hain (bas level-owned
state ki chhoti array).

```
[ EMITTER ] --writes--> [ CHANNEL n ] <--reads-- [ REACTION ]
 plate/switch/timer/       (int value +            door/gravity/trap/
 zone/key/sequence          pulse flag)            camera/narrator/tile
```

Ye decoupling teen cheezein deta hai:
1. Har Bible mechanic isi 3-part se banti hai (neeche mapping).
2. Level Lab editor sirf "wire A to B" hai — koi hardcoded logic nahi.
3. Validator channel-graph pe reason kar sakta hai (be-fair guarantee).

Level holds: `channels[HN_MAX_CHANNELS]` (start: 32). Har channel:
`{ int value; bool pulse; }`. value = latching state (door khula/band),
pulse = single-frame event (timer fired, key liya).

## 2. Emitters (conditions → channel write)

Har interactive entity optionally ek `emit` block rakhta hai:

| trigger        | kab emit karta hai                          | Bible use                    |
|----------------|---------------------------------------------|------------------------------|
| PLATE          | koi body (player/crate) tile-region pe weight| pressure plate               |
| SWITCH         | interact/touch pe toggle                    | switch puzzle                |
| KEY            | key collect hua                             | key/door, surprise           |
| ZONE           | player AABB zone ke andar                   | trigger zones                |
| TIMER          | level clock >= t (ya har t interval)        | time troll, timed door       |
| SEQUENCE       | plates sahi order mein dabe                 | sequence puzzle              |
| EXIT_REACH     | player real exit pe                         | "map flip" surprise          |
| ENEMY_DEAD     | tagged enemy mara                           | combat gates                 |

Modifiers (kisi bhi emitter pe): `NEGATE` (invisible/reverse logic),
`delay` (delayed plate), `once` (one-time), `filter` (weight/color plate).

emit_mode: `WHILE` (jab tak condition true), `TOGGLE`, `PULSE_ONCE`, `PULSE_REPEAT`.

## 3. Reactions (channel read → effect)

Har entity optionally ek `listen` block rakhta hai:

| react         | effect                                  | Bible use                       |
|---------------|-----------------------------------------|---------------------------------|
| DOOR_OPEN/CLOSE| door state                             | normal/timed/reverse/auto-close |
| TILE_SET      | tile ko reveal/hide/break/fake-flip     | hidden platform, breakable floor|
| PLATFORM_MOVE | entity ko move_to tak le jaana          | moving platform/wall, falling wall|
| GRAVITY_SET   | gravity vector badalna                  | gravity troll/puzzle            |
| TRAP_ARM/FIRE | trap FSM ko HIDDEN→ACTIVE dhakelna      | surprise spike, hidden spike    |
| CAMERA_FX     | zoom/rotate/shake                       | camera troll                    |
| NARRATOR_SHOW | text dikhana                            | mind-game ("Don't Move")        |
| TELEPORT      | player ko point pe bhejna               | portal puzzle                   |
| SPAWN/DESPAWN | entity on/off                           | fake objects, surprise          |

`invert` flag: channel=0 pe act kare (reverse door, "jump=death" logic).

## 4. Bible mechanics → is model mein mapping (proof it covers everything)

- **Timed door**: TIMER emit ch1 → DOOR_OPEN listen ch1.
- **Reverse mechanic (jump=death)**: ZONE emit + TRAP_FIRE with `invert` — jab
  player jump/move kare tab safe channel toot-ta hai.
- **Sequence puzzle**: 3 plates → SEQUENCE emit ch5 → DOOR_OPEN ch5.
- **Surprise (key liya → door gayab)**: KEY emit ch2 → DOOR_CLOSE+DESPAWN ch2.
- **Map flip on exit**: EXIT_REACH emit ch9 → GRAVITY_SET + CAMERA rotate + TILE_SET.
- **Memory/Trust (same switch safe L5, deadly L20)**: same SWITCH entity, sirf
  wiring alag — L20 mein switch ch ko TRAP_FIRE se joda gaya. Zero code diff.
- **Audio troll**: reaction ke saath ek `sound` field — door-open sound bajao par
  react=CLOSE. (Sound FIFO already hai.)

Sab bina naye enum ke. ✅

## 5. JSON schema (levels aise express karenge)

```json
{
  "channels": 8,
  "entities": [
    { "kind": "SWITCH", "x": 10, "y": 5, "emit": { "ch": 1, "mode": "toggle" } },
    { "kind": "DOOR",   "x": 20, "y": 5, "listen": { "ch": 1, "react": "open" } },
    { "kind": "PLATE",  "x": 8,  "y": 12,
      "emit": { "ch": 2, "mode": "while", "delay": 2.0, "filter": "weight" } },
    { "kind": "TRAP_SURPRISE", "x": 8, "y": 11,
      "listen": { "ch": 2, "react": "arm" } }
  ],
  "wires": [
    { "when": "timer", "at": 5.0, "ch": 3, "mode": "pulse" }
  ]
}
```

`emit`/`listen` optional — inke bina entity purani tarah static (backward compatible;
existing levels bina change ke chalenge).

## 6. Native / Kotlin split

- **Poori logic native mein** (single-threaded, GL thread). Kotlin gameplay logic
  ko chhuता nahi — determinism ke liye critical (Rule 1: no random).
- JSON parser already native hai; bas `emit`/`listen`/`wires`/`channels` keys add.
- **Determinism**: "random plate" = level-id se seeded PRNG, true random NAHI.
  Warna "ONE solution" toot jaata hai. (Bible ka "Random" isi tarah implement hoga.)
  **[LOCKED — user confirmed deterministic-per-level.]** Har level ka RNG seed =
  level-id (+ optional element index). Same level = same "random" har baar, har
  player ke liye. Player ko random lagega, engine ke liye 100% reproducible.
  True-random kahin use nahi hoga (Rule 1 guarantee).

## 7. Tick integration (order-independent = deterministic)

`hn_logic_step(level, player, entities, dt)` — har frame, tick_ai ke saath:

```
Phase A (evaluate):  saare emitters padho, NEXT channel buffer mein likho
Phase B (commit):    next buffer -> current channels (double-buffer swap)
Phase C (apply):     saare reactions current channels se apply karo
```

Double-buffer isliye taaki entity order se result na badle — validator aur replay
dono deterministic rahein.

## 8. Ye baaki slices ko kaise unlock karta hai

- **Adaptive Troll Memory**: ek naya emitter `ARCHETYPE(collector/cautious/...)`.
  Rule: archetype channels sirf OPTIONAL/psychological reactions se jud sakti hain,
  solution-path channels se KABHI nahi. (Validator enforce karega.)
- **Level Lab validator**: state = (player reachable cells × channel states).
  BFS/DFS over is graph se solvability prove hoti hai → impossible jump / soft-lock /
  unreachable exit auto-reject. Channel model isi ko tractable banata hai.

## 9. Pehla vertical slice (jab code karenge)

Ek test level jo teeno emitter-class aur teeno reaction-class prove kare:
1. SWITCH → DOOR_OPEN (basic latch)
2. PLATE (weight, 2s delay) → GRAVITY_SET (physics troll)
3. TIMER (5s) → TRAP_ARM (surprise reveal)

Files (est.): `hn_logic.h/.c` (naya), `hn_level.h` (emit/listen structs +
channels), `hn_level_json.c` (parse), `hn_game.c` (tick hook), `hn_render.c`
(channel-driven visual states).
