#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-epic-fight build/epic-fight-probe
test ! -e run-epic-fight/saves/sao-epic-fight-test
# Disposable local framebuffer capture request for actual menu input evidence.
mkdir -p run-epic-fight/mts-local-capture
python3 - <<'PY_CAPTURE'
import json,time
from pathlib import Path
p=Path("run-epic-fight/mts-local-capture/request.json")
p.write_text(json.dumps({"schema":1,"session":"0123456789abcdef0123456789abcdef","expires":int(time.time())+600,"clips":True}))
PY_CAPTURE
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:6' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' > run-epic-fight/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log=build/epic-fight-probe/client.log
setsid bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true runEpicFightProbe >"$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+900))
while ((SECONDS<deadline)); do
    if grep -q 'SAO_EF_PROBE_PASS' "$log"; then
        for mark in PARKOUR_STACK_OK HD_SKIN_OK SKIN_RELIEF_OK APPEARANCE_OK OWNER_OK CAMERA_PRESETS_OK WALK_OK RUN_OK ATTACK_OK RETIRED_SKILL_INTENTS_OK WEAPON_DAGGER_OK WEAPON_LONGSWORD_OK WEAPON_GREATSWORD_OK WEAPON_SPEAR_OK MENU_OK MENU_GESTURE_OK MODE_TOGGLE_OK GUARD_PARRY_OK HELD_GUARD_OK GUARD_RELEASE_OK CAPTURE_DRAINED_OK; do
            grep -q "SAO_EF_$mark" "$log"
        done
        grep -q 'SAO_EF_HD_SKIN_OK resolution=1024' "$log"
        out=run-epic-fight/epic-fight-probe
        for frame in defense-timed-parry defense-held-block 05-epic-fight-first-person-action 06-epic-fight-sao-menu; do test -s "$out/$frame.png"; done
        mkdir -p "$out/videos" "$out/motion-stills"
        for name in native-sword native-steel_dagger native-steel_longsword native-steel_greatsword native-steel_spear menu-first-person menu-third-person; do
            dir="$out/frames/$name"
            mapfile -t frames < <(find "$dir" -maxdepth 1 -name '*.png' -type f | sort)
            n=${#frames[@]}
            test "$n" -ge 3
            fps=20
            [[ "$name" != menu-* ]] || fps=10
            ffmpeg -hide_banner -loglevel error -y -framerate "$fps" -pattern_type glob -i "$dir/*.png" \
                -vf 'scale=960:-2' -c:v libx264 -threads 2 -pix_fmt yuv420p -crf 22 -movflags +faststart "$out/videos/$name.mp4"
            test -s "$out/videos/$name.mp4"
            cp "${frames[0]}" "$out/motion-stills/$name-start.png"
            cp "${frames[n/2]}" "$out/motion-stills/$name-middle.png"
            cp "${frames[n-1]}" "$out/motion-stills/$name-end.png"
        done
        # Preserve bounded recorder evidence even if its validation fails.
        cp -r run-epic-fight/mts-local-capture/sessions/0123456789abcdef0123456789abcdef "$out/local-studio-evidence"
        # Inspect real framebuffer files and ordinary menu input trace.
        /usr/bin/python3 - <<'PY_CAPTURE'
from pathlib import Path
from PIL import Image
import json
root=Path("run-epic-fight/mts-local-capture")
sid="0123456789abcdef0123456789abcdef"
folder=root/"sessions"/sid
status=json.loads((folder/"status.json").read_text())
assert status["session"]==sid and status["schema"]==1 and status["pid"]>0
assert (folder/"active.lock").stat().st_size==1 and not (root/"request.json").exists()
clips=sorted(folder.glob("clip-??-*"))
# Nearby menu actions intentionally extend the same capture window.
assert 1<=len(clips)<=12
frames=[p for c in clips for p in c.glob("frame-*.png")]
assert 3<=len(frames)<=480
assert sum(p.stat().st_size for p in frames)<=64*1024*1024
for p in frames:
    with Image.open(p) as im:
        assert im.format=="PNG" and 0<im.width<=960 and im.height>0
        im.verify()
events=[json.loads(line) for line in (folder/"actions.jsonl").read_text().splitlines()]
assert events and len(events)<=4096 and all(e["schema"]==1 for e in events)
by_id={}
for e in events:
    by_id.setdefault(e["id"],[]).append(e)
def has(v,stage,code):
    return any(e["stage"]==stage and e["code"]==code for e in v)
menus=[v for v in by_id.values() if v[0]["code"]=="menu" and
       has(v,"client","menu_opened") and has(v,"visual","menu_gesture_rendered") and
       has(v,"visual","menu_rendered")]
assert len(menus)>=2,"First- and third-person menu input must reach real rendering"
assert all(has(v,"capture","linked") for v in menus),"Both menu actions must link to captured frames"
assert any(e["stage"]=="capture" and e["code"]=="linked" for e in events)
print("SAO_NATIVE_MENU_CAPTURE_OK",len(clips),len(frames),len(menus))
for p in Path("run-epic-fight/epic-fight-probe").glob("*.png"):
    with Image.open(p) as im:
        im.verify()
PY_CAPTURE
        rm -rf "$out/frames"
        grep 'SAO_EF_' "$log"
        echo 'SAO_EF_NATIVE_MOTION_CAPTURE_OK'
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 80 | cut -c1-500 || true
tail -n 80 "$log" | cut -c1-500
exit 1
