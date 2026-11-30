#!/usr/bin/env python3
"""Append locally obtained Minecraft skins to an SAO 1.21.1 resource pack.
No network access. Put classic PNGs under input/classic and slim PNGs under input/slim.
Requires Pillow. Existing assigned filenames are never replaced.
"""
import argparse
import hashlib
import json
from pathlib import Path
from PIL import Image

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("pack", type=Path)
    args = parser.parse_args()
    if not args.input.is_dir():
        parser.error("input must be an existing directory with classic/ or slim/ artwork")
    attribution = {}
    local_credits = args.input / "credits.json"
    if local_credits.exists():
        for entry in json.loads(local_credits.read_text(encoding="utf-8")):
            attribution[entry["source_file"]] = entry
    provider_credits = args.input / "mosaicary-credits.json"
    if provider_credits.exists():
        for entry in json.loads(provider_credits.read_text(encoding="utf-8")):
            for model in ("classic", "slim"):
                attribution[f"{model}/mosaicary-{entry['id']}.png"] = entry
    root = args.pack / "assets/sao/textures/npc"
    index = args.pack / "skin-import-index.json"
    if index.exists():
        records = json.loads(index.read_text(encoding="utf-8"))
    else:
        records = []
    seen = set()
    occupied = set()
    bundled = Path(__file__).resolve().parents[1] / "src/main/resources/assets/sao/npc-skins/catalog.json"
    if bundled.exists():
        for entry in json.loads(bundled.read_text(encoding="utf-8"))["skins"]:
            occupied.add(entry["slot"])
    for folder, model in [(root / "shared", "classic"), (root / "slim/shared", "slim")]:
        for p in folder.glob("*.png"):
            if p.stem.isdigit():
                occupied.add(int(p.stem))
            with Image.open(p) as image:
                rgba = image.convert("RGBA")
                seen.add((model, rgba.size, hashlib.sha256(rgba.tobytes()).hexdigest()))
    added = skipped = 0
    for model in ("classic", "slim"):
        for p in sorted((args.input / model).rglob("*")):
            if not p.is_file() or p.suffix.lower() != ".png":
                continue
            try:
                if p.stat().st_size > 8*1024*1024:
                    raise ValueError("file exceeds NPC limit")
                with Image.open(p) as image:
                    w,h = image.size
                    if image.format != "PNG" or w != h or not 64 <= w <= 1024 or w % 64:
                        raise ValueError("requires square 64-multiple PNG up to 1024")
                    rgba = image.convert("RGBA")
                scale = w//64
                alpha = rgba.getchannel("A")
                if any(alpha.crop(tuple(v*scale for v in box)).getextrema()[1] < 128 for box in [(8,8,16,16),(20,20,28,32)]):
                    raise ValueError("missing opaque face or torso")
                digest = hashlib.sha256(rgba.tobytes()).hexdigest()
                key = (model, rgba.size, digest)
                source_file = p.relative_to(args.input).as_posix()
                credit = attribution.get(source_file)
                if key in seen:
                    if credit:
                        for record in records:
                            if record["model"]==model and record["sha256_rgba"]==digest and not record.get("attribution"):
                                record["attribution"]=credit
                                record["license_review_required"]=False
                    skipped += 1
                    continue
                slot = next((i for i in range(2048) if i not in occupied), None)
                if slot is None:
                    raise ValueError("all shared slots occupied")
                folder = root / ("slim/shared" if model == "slim" else "shared")
                folder.mkdir(parents=True, exist_ok=True)
                target = folder / f"{slot:04d}.png"
                with target.open("xb") as out:
                    rgba.save(out, format="PNG")
                occupied.add(slot)
                seen.add(key)
                records.append({"slot":slot,"model":model,"source_file":source_file,"sha256_rgba":digest,
                                "attribution":credit,"license_review_required":credit is None})
                added += 1
            except (OSError, ValueError) as exc:
                print(f"Skipped {p.name}: {exc}")
                skipped += 1
    args.pack.mkdir(parents=True, exist_ok=True)
    metadata = args.pack / "pack.mcmeta"
    if not metadata.exists():
        metadata.write_text(json.dumps({"pack":{"pack_format":34,"description":"SAO local NPC skin library"}},indent=2),encoding="utf-8")
    index.write_text(json.dumps(records,indent=2),encoding="utf-8")
    notices = ["SAO local NPC artwork credits", "Keep the original artwork licenses; importing is not a permission grant.", ""]
    for record in records:
        credit = record.get("attribution")
        if credit:
            notices.append(f"{record['slot']:04d} {credit.get('name','Untitled')} - {credit.get('author','Unspecified')}; {credit.get('license','review required')}; {credit.get('source','source not supplied')}")
        else:
            notices.append(f"{record['slot']:04d} {record['source_file']}: owner must retain permission and credit records before sharing")
    (args.pack / "NPC_SKIN_CREDITS.txt").write_text("\n".join(notices)+"\n",encoding="utf-8")
    print(f"Imported {added}; skipped {skipped}; {len(occupied)} occupied or reserved slots.")

if __name__ == "__main__":
    main()
