#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-motion build/motion-probe
test ! -e run-motion/saves/sao-motion-test
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:8' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' > run-motion/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log=build/motion-probe/client.log
setsid bash ./gradlew --no-daemon --no-configuration-cache runMotionClientProbe >"$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+540))
while ((SECONDS<deadline)); do
    if grep -q 'SAO_MOTION_PROBE_PASS' "$log"; then
        for mark in WALK_OK RUN_OK STRAFE_OK BACKPEDAL_OK CROUCH_OK AIR_AND_LAND_OK HUD_COMPACT_OK HUD_LOW_OK HUD_SIZE_OK ARTICULATED_OK DODGE_OK FLINCH_OK STAGGER_OK; do grep -q "SAO_MOTION_$mark" "$log"; done
        grep 'SAO_MOTION_' "$log"
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 100 || true
tail -n 100 "$log"
exit 1
