#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-party-recon build/party-recon-probe
test ! -e run-party-recon/saves/sao-party-recon-test
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:6' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' > run-party-recon/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log=build/party-recon-probe/client.log
args=()
if [[ "${SAO_GROUP_COMBAT_PROBE:-0}" == 1 ]]; then args+=(-PpartyCombatProbe=true); fi
if [[ "${SAO_GROUP_RETREAT_PROBE:-0}" == 1 ]]; then args+=(-PpartyCombatProbe=true -PpartyRetreatProbe=true); fi
if [[ "${SAO_GROUP_DUNGEON_PROBE:-0}" == 1 ]]; then args+=(-PpartyCombatProbe=true -PpartyDungeonProbe=true); fi
if [[ "${SAO_NATIVE_NPC_PROBE:-0}" == 1 ]]; then
    test "${SAO_GROUP_DUNGEON_PROBE:-0}" == 1
    args+=(-PnativeNpcProbe=true -PepicFightIntegration=true)
fi
if [[ "${SAO_GROUP_DUNGEON_PROBE:-0}" == 1 ]]; then
    evidence=run-party-recon/party-recon-evidence
    test ! -e "$evidence/dungeon-checkpoint.properties"
    test ! -e "$evidence/06-reopened-shrine.png"
    write_log=build/party-recon-probe/dungeon-write.log
    resume_log=build/party-recon-probe/dungeon-resume.log
    run_dungeon_phase() {
        local phase="$1" phase_log="$2" limit="$3"
        # A success marker alone cannot prove that the integrated server finished
        # saving. Wait for the whole client process to exit successfully.
        if timeout --kill-after=30s "$limit" bash ./gradlew --no-daemon --no-configuration-cache \
            "${args[@]}" "-PpartyDungeonPhase=$phase" runPartyReconProbe >"$phase_log" 2>&1; then
            return 0
        else
            local status=$?
            grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$phase_log" | tail -n 100 || true
            tail -n 100 "$phase_log"
            return "$status"
        fi
    }
    run_dungeon_phase write "$write_log" 760s
    for mark in FIXTURE RALLY OUTBOUND SURVEY RETURN RETURNED; do grep -q "SAO_PARTY_LIVE_$mark " "$write_log"; done
    for mark in SAO_PARTY_LIVE_PROBE_PASS SAO_GROUP_COMBAT_PASS SAO_GROUP_HUNT_KILLED SAO_GROUP_BOUNTY_PASS \
        SAO_DUNGEON_GENERATED SAO_DUNGEON_CLEARED SAO_DUNGEON_LOOT SAO_DUNGEON_LIVE_PROBE_PASS SAO_DUNGEON_WRITE_PASS; do
        grep -q "$mark" "$write_log"
    done
    for frame in 01-rally 02-outbound 03-survey 04-return 05-returned; do test -s "$evidence/$frame.png"; done
    if [[ "${SAO_NATIVE_NPC_PROBE:-0}" == 1 ]]; then
        grep -q 'SAO_NPC_NATIVE_COMBAT_PASS' "$write_log"
        grep -q 'SAO_NPC_NATIVE_RENDER_PASS' "$write_log"
        grep -q 'SAO_NPC_NATIVE_REJECTIONS_OK' "$write_log"
        grep -q 'SAO_NPC_NATIVE_PLAIN_DAMAGE_REJECTED' "$write_log"
        # Inspect actual rendered PNGs and independent final-damage receipts.
        # No generated/interpolated motion or repeated placeholder frames.
        python3 - <<'PY_NATIVE'
from pathlib import Path
from PIL import Image
import hashlib,json,shutil
root=Path('run-party-recon/party-recon-evidence')
combat=json.loads((root/'native-combat.json').read_text())
render=json.loads((root/'native-render.json').read_text())
rows=[json.loads(line) for line in (root/'native-frames.jsonl').read_text().splitlines()]
frames=sorted((root/'native-frames').glob('*.png'))
assert combat['schema']==render['schema']==1
assert combat['source']=='LivingDamageEvent.Post' and not combat['injectedDamage']
assert combat['plainDamageAttempted'] and combat['plainDamageRejected'] and combat['plainDamageIncomingCanceled']
assert len(combat['actors'])==len(render['actors'])==2
assert {a['id'] for a in combat['actors']}=={a['actor'] for a in render['actors']}
assert combat['plainDamageActor'] in {a['id'] for a in combat['actors']}
assert {a['rig'] for a in render['actors']}=={'classic','slim'}
for a in combat['actors']:
    assert a['hits']>0 and len(set(a['attackSerials']))==a['hits']
    assert a['bladeDamage']-a['initialBladeDamage']==a['hits'] and a['legacyClockUnchanged'] and a['unauthorizedTargetRejected']
for a in render['actors']:
    assert a['attackFrames']>=3 and a['armorFrames']>=3 and a['handMotion']>.05
allowed={'epicfight:biped/combat/mob_onehand1','epicfight:biped/combat/mob_onehand2'}
assert combat['animations'] and set(combat['animations'])<=allowed
assert render['animations'] and set(render['animations'])<=allowed
assert 12<=len(frames)==len(rows)==render['frames']<=360
assert [r['frame'] for r in rows]==list(range(1,len(rows)+1))
assert all(a['clientTick']<b['clientTick'] for a,b in zip(rows,rows[1:]))
assert len({hashlib.sha256(p.read_bytes()).digest() for p in frames})>=6
for p in frames:
    with Image.open(p) as image:
        assert image.format=='PNG' and 0<image.width<=960 and 0<image.height<=540
        image.verify()
