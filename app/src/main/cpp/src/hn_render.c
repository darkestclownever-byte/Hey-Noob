/*
 * hn_render.c - CPU software renderer for the game world.
 *
 * Draws: background gradient, tiles (solid/hazard/ice/fragile/fake/hidden),
 * entities (exits, fake exits, checkpoints, coins, enemies, traps) and the
 * player, all relative to the camera. Output is RGBA8888.
 */
#include "hn_render.h"
#include "hn_level.h"
#include "hn_entity.h"
#include "hn_player.h"
#include "hn_camera.h"
#include "hn_math.h"

#include <string.h>
#include <math.h>

static uint32_t g_fb[HN_RENDER_W * HN_RENDER_H];

/* 0xAARRGGBB helpers packed as little-endian RGBA bytes for GL_RGBA upload. */
static inline uint32_t rgba(uint8_t r, uint8_t g, uint8_t b) {
    return (uint32_t)0xFF000000u | ((uint32_t)b << 16) | ((uint32_t)g << 8) | (uint32_t)r;
}

static void clear_gradient(int32_t theme_id) {
    /* Cosmetic only -- top/bottom gradient colors per shop theme. IDs match
     * ThemeCatalog's order on the Kotlin side (0=default .. 9=void). */
    uint8_t r0, g0, b0, r1, g1, b1;
    switch (theme_id) {
        case 1: r0=42; g0=20; b0=54; r1=18; g1=10; b1=28; break; /* neon_dusk */
        case 2: r0=18; g0=30; b0=48; r1=8;  g1=16; b1=26; break; /* frostbite */
        case 3: r0=22; g0=34; b0=16; r1=12; g1=18; b1=10; break; /* toxic_waste */
        case 4: r0=48; g0=14; b0=16; r1=20; g1=8;  b1=10; break; /* blood_moon */
        case 5: r0=54; g0=36; b0=14; r1=26; g1=16; b1=10; break; /* golden_hour */
        case 6: r0=8;  g0=8;  b0=22; r1=2;  g1=2;  b1=10; break; /* deep_space */
        case 7: r0=44; g0=14; b0=44; r1=14; g1=8;  b1=32; break; /* retro_wave */
        case 8: r0=50; g0=18; b0=10; r1=22; g1=8;  b1=6;  break; /* volcanic */
        case 9: r0=4;  g0=4;  b0=6;  r1=0;  g1=0;  b1=0;  break; /* void */
        default: r0=26; g0=23; b0=38; r1=14; g1=11; b1=22; break; /* default/Midnight */
    }
    for (int y = 0; y < HN_RENDER_H; ++y) {
        float t = (float)y / (float)HN_RENDER_H;
        uint8_t r = (uint8_t)(r0 * (1 - t) + r1 * t);
        uint8_t g = (uint8_t)(g0 * (1 - t) + g1 * t);
        uint8_t b = (uint8_t)(b0 * (1 - t) + b1 * t);
        uint32_t c = rgba(r, g, b);
        uint32_t *row = &g_fb[y * HN_RENDER_W];
        for (int x = 0; x < HN_RENDER_W; ++x) row[x] = c;
    }
}

static void fill_rect(int x0, int y0, int w, int h, uint32_t c) {
    if (x0 < 0) { w += x0; x0 = 0; }
    if (y0 < 0) { h += y0; y0 = 0; }
    if (x0 + w > HN_RENDER_W) w = HN_RENDER_W - x0;
    if (y0 + h > HN_RENDER_H) h = HN_RENDER_H - y0;
    if (w <= 0 || h <= 0) return;
    for (int y = 0; y < h; ++y) {
        uint32_t *row = &g_fb[(y0 + y) * HN_RENDER_W + x0];
        for (int x = 0; x < w; ++x) row[x] = c;
    }
}

static void fill_rect_border(int x0, int y0, int w, int h, uint32_t fill, uint32_t border) {
    fill_rect(x0, y0, w, h, border);
    fill_rect(x0 + 1, y0 + 1, w - 2, h - 2, fill);
}

