#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-combat-animation build/combat-animation-probe
test ! -e run-combat-animation/saves/sao-combat-animation-test
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:4' 'simulationDistance:4' 'maxFps:60' 'tutorialStep:none' > run-combat-animation/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
timeout --signal=TERM --kill-after=10s 420s bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true runCombatAnimationProbe > build/combat-animation-probe/client.log 2>&1
python3 - <<'PY'
import json
from pathlib import Path
r=json.loads(Path('run-combat-animation/combat-animation-probe/runtime.json').read_text())
assert r['schema']==1 and r['complete']
assert len(r['skills'])==12 and len({s['skill'] for s in r['skills']})==12
assert sum(s['confirmed_hits'] for s in r['skills'])==34
for s in r['skills']:
    assert s['passed'] and s['confirmed_hits']==s['expected_hits'],s
    assert s['real_damage']>0 and s['stamina_cost']>0,s
    assert s['observed_strikes']==s['expected_hits'] and s['distinct_poses']>4,s
print('Actual animation/collider regression PASS: 12 skills, 34 confirmed strikes. Creative wear does not certify Survival durability.')
PY
