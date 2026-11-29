#!/usr/bin/env python3
"""Development-only: derive bind transforms from a locally available Epic Fight JAR.
Requires numpy and scipy in the authoring environment, not in Minecraft.
No reference mesh, texture, or animation tracks are copied into SAO."""
import argparse
import json
from pathlib import Path
from zipfile import ZipFile
import numpy as np
from scipy.spatial.transform import Rotation

parser=argparse.ArgumentParser()
parser.add_argument("jar",type=Path)
parser.add_argument("output",type=Path)
args=parser.parse_args()
with ZipFile(args.jar) as archive:
    rig=json.loads(archive.read("assets/epicfight/animmodels/entity/biped.json"))["armature"]
out=[]
def walk(node,parent=None):
    matrix=np.array(node["transform"],dtype=float).reshape(4,4)
    if parent is None:
        conversion=np.eye(4)
        conversion[:3,:3]=Rotation.from_euler("x",-90,degrees=True).as_matrix()
        matrix=conversion@matrix
    q=Rotation.from_matrix(matrix[:3,:3]).as_quat()
    out.append([node["name"],parent,matrix[:3,3].round(6).tolist(),q[[3,0,1,2]].round(7).tolist()])
    for child in node["children"]:
        walk(child,node["name"])
walk(rig["hierarchy"][0])
assert len(out)==20 and [item[0] for item in out]==rig["joints"],"Unexpected compatible biped hierarchy"
args.output.write_text(json.dumps(out),encoding="utf-8")