static void fill_circle(int cx, int cy, int r, uint32_t c) {
    if (r <= 0) return;
    for (int y = -r; y <= r; ++y) {
        int py = cy + y;
        if (py < 0 || py >= HN_RENDER_H) continue;
        int span = (int)(sqrtf((float)(r * r - y * y)) + 0.5f);
        int x0 = cx - span, x1 = cx + span;
        if (x0 < 0) x0 = 0;
        if (x1 >= HN_RENDER_W) x1 = HN_RENDER_W - 1;
        uint32_t *row = &g_fb[py * HN_RENDER_W];
        for (int x = x0; x <= x1; ++x) row[x] = c;
    }
}

/* Rounded rectangle (corners clipped by a radius). */
static void fill_round_rect(int x0, int y0, int w, int h, int rad, uint32_t c) {
    if (rad * 2 > w) rad = w / 2;
    if (rad * 2 > h) rad = h / 2;
    fill_rect(x0 + rad, y0, w - 2 * rad, h, c);
    fill_rect(x0, y0 + rad, w, h - 2 * rad, c);
    fill_circle(x0 + rad, y0 + rad, rad, c);
    fill_circle(x0 + w - rad - 1, y0 + rad, rad, c);
    fill_circle(x0 + rad, y0 + h - rad - 1, rad, c);
    fill_circle(x0 + w - rad - 1, y0 + h - rad - 1, rad, c);
}

/* Upward triangle spike inside [x0,y0,w,h]. */
static void draw_spike(int x0, int y0, int w, int h, uint32_t c, uint32_t outline) {
    int apex = x0 + w / 2;
    for (int y = 0; y < h; ++y) {
        int py = y0 + h - 1 - y;
        if (py < 0 || py >= HN_RENDER_H) continue;
        int half = (w / 2) * (h - 1 - y) / (h > 1 ? (h - 1) : 1);
        int lx = apex - half, rx = apex + half;
        if (lx < 0) lx = 0;
        if (rx >= HN_RENDER_W) rx = HN_RENDER_W - 1;
        uint32_t *row = &g_fb[py * HN_RENDER_W];
        for (int x = lx; x <= rx; ++x) row[x] = c;
        if (lx >= 0 && lx < HN_RENDER_W) row[lx] = outline;
        if (rx >= 0 && rx < HN_RENDER_W) row[rx] = outline;
    }
}

/* World -> screen using camera, plus a scale so tiles are a comfortable size. */
typedef struct { float ox, oy, scale; } view_t;

static view_t make_view(hn_game *g) {
    view_t v;
    /* Fit ~11 tiles vertically in landscape (shows ~19 tiles wide). */
    v.scale = (float)HN_RENDER_H / (11.0f * HN_TILE_SIZE_PX);
    v.ox = (g->camera.pos.x + g->camera.shake_offset.x);
    v.oy = (g->camera.pos.y + g->camera.shake_offset.y);
    return v;
}

static inline int sx(const view_t *v, float wx) { return (int)((wx - v->ox) * v->scale); }
static inline int sy(const view_t *v, float wy) { return (int)((wy - v->oy) * v->scale); }
static inline int sl(const view_t *v, float len) { return (int)(len * v->scale); }

static uint32_t tile_color(uint8_t t) {
    switch (t) {
        case HN_TILE_SOLID:   return rgba(94, 53, 177);
        case HN_TILE_HAZARD:  return rgba(224, 49, 49);
        case HN_TILE_ICE:     return rgba(120, 200, 230);
        case HN_TILE_BOUNCE:  return rgba(0, 229, 160);
        case HN_TILE_FRAGILE: return rgba(150, 110, 60);
        case HN_TILE_FAKE:    return rgba(94, 53, 177);   /* looks solid */
        case HN_TILE_HIDDEN:  return 0;                   /* invisible */
        case HN_TILE_LADDER:  return rgba(160, 130, 90);
        case HN_TILE_CONVEYOR_L:
        case HN_TILE_CONVEYOR_R: return rgba(90, 90, 130);
        case HN_TILE_WATER:   return rgba(40, 90, 160);
        default: return 0;
    }
}

