#!/usr/bin/env python3
"""Offline artwork/attribution/package checks, separate from graphical acceptance."""
import argparse
import hashlib
import json
import re
import zipfile
from pathlib import Path
from PIL import Image

REPO = Path(__file__).resolve().parents[1]
ASSETS = REPO / "src/main/resources/assets/sao"


def check(jar=None):
    index = ASSETS/"npc-skins/catalog.json"
    catalog = json.loads(index.read_text(encoding="utf-8"))
    assert catalog["schema"]==1
    slots, sources, hashes, paths = set(), set(), set(), set()
    rgba_bytes = 0
    models = set()
    credits = (ASSETS/"npc-skins/CREDITS.md").read_text(encoding="utf-8")
    assert credits==(REPO/"docs/NPC_SKIN_CREDITS.md").read_text(encoding="utf-8")
    for skin in catalog["skins"]:
        assert skin["model"] in ("classic","slim")
        models.add(skin["model"])
        slot = skin["slot"]
        assert 0<=slot<2048 and slot not in slots
        slots.add(slot)
        path = f"textures/npc/{'slim/' if skin['model']=='slim' else ''}shared/{slot:04}.png"
        assert skin["texture"]=="sao:"+path
        assert skin["source_id"] not in sources
        sources.add(skin["source_id"])
        for key in ("name","author","source","catalog","license_url","modifications"):
            assert isinstance(skin[key],str) and skin[key].strip()
        assert skin["source"].startswith("https://") and skin["catalog"].startswith("https://")
        assert skin["license"] in ("CC0-1.0","CC-BY-3.0","CC-BY-SA-3.0")
        assert (ASSETS/"npc-skins/licenses"/(skin["license"]+".txt")).stat().st_size>1000
        assert skin["author"] in credits and skin["source"] in credits
        assert re.fullmatch("[a-f0-9]{64}",skin["sha256_source"])
        file = ASSETS/path
        assert file.stat().st_size<=8*1024*1024
        with Image.open(file) as original:
            assert original.format=="PNG"
            w,h = original.size
            assert w==h and 64<=w<=1024 and w%64==0
            rgba = original.convert("RGBA")
        digest = hashlib.sha256(rgba.tobytes()).hexdigest()
        assert digest==skin["sha256_rgba"] and digest not in hashes
        hashes.add(digest)
        alpha = rgba.getchannel("A");scale=w//64
        for box in [(8,8,16,16),(20,20,28,32)]:
            assert alpha.crop(tuple(v*scale for v in box)).getextrema()[1]>=128
        paths.add(path);rgba_bytes+=w*h*4
    assert paths=={p.relative_to(ASSETS).as_posix() for p in (ASSETS/"textures/npc").rglob("*.png")}
    assert models=={"classic","slim"} and rgba_bytes<=128*1024*1024
    if jar:
        with zipfile.ZipFile(jar) as archive:
            for path in sorted(paths | {p.relative_to(ASSETS).as_posix() for p in (ASSETS/"npc-skins").rglob("*") if p.is_file()}):
                assert archive.read("assets/sao/"+path)==(ASSETS/path).read_bytes(),path
            assert not any("NpcSkinClientProbe" in p for p in archive.namelist())
    print(f"PASS: {len(paths)} distinct attributed skins, both explicit rigs, {rgba_bytes} base RGBA bytes"+("; JAR contents match" if jar else ""))


if __name__=="__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar",type=Path)
    check(parser.parse_args().jar)
