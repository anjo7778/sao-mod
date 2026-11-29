"""Disposable original synthetic Studio companion pack for the real client gate."""
import base64
import json
import struct
import sys
import zlib
import zipfile
from pathlib import Path
def png(size, pix):
    def chunk(tag, data):
        return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data)&0xffffffff)
    raw=b"".join(b"\x00"+bytes(c for x in range(size) for c in pix(x,y)) for y in range(size))
    return b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",size,size,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(raw,9))+chunk(b"IEND",b"")
def pixel(x,y):
    u,v=x//2,y//2
    if 8<=u<16 and 8<=v<16:
        if 12<=v<14 and (9<=u<11 or 13<=u<15): return (55,45,45,255)
        return (218,183,155,255)
    if 40<=u<48 and 8<=v<16:return (64,39,47,255) if v<10 else (0,0,0,0)
    if (v<16 and u<32) or (16<=v<32 and u<56) or (48<=v<64 and 16<=u<48):
        return (48+x%5,59+y%7,77,255)
    return (111,49,60,255) if (u+v)%7==0 else (0,0,0,0)
def data(b):return "data:image/png;base64,"+base64.b64encode(b).decode()
skin=png(128,pixel)
def mouth_pixel(x,y):
    if 22<=x<26 and 29<=y<31:
        return (110,44,58,255) if y==29 else (55,23,35,255)
    return pixel(x,y)
speech=png(128,mouth_pixel)
normal=png(64,lambda x,y:(186,128,237,255))
project=json.dumps({"schema":"hd-skin-studio","version":2,"mode":"cinematic","sourcePNG":data(skin),"normalPNG":data(normal),
    "eyeCalibration":{"boxes":[[.125,.5,.25,.25],[.625,.5,.25,.25]],"tones":[[.25,.85],[.75,.85]]},
    "settings":{"body":"slim","layers":True,"relief":True,"connectedLayers":True,"depth":".35","bodyContour":True,"chestProjection":".35",
    "faceOn":True,"blink":True,"eyeMode":"painted","eyeLayer":"base","gradeOn":True,"contrast":"1.05","hairStyle":"long","hairAuto":True,"pbr":True,"normalStrength":".65","cape":True,"wind":".4"}})
target=Path(sys.argv[1]);target.parent.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(target,"w",compression=zipfile.ZIP_DEFLATED) as z:
    z.writestr("pack.mcmeta",json.dumps({"pack":{"pack_format":34,"description":"Disposable SAO Studio NPC acceptance fixture"}}))
    for i in range(32):
        base=f"assets/sao/textures/npc/pool/{i:02}"
        z.writestr(base+".png",skin)
        z.writestr(base+".appearance.json",project)
        z.writestr(base+".speech.png",speech)
