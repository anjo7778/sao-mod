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
    subtitle = "Actual Minecraft captures | sampled game ticks | visual review still required"
    overview = []
    manifest = []
    for name in args.sequences:
        frames = sorted((evidence/"frames"/name).glob("*.png"))
        if len(frames) < 3 or not (evidence/"videos"/(name+".mp4")).is_file():
            raise RuntimeError(f"Missing verified motion evidence: {name}")
        # Evenly spaced samples preserve windup, strike and recovery context.
        indices = sorted({round(i*(len(frames)-1)/5) for i in range(6)})
        selected = [(frames[i],f"{label(name)} | tick {int(frames[i].stem)}") for i in indices]
        sheet(selected,3,out/(name+".jpg"),title+" | "+label(name),subtitle,384)
        # Two different moments per technique, rather than only its first clip frame.
        for i in sorted({len(frames)//3,2*len(frames)//3}):
            overview.append((frames[i],f"{label(name)} | tick {int(frames[i].stem)}"))
        manifest.append({"sequence":name,"captured_frames":len(frames),"sample_rate_game_fps":10,
                         "contact_sheet":"contact-sheets/"+name+".jpg","video":"videos/"+name+".mp4",
                         "sample_ticks":[int(frames[i].stem) for i in indices]})
    sheet(overview,2,out/"overview.jpg",title+" | Motion overview",subtitle)
    (out/"manifest.json").write_text(json.dumps({"build":build,"source":"Minecraft client framebuffer",
        "commit":os.environ.get("GITHUB_SHA","local"),"sequences":manifest},indent=2)+"\n",encoding="utf-8")

if __name__=="__main__":
    main()
