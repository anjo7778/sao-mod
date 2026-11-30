#!/usr/bin/env python3
"""Reproduce reviewed, licensed skins using pinned source hashes and explicit rigs.
Cache raw sources outside src; no account requests and no catalog scraping.
Existing destination artwork is verified and never replaced.
"""
import argparse
import hashlib
import io
import json
import time
from pathlib import Path
from urllib.request import Request, urlopen
from PIL import Image
from npc_skin_uv import modern_classic, slim_arms

REPO = Path(__file__).resolve().parents[1]
ASSETS = REPO / "src/main/resources/assets/sao"


def rebuild(cache, output):
    if cache.resolve().is_relative_to((REPO/"src").resolve()):
        raise ValueError("Keep raw source PNGs outside src")
    records = json.loads((ASSETS/"npc-skins/catalog.json").read_text(encoding="utf-8"))["skins"]
    cache.mkdir(parents=True, exist_ok=True)
    written = verified = 0
    for skin in records:
        target = output / skin["texture"].removeprefix("sao:")
        if target.exists():
            with Image.open(target) as image:
                actual = hashlib.sha256(image.convert("RGBA").tobytes()).hexdigest()
            if actual != skin["sha256_rgba"]:
                raise ValueError(f"Existing appearance changed; refusing to overwrite {target}")
            verified += 1
            continue
        source = cache / ("character_" + skin["source_id"] + ".png")
        if not source.exists():
            request = Request(skin["source"], headers={"User-Agent":"SAO-reviewed-skin-import/1.0"})
            with urlopen(request, timeout=30) as response:
                payload = response.read(8*1024*1024+1)
            if len(payload)>8*1024*1024 or hashlib.sha256(payload).hexdigest()!=skin["sha256_source"]:
                raise ValueError(f"Source changed: {skin['source_id']}")
            source.write_bytes(payload)
            time.sleep(1)
        payload = source.read_bytes()
        if hashlib.sha256(payload).hexdigest()!=skin["sha256_source"]:
            raise ValueError(f"Invalid cached source: {source}")
        with Image.open(io.BytesIO(payload)) as original:
            result = modern_classic(original)
        if skin["model"]=="slim":
            result = slim_arms(result)
        if hashlib.sha256(result.tobytes()).hexdigest()!=skin["sha256_rgba"]:
            raise ValueError(f"UV conversion changed: {skin['source_id']}")
        target.parent.mkdir(parents=True, exist_ok=True)
        with target.open("xb") as stream:
            result.save(stream, format="PNG")
        written += 1
    print(f"PASS: {written} reproduced skins; {verified} existing appearances verified.")


if __name__=="__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cache", type=Path)
    parser.add_argument("--output", type=Path, default=ASSETS)
    args = parser.parse_args()
    rebuild(args.cache, args.output)
