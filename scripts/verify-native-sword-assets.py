#!/usr/bin/env python3
"""Check original native SAO attack assets before starting the real client.
No visual quality or actual gameplay claim is made by this structural test."""
from pathlib import Path
import hashlib
import json
import math

root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/sao/animmodels/animations/biped/combat"
joints = set("Root Thigh_R Leg_R Knee_R Thigh_L Leg_L Knee_L Torso Chest Head Shoulder_R Arm_R Hand_R Tool_R Elbow_R Shoulder_L Arm_L Hand_L Tool_L Elbow_L".split())
catalog = {
    "horizontal": [(.19,.43,.72)],
    "slant": [(.18,.40,.68)],
    "vertical": [(.23,.46,.77)],
    "sonic_leap": [(.22,.44,.72)],
    "horizontal_square": [(.13,.34,.58)]*3+[(.13,.34,.68)],
    "vertical_square": [(.14,.36,.61)]*3+[(.14,.36,.72)],
}
hashes = set()
clips = handoffs = keyframes = 0
for skill, strikes in catalog.items():
    previous = None
    for index, (windup, contact, duration) in enumerate(strikes):
        stem = skill + (f"_strike_{index+1}" if index else "") + "_authored"
        raw = (root / f"{stem}.json").read_bytes()
        digest = hashlib.sha256(raw).hexdigest()
        assert digest not in hashes, f"Duplicate native animation: {stem}"
        hashes.add(digest)
        clip = json.loads(raw)
        tracks = clip["animation"]
        assert clip["format"] == "attributes" and len(tracks) == 20
        assert {x["name"] for x in tracks} == joints
        time = tracks[0]["time"]
        assert time[0] == 0 and math.isclose(time[-1], duration, abs_tol=1e-6)
        assert all(math.isfinite(t) for t in time)
        assert all(b > a for a,b in zip(time,time[1:]))
        for marker in (windup, contact):
            assert any(math.isclose(t,marker,abs_tol=1e-6) for t in time), (stem,marker)
        for track in tracks:
            assert track["time"] == time and len(track["transform"]) == len(time)
            for f in track["transform"]:
                assert len(f["loc"]) == 3 and all(math.isfinite(v) for v in f["loc"])
                assert len(f["rot"]) == 4 and all(math.isfinite(v) for v in f["rot"])
                assert abs(math.hypot(*f["rot"])-1) <= 2e-6, stem
                assert f["sca"] == [1,1,1]
        current = {track["name"]: track["transform"] for track in tracks}
        if previous:
            for name in joints:
                a,b = previous[name][-1],current[name][0]
                assert math.dist(a["loc"],b["loc"]) <= 2e-6, (stem,name,"location")
                d = abs(sum(x*y for x,y in zip(a["rot"],b["rot"])))
                assert abs(1-d) <= 2e-6, (stem,name,"rotation")
            handoffs += 1
        previous = current
        clips += 1
        keyframes += len(time)*len(tracks)
assert clips == 12 and handoffs == 6
print(f"SAO_NATIVE_ASSET_STRUCTURE_OK clips={clips} handoffs={handoffs} joint_keyframes={keyframes}")