static void draw_tiles(hn_game *g, const view_t *v) {
    hn_level *l = g->level;
    if (!l) return;
    int ts = sl(v, HN_TILE_SIZE_PX);
    if (ts < 1) ts = 1;

    /* Only iterate tiles near the view for performance. */
    int tx0 = (int)(v->ox / HN_TILE_SIZE_PX) - 1;
    int ty0 = (int)(v->oy / HN_TILE_SIZE_PX) - 1;
    int tx1 = tx0 + (HN_RENDER_W / ts) + 3;
    int ty1 = ty0 + (HN_RENDER_H / ts) + 3;
    if (tx0 < 0) tx0 = 0;
    if (ty0 < 0) ty0 = 0;
    if (tx1 > l->tile_w) tx1 = l->tile_w;
    if (ty1 > l->tile_h) ty1 = l->tile_h;

    uint32_t border = rgba(31, 27, 46);
    (void)border; /* retained for palette reference; tiles now render borderless */
    for (int ty = ty0; ty < ty1; ++ty) {
        for (int tx = tx0; tx < tx1; ++tx) {
            uint8_t t = hn_level_get_tile(l, tx, ty);
            if (t == HN_TILE_EMPTY || t == HN_TILE_HIDDEN) continue;
            uint32_t c = tile_color(t);
            if (!c) continue;
            int px = sx(v, tx * HN_TILE_SIZE_PX);
            int py = sy(v, ty * HN_TILE_SIZE_PX);
            /* Width/height are measured to the NEXT tile's rounded edge (not a
             * fixed `ts`). Because sx()/sy() truncate each edge independently,
             * a fixed width can leave a 1px gap between neighbours — this makes
             * every tile end exactly where the next one begins: no seams. */
            int pw = sx(v, (tx + 1) * HN_TILE_SIZE_PX) - px;
            int ph = sy(v, (ty + 1) * HN_TILE_SIZE_PX) - py;
            if (pw < 1) pw = 1;
            if (ph < 1) ph = 1;
            if (t == HN_TILE_HAZARD) {
                /* metal base + two sharp spikes */
                fill_rect(px, py + ph - ph / 4, pw, ph / 4, rgba(90, 30, 30));
                draw_spike(px, py, pw / 2, ph, c, rgba(92, 10, 10));
                draw_spike(px + pw / 2, py, pw - pw / 2, ph, c, rgba(92, 10, 10));
            } else {
                /* Seamless terrain: fill the whole tile edge-to-edge (no
                 * per-tile border) so adjacent blocks read as one solid mass.
                 * We only draw a subtle edge on FACES that are exposed to open
                 * space, giving depth without slicing the ground into squares. */
                fill_rect(px, py, pw, ph, c);
                uint8_t above = hn_level_get_tile(l, tx, ty - 1);
                uint8_t below = hn_level_get_tile(l, tx, ty + 1);
                uint8_t left  = hn_level_get_tile(l, tx - 1, ty);
                uint8_t right = hn_level_get_tile(l, tx + 1, ty);
                int edge = ph / 8 + 1;
                if (t == HN_TILE_SOLID || t == HN_TILE_FRAGILE || t == HN_TILE_FAKE) {
                    uint32_t hi = rgba(150, 110, 220);   /* lit top      */
                    uint32_t sh = rgba(60, 38, 110);     /* shaded sides */
                    if (above == HN_TILE_EMPTY || above == HN_TILE_HIDDEN)
                        fill_rect(px, py, pw, edge, hi);
                    if (below == HN_TILE_EMPTY || below == HN_TILE_HIDDEN)
                        fill_rect(px, py + ph - edge, pw, edge, sh);
                    if (left == HN_TILE_EMPTY || left == HN_TILE_HIDDEN)
                        fill_rect(px, py, edge, ph, sh);
                    if (right == HN_TILE_EMPTY || right == HN_TILE_HIDDEN)
                        fill_rect(px + pw - edge, py, edge, ph, sh);
                }
            }
        }
    }
}

