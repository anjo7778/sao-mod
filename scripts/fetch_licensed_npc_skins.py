#!/usr/bin/env python3
"""Optional local acquisition from Mosaicary's published-skin API.
Only CC0 assets are imported automatically; no player-account scraping.
For larger collections contact the provider before bulk acquisition.
"""
import argparse
import json
import re
import time
from pathlib import Path
from urllib.request import urlopen, Request
from urllib.error import HTTPError
from urllib.parse import urlencode
from PIL import Image
from io import BytesIO
BASE = "https://mosaicary.com"
def fetch(path, limit):
    with urlopen(Request(BASE+path, headers={"User-Agent":"SAO-local-skin-import/1.0"}),timeout=20) as response:
        data=response.read(limit+1)
        if len(data)>limit:
            raise ValueError("response exceeds limit")
        return data
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("output",type=Path)
    p.add_argument("--limit",type=int,default=10,choices=range(1,21))
    args=p.parse_args()
    args.output.mkdir(parents=True,exist_ok=True)
    credits=args.output/"mosaicary-credits.json"
    entries=json.loads(credits.read_text()) if credits.exists() else []
    known={x["id"] for x in entries}
    downloaded=0
    for page in range(1,11):
        data=json.loads(fetch("/api/skins?"+urlencode({"source":"published","size":"64","sort":"popular","per":100,"page":page}),4*1024*1024))
        for skin in data.get("skins",[]):
            if downloaded>=args.limit: return
            sid=skin.get("id","")
            if not re.fullmatch(r"[0-9A-Za-z]{12}",sid) or sid in known or skin.get("found") or skin.get("license")!="cc0" or skin.get("category") not in ("boys","girls") or skin.get("arms") not in ("classic","slim") or skin.get("width")!=64 or skin.get("height")!=64: continue
            try:
                payload=fetch("/api/skins/"+sid+".png",8*1024*1024)
            except HTTPError as exc:
                if exc.code==429:
                    print("Provider rate limit reached; stopped.")
                    return
                raise
            with Image.open(BytesIO(payload)) as image:
                if image.format!="PNG" or image.size!=(64,64): continue
            dest=args.output/skin["arms"]/("mosaicary-"+sid+".png")
            dest.parent.mkdir(parents=True,exist_ok=True)
            if dest.exists(): continue
            dest.write_bytes(payload)
            entries.append({"id":sid,"name":skin.get("name"),"author":skin.get("author") or skin.get("publisher"),"license":"cc0","source":skin.get("page")})
            credits.write_text(json.dumps(entries,indent=2),encoding="utf-8")
            known.add(sid)
            downloaded+=1
            time.sleep(3)
        if page>=data.get("pages",0): break
    print(f"Downloaded {downloaded} eligible skins.")
if __name__=="__main__":
    main()
