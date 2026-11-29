#!/usr/bin/env bash
set -euo pipefail
python3 scripts/verify-native-sword-assets.py
mkdir -p run-epic-fight build/epic-fight-probe
test ! -e run-epic-fight/saves/sao-epic-fight-test
# Explicit disposable Studio launch fixture. Production clients only activate
# from a one-use, expiring local request.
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
        for mark in PARKOUR_STACK_OK HD_SKIN_OK SKIN_RELIEF_OK APPEARANCE_OK OWNER_OK WALK_OK RUN_OK ATTACK_OK SKILL_HORIZONTAL_OK CHOREOGRAPHY_HORIZONTAL_OK STANCE_HORIZONTAL_OK SKILL_SLANT_OK CHOREOGRAPHY_SLANT_OK STANCE_SLANT_OK SKILL_VERTICAL_OK CHOREOGRAPHY_VERTICAL_OK STANCE_VERTICAL_OK SKILL_SONIC_LEAP_OK CHOREOGRAPHY_SONIC_LEAP_OK STANCE_SONIC_LEAP_OK LEAP_BLOCKED_OK SKILL_PROGRESSION_OK SKILL_HORIZONTAL_SQUARE_OK CHOREOGRAPHY_HORIZONTAL_SQUARE_OK STANCE_HORIZONTAL_SQUARE_OK SKILL_VERTICAL_SQUARE_OK CHOREOGRAPHY_VERTICAL_SQUARE_OK STANCE_VERTICAL_SQUARE_OK SKILL_TWIN_FANG_OK CHOREOGRAPHY_TWIN_FANG_OK STANCE_TWIN_FANG_OK SKILL_CROSS_SLASH_OK CHOREOGRAPHY_CROSS_SLASH_OK STANCE_CROSS_SLASH_OK SKILL_TEMPEST_OK CHOREOGRAPHY_TEMPEST_OK STANCE_TEMPEST_OK SKILL_RISING_ARC_OK CHOREOGRAPHY_RISING_ARC_OK STANCE_RISING_ARC_OK SKILL_STARFALL_OK CHOREOGRAPHY_STARFALL_OK STANCE_STARFALL_OK SKILL_ECLIPSE_OK CHOREOGRAPHY_ECLIPSE_OK STANCE_ECLIPSE_OK CHAIN_INTERRUPT_OK WEAPON_DAGGER_OK WEAPON_LONGSWORD_OK WEAPON_GREATSWORD_OK WEAPON_SPEAR_OK MENU_OK MENU_GESTURE_OK MODE_TOGGLE_OK DEVELOPER_TEST_OK CREATIVE_NO_TARGET_OK PHYSICAL_X_OK; do grep -q "SAO_EF_$mark" "$log"; done
        for skill in HORIZONTAL SLANT VERTICAL SONIC_LEAP; do grep -q "SAO_NATIVE_AUTHORED_${skill}_OK strike=1" "$log"; done
        for skill in HORIZONTAL_SQUARE VERTICAL_SQUARE; do
            for strike in 1 2 3 4; do grep -q "SAO_NATIVE_AUTHORED_${skill}_OK strike=$strike" "$log"; done
            grep -q "SAO_EF_${skill}_REAL_COMBO_FOOTWORK_OK" "$log"
        done
        for skill in HORIZONTAL SLANT VERTICAL; do grep -q "SAO_EF_${skill}_REAL_FOOTWORK_OK" "$log"; done
        if [[ -f animation-library/baseline/accepted-assets.zip || -n "${ORG_GRADLE_PROJECT_importedMotionAssets:-}" ]]; then
            count=$(grep 'SAO_IMPORTED_COMBAT_LOADED ' "$log" | sed -E 's/.*SAO_IMPORTED_COMBAT_LOADED //' | sort -u | wc -l)
            # The imported dash is quarantined after a real collider miss;
            # paid Leap must retain the existing authored fallback instead.
            test "$count" -eq 33
            grep -q 'SAO_NATIVE_AUTHORED_SONIC_LEAP_OK' "$log"
            for skill in HORIZONTAL SLANT VERTICAL HORIZONTAL_SQUARE VERTICAL_SQUARE TWIN_FANG CROSS_SLASH TEMPEST RISING_ARC STARFALL ECLIPSE; do
                grep -q "SAO_EF_${skill}_IMPORTED_REAL_FOOTWORK_OK" "$log"
            done
        fi
        grep -q 'SAO_EF_CAPTURE_DRAINED_OK' "$log"
        for mark in GUARD_PARRY_OK HELD_GUARD_OK GUARD_RELEASE_OK CONNECT_QUEUED SKILL_CONNECT_OK RADIAL_GAMEPLAY_OK; do grep -q "SAO_EF_$mark" "$log"; done
        if [[ "${SAO_PHYSICAL_WHEEL_PROBE:-0}" == 1 ]]; then
            grep -q 'SAO_EF_RADIAL_X11_POINTER_OK' "$log"
            printf '%s\n' 'Radial raw X11 pointer delivery: automated PASS.'
        else
            grep -q 'SAO_EF_RADIAL_INPUT_ADAPTER_OK' "$log"
            grep -q 'SAO_EF_RADIAL_ADAPTER_GAMEPLAY_OK' "$log"
            printf '%s\n' 'Radial raw pointer delivery: MANUAL OWNER ACCEPTANCE (G502/F10, reported 2026-11-29); virtual X11 pointer not asserted in this run. Input adapter, actual rendering, F10 release and paid hit required.'
        fi
        for frame in defense-timed-parry defense-held-block skill-connect-slant radial-neutral radial-horizontal-selected radial-horizontal-attack; do test -s "run-epic-fight/epic-fight-probe/$frame.png"; done
        grep -q 'SAO_EF_HD_SKIN_OK resolution=1024' "$log"
        grep -q 'SAO_EF_CLIP_PRELOAD_OK count=34' "$log"
        grep 'SAO_EF_' "$log"
        grep -q 'SAO_LOCAL_CAPTURE_CLIP .*source=post_render' "$log"
        # Captured Minecraft frame sequences, not generated/synthetic artwork.
        out=run-epic-fight/epic-fight-probe
        mkdir -p "$out/videos" "$out/motion-stills"
        for name in skill-horizontal skill-slant skill-vertical skill-sonic_leap skill-horizontal_square skill-vertical_square skill-twin_fang skill-cross_slash skill-tempest skill-rising_arc skill-starfall skill-eclipse menu-first-person menu-third-person developer-dummy-hit developer-no-target-x developer-square-preview; do
            dir="$out/frames/$name"
            mapfile -t frames < <(find "$dir" -maxdepth 1 -name '*.png' -type f | sort)
            n=${#frames[@]}
            test "$n" -ge 3
            fps=10
            [[ "$name" != skill-* ]] || fps=20
            ffmpeg -hide_banner -loglevel error -y -framerate "$fps" -pattern_type glob -i "$dir/*.png" \
                -vf 'scale=960:-2' -c:v libx264 -threads 2 -pix_fmt yuv420p -crf 22 -movflags +faststart "$out/videos/$name.mp4"
            test -s "$out/videos/$name.mp4"
            cp "${frames[0]}" "$out/motion-stills/$name-start.png"
            cp "${frames[n/2]}" "$out/motion-stills/$name-middle.png"
            cp "${frames[n-1]}" "$out/motion-stills/$name-end.png"
        done
        /usr/bin/python3 scripts/motion-contact-sheets.py "$out" skill-horizontal skill-slant skill-vertical skill-sonic_leap skill-horizontal_square skill-vertical_square skill-twin_fang skill-cross_slash skill-tempest skill-rising_arc skill-starfall skill-eclipse menu-first-person menu-third-person developer-dummy-hit developer-no-target-x developer-square-preview
        test -s "$out/contact-sheets/overview.jpg"
        echo 'SAO_EF_CONTACT_SHEETS_OK'
        # Keep the compressed clips and representative frames in successful evidence.
        rm -rf "$out/frames"
        echo 'SAO_EF_MOTION_CAPTURE_OK'
        # Verify actual Studio-compatible local framebuffer data, not merely
        # the existing probe's separate evidence.
        /usr/bin/python3 - <<'PY_CAPTURE'
from pathlib import Path
from PIL import Image
import json,os
root=Path("run-epic-fight/mts-local-capture")
sid="0123456789abcdef0123456789abcdef"
folder=root/"sessions"/sid
status=json.loads((folder/"status.json").read_text())
assert status["session"]==sid and status["schema"]==1 and status["pid"]>0
assert (folder/"active.lock").stat().st_size==1 and not (root/"request.json").exists()
clips=sorted(folder.glob("clip-??-*"))
assert 1<=len(clips)<=12
frames=[p for c in clips for p in c.glob("frame-*.png")]
assert len(frames)>=3 and len(frames)<=480
assert sum(p.stat().st_size for p in frames)<=64*1024*1024
assert sum(any(c.glob("frame-*.png")) for c in clips)>=8,"Capture budget should retain more actions"
used=0
for i,c in enumerate(clips):
    group=sorted(c.glob("frame-*.png"))
    clip_bytes=sum(p.stat().st_size for p in group)
    assert clip_bytes<=(64*1024*1024-used)//(12-i),"Fair clip allocation"
    used+=clip_bytes
    size=None
    for p in group:
        with Image.open(p) as im:
            assert im.format=="PNG" and 0<im.width<=960 and im.height>0
            assert size is None or size==im.size,"Fixed dimensions within a clip"
            size=im.size
            im.verify()
print("SAO_LOCAL_CAPTURE_OK",len(clips),len(frames))
trace=folder/"actions.jsonl"
assert trace.is_file() and 0<trace.stat().st_size<=2*1024*1024
events=[json.loads(line) for line in trace.read_text().splitlines()]
assert len(events)<=4096 and all(e["schema"]==1 for e in events)
by_id={}
for e in events:
    by_id.setdefault(e["id"],[]).append(e)
assert all(v[0]["stage"]=="input" for v in by_id.values())
def has(v,stage,code):
    return any(e["stage"]==stage and e["code"]==code for e in v)
assert any(v[0]["code"]=="skill" and has(v,"server","received") and
    any(e["stage"]=="server" and e["code"].startswith("rejected_") for e in v) for v in by_id.values()),"Actual rejected X-key input was not diagnosed"
assert any(v[0]["code"]=="skill" and has(v,"server","accepted_attack") and
    has(v,"visual","client_animation_observed") and has(v,"hit","confirmed") and
    has(v,"outcome","completed") for v in by_id.values()),"Real attack must link input, acceptance, observed animation, damage and completion"
assert any(v[0]["code"]=="skill" and has(v,"server","preview_accepted") and
    has(v,"visual","client_animation_observed") and has(v,"outcome","preview_completed") and
    not any(e["stage"]=="hit" for e in v) for v in by_id.values()),"Targetless preview must not be classified as damage"
assert any(v[0]["code"]=="menu" and has(v,"client","menu_opened") and
    has(v,"visual","menu_gesture_rendered") and has(v,"visual","menu_rendered") for v in by_id.values()),"Menu trace must include actual gesture and UI rendering"
assert any(e["stage"]=="capture" and e["code"]=="linked" for e in events),"Captured files must link to an action ID"
assert any(v[0]["code"]=="skill" and has(v,"client","rejected_menu_open") and not has(v,"server","received") for v in by_id.values()),"Physical X in an open menu must be reported without casting"
assert any(v[0]["code"]=="skill" and has(v,"client","test_x_shortcut") and has(v,"server","accepted_attack") and has(v,"outcome","completed") and len([e for e in v if e["stage"]=="hit"])==1 for v in by_id.values()),"Physical X with a saved remapped binding must reach real hit exactly once"
assert any(v[0]["code"]=="skill" and has(v,"client","test_x_shortcut") and has(v,"outcome","preview_completed") for v in by_id.values()),"Physical targetless X shortcut must complete actual preview"
assert any(v[0]["code"]=="skill" and has(v,"server","queued_skill_connect") and
    has(v,"server","connect_dispatched") and has(v,"server","accepted_attack") and
    has(v,"visual","client_animation_observed") and has(v,"outcome","completed") and
    len([e for e in v if e["stage"]=="hit" and e["code"]=="confirmed"])==1
    for v in by_id.values()),"Skill Connect must link the actual queued input to its paid animation and single confirmed hit"
print("SAO_LOCAL_ACTION_TRACE_OK",len(by_id),len(events))
PY_CAPTURE
        cp -r run-epic-fight/mts-local-capture/sessions/0123456789abcdef0123456789abcdef "$out/local-studio-evidence"
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 80 | cut -c1-500 || true
tail -n 80 "$log" | cut -c1-500
exit 1