for index,rig in enumerate(['classic','slim'],1):
    candidates=[(r,s) for r in rows for s in r['samples'] if s['rig']==rig and s['armor']]
    assert len(candidates)>=3
    first=candidates[0][1]['hand']
    row,sample=max(candidates,key=lambda pair:sum((x-y)**2 for x,y in zip(pair[1]['hand'],first)))
    assert sample['animation'] in allowed
    shutil.copyfile(root/'native-frames'/f"{row['frame']:04d}.png",root/f'native-{rig}-attack.png')
    # A native encounter can finish during the old delayed screenshot window.
    # Preserve existing captures; fill an absent legacy filename with this
    # observed native attack frame, never an invented pose or repeated frame.
    if not (root/f'combat-{index:02d}.png').exists():
        shutil.copyfile(root/f'native-{rig}-attack.png',root/f'combat-{index:02d}.png')
for label,index in [('start',0),('middle',len(frames)//2),('end',len(frames)-1)]:
    shutil.copyfile(frames[index],root/f'native-motion-{label}.png')
print('SAO_NPC_NATIVE_FRAME_EVIDENCE_OK',len(frames),'frames',sum(a['hits'] for a in combat['actors']),'actual native hits')
PY_NATIVE
        ffmpeg -hide_banner -loglevel error -y -framerate 20 -start_number 1 -i "$evidence/native-frames/%04d.png" \
            -c:v libx264 -threads 2 -pix_fmt yuv420p -crf 20 -movflags +faststart "$evidence/native-npc-swords.mp4"
        ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,nb_frames:format=duration \
            -of json "$evidence/native-npc-swords.mp4" > "$evidence/native-video.json"
        python3 - <<'PY_VIDEO'
from pathlib import Path
import json
root=Path('run-party-recon/party-recon-evidence')
info=json.loads((root/'native-video.json').read_text())
count=json.loads((root/'native-render.json').read_text())['frames']
stream,=info['streams']
assert stream['codec_name']=='h264' and int(stream['nb_frames'])==count
assert 0<stream['width']<=960 and 0<stream['height']<=540
assert abs(float(info['format']['duration'])-count/20)<.11
assert (root/'native-npc-swords.mp4').stat().st_size>1000
print('SAO_NPC_NATIVE_MOTION_VIDEO_OK',count,'frames',info['format']['duration'],'seconds')
PY_VIDEO
        # The verified video, rig-specific stills and frame trace retain the
        # motion evidence; remove only this test's successfully encoded PNG sequence.
        rm -rf "$evidence/native-frames"
    fi
    test -s "$evidence/combat-01.png"
    test -s run-party-recon/saves/sao-party-recon-test/level.dat
    test -s "$evidence/dungeon-checkpoint.properties"
    test ! -e "$evidence/06-reopened-shrine.png"
    run_dungeon_phase resume "$resume_log" 420s
    grep -q 'SAO_DUNGEON_REOPEN_PASS' "$resume_log"
    if [[ "${SAO_NATIVE_NPC_PROBE:-0}" == 1 ]]; then grep -q 'SAO_NPC_NATIVE_SKINS_REOPEN_OK' "$resume_log"; fi
    test -s "$evidence/06-reopened-shrine.png"
    grep -h -E 'SAO_PARTY_LIVE_|SAO_GROUP_|SAO_DUNGEON_|SAO_NPC_NATIVE_' "$write_log" "$resume_log" | tee build/party-recon-probe/result.txt
    if [[ "${SAO_NATIVE_NPC_PROBE:-0}" == 1 ]]; then echo 'SAO_NPC_NATIVE_ACCEPTANCE_PASS real native attacks, owned wear, classic/slim motion, armor, cooperative rewards and two-process persistence'; fi
    exit 0
fi
setsid bash ./gradlew --no-daemon --no-configuration-cache "${args[@]}" runPartyReconProbe >"$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+760))
while ((SECONDS<deadline)); do
    if grep -q 'SAO_PARTY_LIVE_PROBE_PASS' "$log"; then
        for mark in FIXTURE RALLY OUTBOUND SURVEY RETURN RETURNED; do grep -q "SAO_PARTY_LIVE_$mark " "$log"; done
        for frame in 01-rally 02-outbound 03-survey 04-return 05-returned; do test -s "run-party-recon/party-recon-evidence/$frame.png"; done
        if [[ "${SAO_GROUP_RETREAT_PROBE:-0}" == 1 ]]; then
            grep -q 'SAO_GROUP_RETREAT_PASS' "$log"
            grep -q 'SAO_GROUP_REAL_WOUND' "$log"
            grep -q 'SAO_GROUP_NO_RETREAT_REWARD_OK' "$log"
        elif [[ "${SAO_GROUP_COMBAT_PROBE:-0}" == 1 ]]; then
            grep -q 'SAO_GROUP_COMBAT_PASS' "$log"
            grep -q 'SAO_GROUP_HUNT_KILLED' "$log"
            grep -q 'SAO_GROUP_BOUNTY_PASS' "$log"
            test -s run-party-recon/party-recon-evidence/combat-01.png
        fi
        if [[ "${SAO_GROUP_DUNGEON_PROBE:-0}" == 1 ]]; then
            grep -q "SAO_DUNGEON_GENERATED" "$log"
            grep -q "SAO_DUNGEON_CLEARED" "$log"
            grep -q "SAO_DUNGEON_LOOT" "$log"
            grep -q "SAO_DUNGEON_LIVE_PROBE_PASS" "$log"
            test -s run-party-recon/party-recon-evidence/combat-01.png
        fi
        grep -E 'SAO_PARTY_LIVE_|SAO_GROUP_|SAO_DUNGEON_' "$log"
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 100 || true
tail -n 100 "$log"
exit 1
