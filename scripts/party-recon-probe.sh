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
    for frame in 01-rally 02-outbound 03-survey 04-return 05-returned combat-01; do test -s "$evidence/$frame.png"; done
    test -s run-party-recon/saves/sao-party-recon-test/level.dat
    test -s "$evidence/dungeon-checkpoint.properties"
    test ! -e "$evidence/06-reopened-shrine.png"
    run_dungeon_phase resume "$resume_log" 420s
    grep -q 'SAO_DUNGEON_REOPEN_PASS' "$resume_log"
    test -s "$evidence/06-reopened-shrine.png"
    grep -h -E 'SAO_PARTY_LIVE_|SAO_GROUP_|SAO_DUNGEON_' "$write_log" "$resume_log" | tee build/party-recon-probe/result.txt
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