static void draw_entities(hn_game *g, const view_t *v) {
    hn_entity_world *ew = &g->entities;
    for (int i = 0; i < ew->count; ++i) {
        hn_entity *e = &ew->pool[i];
        if (e->state == HN_ESTATE_DEAD) continue;
        int w = sl(v, e->size.x > 0 ? e->size.x : HN_TILE_SIZE_PX * 0.8f);
        int h = sl(v, e->size.y > 0 ? e->size.y : HN_TILE_SIZE_PX * 0.8f);
        int px = sx(v, e->pos.x) - w / 2;
        int py = sy(v, e->pos.y) - h;
        uint32_t border = rgba(31, 27, 46);
        switch (e->kind) {
            case HN_ENT_EXIT_REAL: {
                /* A proper gate: two pillars, an arch, a glowing portal. */
                int gw = w * 2, gh = h * 2;
                int gx = px - w / 2, gy = py - h;
                uint32_t stone = rgba(210, 180, 70);
                uint32_t glow = rgba(120, 240, 180);
                int pillar = gw / 5;
                fill_rect_border(gx, gy, pillar, gh, stone, border);
                fill_rect_border(gx + gw - pillar, gy, pillar, gh, stone, border);
                fill_round_rect(gx, gy, gw, gh / 3, gh / 6, stone);      /* arch top */
                fill_rect(gx + pillar, gy + gh / 4, gw - 2 * pillar, gh - gh / 4, glow);
                fill_rect(gx + pillar + 2, gy + gh / 4 + 2, gw - 2 * pillar - 4, gh - gh / 4 - 2, rgba(60, 200, 150));
                break;
            }
            case HN_ENT_EXIT_FAKE: {
                /* Looks like a gate but cracked + purple: a trap. */
                int gw = w * 2, gh = h * 2;
                int gx = px - w / 2, gy = py - h;
                uint32_t stone = rgba(150, 60, 170);
                int pillar = gw / 5;
                fill_rect_border(gx, gy, pillar, gh, stone, border);
                fill_rect_border(gx + gw - pillar, gy, pillar, gh, stone, border);
                fill_round_rect(gx, gy, gw, gh / 3, gh / 6, stone);
                fill_rect(gx + pillar, gy + gh / 4, gw - 2 * pillar, gh - gh / 4, rgba(90, 30, 110));
                /* crack */
                for (int k = 0; k < gh - gh/4; k += 3)
                    fill_rect(gx + gw/2 + ((k/3)&1 ? 1 : -1)*2, gy + gh/4 + k, 2, 2, rgba(20,10,25));
                break;
            }
            case HN_ENT_CHECKPOINT:
                fill_rect(px + w/2 - 1, py - h/3, 3, h + h/3, border);
                fill_rect_border(px + w/2, py - h/3, w/2, h/3,
                                 e->state == HN_ESTATE_TRIGGERED ? rgba(81,207,102) : rgba(120,120,140),
                                 border);
                break;
            case HN_ENT_COIN: {
                int ccx = px + w / 2, ccy = py + h / 2;
                int cr = (w < h ? w : h) / 3;
                if (cr < 3) cr = 3;
                fill_circle(ccx, ccy, cr, border);
                fill_circle(ccx, ccy, cr - 1, rgba(255, 212, 59));
                fill_circle(ccx, ccy, cr / 2, rgba(255, 233, 140));
                break;
            }
            case HN_ENT_ENEMY_WALKER:
            case HN_ENT_ENEMY_FLYER:
            case HN_ENT_ENEMY_SHOOTER: {
                uint32_t ec = e->kind == HN_ENT_ENEMY_WALKER ? rgba(220, 60, 60)
                            : e->kind == HN_ENT_ENEMY_FLYER  ? rgba(200, 90, 200)
                                                             : rgba(230, 120, 40);
                int cx = px + w / 2;
                fill_round_rect(px, py, w, h, w / 4, border);
                fill_round_rect(px + 1, py + 1, w - 2, h - 2, w / 4, ec);
                /* angry white eyes with pupils */
                int er = w / 6; if (er < 2) er = 2;
                fill_circle(cx - w / 5, py + h / 2, er, rgba(255, 255, 255));
                fill_circle(cx + w / 5, py + h / 2, er, rgba(255, 255, 255));
                fill_circle(cx - w / 5, py + h / 2, er / 2 + 1, border);
                fill_circle(cx + w / 5, py + h / 2, er / 2 + 1, border);
                /* spiky top */
                draw_spike(px + 1, py - h / 5, w / 3, h / 4, ec, border);
                draw_spike(px + w - w / 3 - 1, py - h / 5, w / 3, h / 4, ec, border);
                if (e->kind == HN_ENT_ENEMY_FLYER) {
                    /* wings */
                    fill_rect(px - w / 3, py + h / 3, w / 3, 2, rgba(230, 200, 240));
                    fill_rect(px + w, py + h / 3, w / 3, 2, rgba(230, 200, 240));
                }
                break;
            }
            case HN_ENT_TRAP_SURPRISE:
                /* Hidden until triggered; show faint outline only when active. */
                if (e->state == HN_ESTATE_TRIGGERED)
                    fill_rect_border(px, py, w, h, rgba(224, 49, 49), border);
                break;
            case HN_ENT_TRAP_LASER: {
                /* Emitter box + a beam that glows red only while firing. */
                fill_rect_border(px - w/2, py - h, w, h, rgba(120, 120, 140), border);
                int bx = sx(v, e->hitbox.x);
                int by = sy(v, e->hitbox.y);
                int bw = sl(v, e->hitbox.w);
                int bh = sl(v, e->hitbox.h);
                uint32_t beam = e->active ? rgba(255, 60, 60) : rgba(90, 40, 40);
                fill_rect(bx, by, bw < 1 ? 1 : bw, bh, beam);
                break;
            }
            case HN_ENT_TRAP_CRUSH: {
                int cxp = sx(v, e->hitbox.x);
                int cyp = sy(v, e->hitbox.y);
                int cwp = sl(v, e->hitbox.w);
                int chp = sl(v, e->hitbox.h);
                fill_rect_border(cxp, cyp, cwp, chp,
                                 e->active ? rgba(200, 40, 40) : rgba(150, 90, 90), border);
                break;
            }
            case HN_ENT_TRAP_DROP:
                fill_rect_border(px - w/2, py, w, h,
                                 e->active ? rgba(200, 40, 40) : rgba(140, 100, 60), border);
                break;
            case HN_ENT_PROJECTILE:
                fill_circle(sx(v, e->pos.x), sy(v, e->pos.y),
                            (sl(v, e->size.x) / 2) < 2 ? 2 : sl(v, e->size.x) / 2,
                            rgba(255, 180, 40));
                break;
            default:
                break;
        }
    }
}

