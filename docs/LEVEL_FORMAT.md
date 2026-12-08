# Hey! Noob — Level Format

Levels ship in two representations that share one schema:

* **JSON** (`.json`) — human-readable, used for authoring, DLC and daily
  challenges. Parsed by `hn_level_from_json` in the native engine.
* **Binary pack** (`.hnl` inside a `.hnpack` zip) — compact, integrity-checked,
  used for downloadable content and fast runtime loading via `hn_level_unpack`.

Both are interchangeable; the packer (`scripts/pack_levels.py`) converts JSON to
binary.

## JSON schema

```jsonc
{
  "id": 42,                 // globally unique level id (0-based)
  "world": 1,               // 0-based world index (50 levels per world)
  "name": "Trust Issues",   // display name
  "w": 64,                  // width in tiles
  "h": 22,                  // height in tiles
  "difficulty": 2,          // 0 easy .. 3 nightmare
  "par_time_ms": 45000,     // target completion time
  "spawn": [48, 640],       // player spawn in pixels (x,y), y = feet
  "tiles": "<rle>",         // run-length-encoded tile grid (see below)
  "entities": [
    { "kind": 2,  "x": 1980, "y": 640, "flags": 0, "id": 1 },  // real exit
    { "kind": 3,  "x": 900,  "y": 640, "flags": 0, "id": 2 },  // FAKE exit
    { "kind": 4,  "x": 600,  "y": 640, "flags": 0, "id": 3 },  // checkpoint
    { "kind": 33, "x": 800,  "y": 640, "flags": 0, "id": 4 }   // surprise trap
  ]
}
```

### Tile ids (`hn_tile` in `hn_level.h`)

| id | tile          | behaviour                                        |
|----|---------------|--------------------------------------------------|
| 0  | EMPTY         | passable                                         |
| 1  | SOLID         | blocks movement                                  |
| 2  | HAZARD        | kills on contact (spikes / lava)                 |
| 3  | ICE           | low friction                                     |
| 4  | BOUNCE        | launches the player upward                       |
| 5  | CONVEYOR_L    | pushes left                                      |
| 6  | CONVEYOR_R    | pushes right                                     |
| 7  | FRAGILE       | crumbles shortly after being stood on            |
| 8  | LADDER        | climbable                                        |
| 9  | WATER         | slows movement, altered gravity                  |
| 10 | FAKE          | looks solid, isn't (you fall through)            |
| 11 | HIDDEN        | invisible until the player is close; then solid  |

### Entity kinds (`hn_entity_kind`)

| id | entity            | notes                                        |
|----|-------------------|----------------------------------------------|
| 1  | PLAYER_SPAWN      | exactly one per level                        |
| 2  | EXIT_REAL         | the genuine level exit                       |
| 3  | EXIT_FAKE         | looks like an exit — kills you               |
| 4  | CHECKPOINT        | respawn point                                |
| 5  | COIN              | collectible                                  |
| 6  | KEY               | opens matching DOOR                          |
| 7  | DOOR              | needs a KEY                                  |
| 8  | SWITCH            | toggles mechanisms                           |
| 9  | PORTAL            | teleports                                    |
| 10 | SPRING            | vertical launch                              |
| 11 | CRATE             | pushable                                     |
| 20 | ENEMY_WALKER      | patrols, chases in aggro range               |
| 21 | ENEMY_FLYER       | sine-wave flight                             |
| 22 | ENEMY_SHOOTER     | ranged                                       |
| 30 | TRAP_DROP         | falling trap                                 |
| 31 | TRAP_LASER        | timed beam                                   |
| 32 | TRAP_CRUSH        | crusher                                      |
| 33 | TRAP_SURPRISE     | hidden until triggered — the signature trap  |
| 40 | NARRATOR          | shows a taunting message                     |

### Tile RLE

`tiles` is a compact run-length string: pairs of `count:tileId` separated by
`;`, row-major. Example: `40:0;24:1` = 40 empty tiles then 24 solid. A single
`*` means "fill the rest with 0". The packer expands this to the raw grid.

## Binary pack (`.hnl`)

`hn_level_pack` / `hn_level_unpack` write:

```
struct hn_level_hdr {  // little-endian
  char     magic[4];   // "HNLV"
  uint32   version;    // 1
  int32    w, h;
  uint32   difficulty;
  uint32   par_time_ms;
  uint32   entity_count;
  uint32   flags;
  char     name[64];
};
uint8   tiles[w*h];
hn_entity_desc entities[entity_count];
uint32  crc;           // FNV-1a over the preceding bytes
```

## Downloadable packs

A `.hnpack` is a zip containing:

```
manifest.json          // { "id", "version", "levels": [ids], "sha256" }
levels/000.hnl
levels/001.hnl
...
```

The server manifest (see `ContentApi`) references each `.hnpack` with its
SHA-256; the client verifies before extraction (`ArchiveExtractor`, Zip-Slip
safe).
