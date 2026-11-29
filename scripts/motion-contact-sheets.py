#!/usr/bin/env python3
"""Build labeled evidence sheets from actual captured Minecraft frames.

No synthetic imagery. The file names encode the sampled game ticks.
A failed/missing sequence never masquerades as a successful capture.
"""
import argparse
import json
import os
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageOps

def font(size, bold=False):
    face = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    try:
        return ImageFont.truetype(face, size)
    except OSError:
        return ImageFont.load_default()

def label(name):
    return name.replace("-", " ").replace("_", " ").title()

def sheet(tiles, cols, path, title, subtitle, width=480):
    height = width * 9 // 16
    gap, margin, caption, header = 12, 16, 32, 88
    rows = (len(tiles) + cols - 1) // cols
    result = Image.new("RGB", (2 * margin + cols * width + (cols-1) * gap,
                       header + rows * (height+caption+gap) + margin), "#111b25")
    draw = ImageDraw.Draw(result)
    draw.text((margin, 10), title, font=font(23, True), fill="#f4f7fa")
    draw.text((margin, 43), subtitle, font=font(14), fill="#b8ccd8")
    for i, (p, title_text) in enumerate(tiles):
        x = margin + i % cols * (width+gap)
        y = header + i // cols * (height+caption+gap)
        with Image.open(p) as img:
            fitted = ImageOps.contain(img.convert("RGB"), (width, height), method=Image.Resampling.LANCZOS)
        draw.rectangle((x,y,x+width-1,y+height+caption-1), fill="#202e39")
        result.paste(fitted,(x+(width-fitted.width)//2,y+(height-fitted.height)//2))
        draw.text((x+8,y+height+7),title_text,font=font(14),fill="#f4f7fa")
    result.save(path, "JPEG", quality=90, optimize=True)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("evidence", type=Path)
    parser.add_argument("sequences", nargs="+")
    args = parser.parse_args()
    evidence = args.evidence
    out = evidence / "contact-sheets"
    out.mkdir(parents=True, exist_ok=True)
    build = os.environ.get("GITHUB_RUN_NUMBER", "local")
    title = f"SAO | Build {build}"
    subtitle = "Actual Minecraft captures | skill frames sampled after rendering"
    overview = []
    manifest = []
    for name in args.sequences:
        frames = sorted((evidence/"frames"/name).glob("*.png"))
        if len(frames) < 3 or not (evidence/"videos"/(name+".mp4")).is_file():
            raise RuntimeError(f"Missing verified motion evidence: {name}")
        # For sword skills prefer actual synchronized animation phases, not
        # idle ticks from the surrounding verification period.
        records = {}
        phase_path = evidence/"phase-samples"/(name+".jsonl")
        if phase_path.is_file():
            for line in phase_path.read_text(encoding="utf-8").splitlines():
                rec=json.loads(line)
                if rec["phase"] in ("link","windup","contact","follow-through"):
                    records[int(rec["tick"])]=rec
        active=[i for i,p in enumerate(frames) if int(p.stem) in records]
        if name.startswith("skill-"):
            if not active or not all(records[int(frames[i].stem)].get("render_sample") is True for i in active):
                raise RuntimeError(f"Missing post-render animation phase samples: {name}")
            # Do not accept a static framebuffer as a sword motion montage.
            import hashlib
            hashes={hashlib.sha256(frames[i].read_bytes()).digest() for i in active}
            if len(hashes)<3:
                raise RuntimeError(f"Fewer than three distinct rendered active frames: {name}")
        turns=[i for i in active if records[int(frames[i].stem)].get("turn_degrees") is not None
               and records[int(frames[i].stem)].get("root_rotation")]
        imported=any(records[int(frames[i].stem)].get("imported_clip") for i in active)
        if name in ("skill-horizontal_square","skill-tempest","skill-eclipse") and not turns and not imported:
            raise RuntimeError(f"Missing rendered turn sample: {name}")
        if imported and not all(records[int(frames[i].stem)].get("root_rotation") for i in active):
            raise RuntimeError(f"Missing actual imported root pose samples: {name}")
        sample_pool=active or list(range(len(frames)))
        indices=sorted({sample_pool[round(i*(len(sample_pool)-1)/5)] for i in range(6)})
        if turns:
            indices=sorted(set(indices)|{turns[len(turns)//2]})
        def frame_label(i):
            tick=int(frames[i].stem)
            r=records.get(tick)
            if r and "turn_degrees" in r:
                return f"Strike {r['strike']} | turn {r['turn_degrees']:.0f} deg | tick {tick}"
            return (f"Strike {r['strike']} | {r['phase']} | tick {tick}" if r else f"{label(name)} | tick {tick}")
        selected=[(frames[i],frame_label(i)) for i in indices]
        sheet(selected,3,out/(name+".jpg"),title+" | "+label(name),subtitle,384)
        # Two different moments per technique, rather than only its first clip frame.
        contact=[i for i in active if records[int(frames[i].stem)]["phase"]=="contact"]
        overview_pool=turns or contact or sample_pool
        for i in sorted({overview_pool[len(overview_pool)//3],overview_pool[2*len(overview_pool)//3]}):
            r=records.get(int(frames[i].stem))
            overview.append((frames[i],f"{label(name)} | S{r['strike']} {r['phase']}" if r else frame_label(i)))
        manifest.append({"sequence":name,"captured_frames":len(frames),"sample_rate_game_fps":20 if name.startswith("skill-") else 10,
                         "contact_sheet":"contact-sheets/"+name+".jpg","video":"videos/"+name+".mp4",
                         "sample_ticks":[int(frames[i].stem) for i in indices],
                         "active_phase_samples":len(active),
                         "contact_phase_samples":len(contact),
                         "turn_phase_samples":len(turns),
                         "post_render_skill_frames":name.startswith("skill-")})
    sheet(overview,2,out/"overview.jpg",title+" | Motion overview",subtitle)
    (out/"manifest.json").write_text(json.dumps({"build":build,"source":"Minecraft client framebuffer",
        "commit":os.environ.get("GITHUB_SHA","local"),"sequences":manifest},indent=2)+"\n",encoding="utf-8")

if __name__=="__main__":
    main()