/* Cosmetic-only shop accessory drawn above the cap. IDs match HatCatalog's
 * order on the Kotlin side (0=none .. 9=devil_horns). Purely visual, no
 * gameplay effect. Every shape gets a light outline so it stays visible
 * against any of the shop's background themes, including dark ones. */
/* Sample the player's position into the trail history ring buffer every few
 * frames (not every frame -- that would blob the dots together at normal
 * run speed). Runs even when trail_id is 0 so the history is warm the
 * instant a player equips a trail mid-run instead of needing a fresh level
 * load. */
static void update_trail_history(hn_game *g) {
    if ((g->trail_sample_counter++ % 3) != 0) return;
    hn_v2 center = hn_v2_make(
        g->player.body.pos.x + g->player.body.box.w * 0.5f,
        g->player.body.pos.y + g->player.body.box.h * 0.5f
    );
    g->trail_hist[g->trail_head] = center;
    g->trail_head = (g->trail_head + 1) % HN_TRAIL_HISTORY;
    if (g->trail_filled < HN_TRAIL_HISTORY) g->trail_filled++;
}

/* Cosmetic only -- draws a shrinking trail of dots behind the player using
 * the equipped shop trail's color. IDs match TrailCatalog's order on the
 * Kotlin side (0=none .. 9=architect_ink). No alpha channel is used
 * anywhere else in this renderer, so "fading" is simulated by shrinking
 * radius with age rather than blending -- consistent with the rest of the
 * software rasterizer's style. */
