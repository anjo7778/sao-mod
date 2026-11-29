#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-epic-fight build/command-ring-probe
test ! -e run-epic-fight/saves/sao-epic-fight-test
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:6' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' 'guiScale:3' > run-epic-fight/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log=build/command-ring-probe/client.log
setsid bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true -PcommandRingProbe=true runEpicFightProbe >"$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+600))
while ((SECONDS<deadline)); do
    if grep -q SAO_COMMAND_RING_VISUAL_PROBE_PASS "$log"; then
        for name in chat-before neutral selected chat-restored; do
            test -s "run-epic-fight/epic-fight-probe/command-ring-$name.png"
        done
        grep SAO_COMMAND_RING_VISUAL_PROBE_PASS "$log"
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then tail -100 "$log"; exit 1; fi
    sleep 2
done
tail -100 "$log"; exit 1
