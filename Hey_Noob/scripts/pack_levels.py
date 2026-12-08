#!/usr/bin/env python3
"""
pack_levels.py — build downloadable .hnpack archives + a server manifest.

Groups the generated JSON levels into per-world packs, zips them, computes each
pack's SHA-256, and writes a manifest.json compatible with the client's
ContentApi.Manifest.

Usage:
  python3 scripts/pack_levels.py [--levels DIR] [--out DIR] [--base-url URL]
"""

import argparse
import hashlib
import json
import os
import zipfile


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.abspath(os.path.join(here, ".."))
    ap = argparse.ArgumentParser()
    ap.add_argument("--levels", default=os.path.join(root, "app/src/main/assets/levels"))
    ap.add_argument("--out", default=os.path.join(root, "dist/packs"))
    ap.add_argument("--base-url", default="https://content.hey-noob.example/packs")
    ap.add_argument("--per-world", type=int, default=50)
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    index_path = os.path.join(args.levels, "index.json")
    with open(index_path) as f:
        index = json.load(f)

    levels = index["levels"]
    per = args.per_world
    worlds = {}
    for lv in levels:
        worlds.setdefault(lv["world"], []).append(lv)

    packs = []
    for world, items in sorted(worlds.items()):
        pack_id = f"world_{world + 1:02d}"
        pack_path = os.path.join(args.out, f"{pack_id}.hnpack")
        with zipfile.ZipFile(pack_path, "w", zipfile.ZIP_DEFLATED) as z:
            manifest = {"id": pack_id, "version": 1, "levels": [it["id"] for it in items]}
            for it in items:
                src = os.path.join(args.levels, it["file"])
                z.write(src, f"levels/{it['file']}")
            z.writestr("manifest.json", json.dumps(manifest))
        size = os.path.getsize(pack_path)
        digest = sha256_file(pack_path)
        packs.append({
            "id": pack_id,
            "title": f"World {world + 1}",
            "url": f"{args.base_url}/{pack_id}.hnpack",
            "sizeBytes": size,
            "sha256": digest,
            "version": 1,
            "kind": "levels",
            "premium": world >= 2,   # first two worlds free, rest premium-gated
        })

    manifest = {
        "schemaVersion": 1,
        "generatedAtMs": 0,
        "packs": packs,
    }
    with open(os.path.join(args.out, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=2)

    print(f"Built {len(packs)} packs into {args.out}")
    for p in packs:
        print(f"  {p['id']}: {p['sizeBytes']} bytes, sha256={p['sha256'][:12]}...")


if __name__ == "__main__":
    main()