static void draw_trail(hn_game *g, const view_t *v) {
    if (g->trail_id <= 0 || g->trail_filled <= 1) return;
    uint32_t color;
    switch (g->trail_id) {
        case 1: color = rgba(180, 150, 110); break; /* dust */
        case 2: color = rgba(255, 240, 180); break; /* sparkle */
        case 3: color = rgba(140, 200, 255); break; /* bubbles */
        case 4: color = rgba(255, 120, 40);  break; /* flame */
        case 5: color = rgba(150, 220, 255); break; /* frost */
        case 6: color = rgba(0, 255, 180);   break; /* static */
        case 7: color = rgba(120, 0, 180);   break; /* void */
        case 8: color = rgba(255, 210, 60);  break; /* rainbow (base tone) */
        case 9: color = rgba(60, 40, 80);    break; /* architect_ink */
        default: color = rgba(255, 255, 255); break;
    }
    int baseR = sl(v, g->player.body.box.w) / 4;
    if (baseR < 2) baseR = 2;
    for (int age = 1; age < g->trail_filled; ++age) {
        int idx = ((g->trail_head - 1 - age) % HN_TRAIL_HISTORY + HN_TRAIL_HISTORY) % HN_TRAIL_HISTORY;
        int r = baseR - (baseR * age) / g->trail_filled;
        if (r < 1) continue;
        uint32_t dot_color = color;
        if (g->trail_id == 8) {
            /* Rainbow: cycle hue by age instead of a single fixed color. */
            static const uint32_t rainbow[6] = {
                0xFFFF3B30u, 0xFFFF9500u, 0xFFFFCC00u,
                0xFF34C759u, 0xFF007AFFu, 0xFFAF52DEu
            };
            dot_color = rainbow[age % 6];
        }
        hn_v2 pos = g->trail_hist[idx];
        fill_circle(sx(v, pos.x), sy(v, pos.y), r, dot_color);
    }
}

static void draw_hat(int32_t hat_id, int px, int py, int w, int h) {
    if (hat_id <= 0) return;
    int topY = py - h / 6;
    uint32_t outline = rgba(240, 240, 250);
    switch (hat_id) {
        case 1: /* party_hat */
            draw_spike(px + w / 6, topY - h / 4, w * 2 / 3, h / 3, rgba(255, 64, 160), outline);
            fill_circle(px + w / 2, topY - h / 4, w / 10, rgba(255, 214, 10));
            break;
        case 2: /* crown */
            fill_rect_border(px + w / 6, topY, w * 2 / 3, h / 6, rgba(255, 215, 0), outline);
            fill_rect(px + w / 6, topY - h / 8, w / 8, h / 8, rgba(255, 215, 0));
            fill_rect(px + w / 2 - w / 16, topY - h / 6, w / 8, h / 6, rgba(255, 215, 0));
            fill_rect(px + w * 5 / 6 - w / 8, topY - h / 8, w / 8, h / 8, rgba(255, 215, 0));
            break;
        case 3: /* wizard_hat */
            draw_spike(px, topY - h / 2, w, h / 2, rgba(120, 60, 200), outline);
            fill_rect_border(px - w / 12, topY, w + w / 6, h / 8, rgba(80, 34, 150), outline);
            break;
        case 4: /* halo */
            fill_round_rect(px + w / 8, topY - h / 3, w * 3 / 4, h / 10, h / 20, rgba(255, 245, 180));
            break;
        case 5: /* headphones */
            fill_round_rect(px - w / 10, topY - h / 6, w + w / 5, h / 8, h / 16, rgba(60, 60, 72));
            fill_circle(px - w / 10, py + h / 3, w / 8, rgba(255, 90, 140));
            fill_circle(px + w + w / 10 - w / 8, py + h / 3, w / 8, rgba(255, 90, 140));
            break;
        case 6: /* bandana */
            fill_rect_border(px, py + h / 8, w, h / 6, rgba(230, 60, 60), outline);
            break;
        case 7: /* top_hat */
            fill_rect_border(px - w / 12, topY - h / 3, w + w / 6, h / 10, rgba(60, 60, 72), outline);
            fill_rect_border(px + w / 8, topY - h * 2 / 3, w * 3 / 4, h / 2, rgba(60, 60, 72), outline);
            break;
        case 8: /* flower_crown */
            fill_rect(px + w / 8, topY, w * 3 / 4, h / 10, rgba(110, 190, 85));
            fill_circle(px + w / 4, topY + h / 20, w / 12, rgba(255, 140, 200));
            fill_circle(px + w / 2, topY + h / 20, w / 12, rgba(255, 214, 10));
            fill_circle(px + w * 3 / 4, topY + h / 20, w / 12, rgba(255, 140, 200));
            break;
        case 9: /* devil_horns */
            draw_spike(px + w / 8, topY - h / 5, w / 5, h / 4, rgba(220, 30, 30), outline);
            draw_spike(px + w * 5 / 8, topY - h / 5, w / 5, h / 4, rgba(220, 30, 30), outline);
            break;
        default: break;
    }
}

static void draw_player(hn_game *g, const view_t *v) {
    hn_player *p = &g->player;
    int w = sl(v, p->body.box.w);
    int h = sl(v, p->body.box.h);
    int px = sx(v, p->body.pos.x);
    int py = sy(v, p->body.pos.y);
    /* Cosmetic-only palette per equipped shop skin. IDs match SkinCatalog's
     * order on the Kotlin side (0=default .. 9=architect). Gameplay,
     * hitboxes, and physics are identical for every skin -- purely visual. */
    uint32_t body, cap;
    switch (g->skin_id) {
        case 1: body = rgba(194, 154, 108); cap = rgba(139, 101, 63);  break; /* cardboard_box */
        case 2: body = rgba(255, 127, 14);  cap = rgba(255, 255, 255); break; /* traffic_cone */
        case 3: body = rgba(255, 214, 10);  cap = rgba(255, 167, 38);  break; /* rubber_duck */
        case 4: body = rgba(225, 230, 240); cap = rgba(200, 210, 225); break; /* ghost */
        case 5: body = rgba(255, 215, 0);   cap = rgba(218, 165, 32);  break; /* golden_noob */
        case 6: body = rgba(0, 229, 255);   cap = rgba(255, 0, 229);   break; /* glitch */
        case 7: body = rgba(180, 210, 60);  cap = rgba(60, 80, 30);    break; /* troll_face */
        case 8: body = rgba(110, 160, 230); cap = rgba(210, 214, 220); break; /* noob_prime */
        case 9: body = rgba(180, 60, 60);   cap = rgba(35, 32, 40);    break; /* architect */
        default: body = rgba(255, 204, 77); cap = rgba(124, 77, 255);  break; /* default */
    }
    if (p->state == HN_PST_DYING || p->state == HN_PST_HURT) body = rgba(255, 110, 90);
    uint32_t outline = rgba(31, 27, 46);
    /* blink during invulnerability */
    if (p->invuln_t > 0.0f && ((int)(p->invuln_t * 20.0f) & 1)) return;

    int cx = px + w / 2;
    /* rounded body */
    fill_round_rect(px, py, w, h, w / 3, outline);
    fill_round_rect(px + 1, py + 1, w - 2, h - 2, w / 3, body);
    /* little cap */
    fill_round_rect(px + 1, py, w - 2, h / 4, w / 4, cap);
    draw_hat(g->hat_id, px, py, w, h);

    int facing = p->facing >= 0 ? 1 : -1;
    int eyeY = py + h / 2;
    int eOff = w / 5;
    int er = w / 6; if (er < 2) er = 2;
    /* eye whites */
    fill_circle(cx - eOff, eyeY, er, rgba(255, 255, 255));
    fill_circle(cx + eOff, eyeY, er, rgba(255, 255, 255));
    /* pupils look in facing direction */
    int pr = er / 2; if (pr < 1) pr = 1;
    fill_circle(cx - eOff + facing * pr, eyeY, pr, outline);
    fill_circle(cx + eOff + facing * pr, eyeY, pr, outline);
    /* mouth: smile normally, frown when hurt/dying */
    int my = py + h - h / 4;
    if (p->state == HN_PST_DYING || p->state == HN_PST_HURT) {
        fill_rect(cx - w / 6, my, w / 3, 2, outline);
    } else {
        fill_rect(cx - w / 6, my, w / 3, 2, outline);
        fill_rect(cx - w / 6, my + 2, 2, 1, outline);
        fill_rect(cx + w / 6 - 2, my + 2, 2, 1, outline);
    }
}

const uint8_t *hn_render_frame(hn_game *g, int32_t *out_w, int32_t *out_h, int32_t *out_stride) {
    if (out_w) *out_w = HN_RENDER_W;
    if (out_h) *out_h = HN_RENDER_H;
    if (out_stride) *out_stride = HN_RENDER_W * 4;

    clear_gradient(g ? g->theme_id : 0);
    if (g && g->level && g->level->tiles &&
        g->level->tile_w > 0 && g->level->tile_h > 0 &&
        g->state == HN_GS_PLAYING) {
        view_t v = make_view(g);
        draw_tiles(g, &v);
        if (g->entities.pool) draw_entities(g, &v);
        update_trail_history(g);
        draw_trail(g, &v);
        draw_player(g, &v);
    }
    return (const uint8_t *)g_fb;
}