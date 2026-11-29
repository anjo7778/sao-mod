#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
client=run-onboarding
out=build/onboarding-probe
test ! -e "$client/saves/sao-onboarding-test"
mkdir -p "$client" "$out"
python3 scripts/studio-npc-fixture.py "$client/resourcepacks/sao-studio-npc-probe.zip"
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:6' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' 'resourcePacks:["file/sao-studio-npc-probe.zip"]' > "$client/options.txt"
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
timeout 280s bash ./gradlew --no-daemon --no-configuration-cache -PonboardingPhase=write runOnboardingProbe 2>&1 | tee "$out/write.log"
grep -q 'SAO_ONBOARDING_WRITE_PASS' "$out/write.log"
grep -q 'SAO_AVATAR_8K_IMPORT_OK' "$out/write.log"
grep -q 'SAO_ONBOARDING_GUIDE_AND_NPC_OK' "$out/write.log"
grep -q 'SAO_STUDIO_NPC_PROFILE_OK' "$out/write.log"
grep -q 'SAO_STUDIO_NPC_BLINK_OK' "$out/write.log"
grep -q 'SAO_STUDIO_NPC_SPEECH_OK' "$out/write.log"
grep -q 'SAO_ONBOARDING_GUIDE_COMPLETE_OK' "$out/write.log"
test -s "$client/saves/sao-onboarding-test/level.dat"
test -s "$client/saves/sao-onboarding-test/data/sao_character_identity.dat"
find "$client/saves/sao-onboarding-test/sao-avatar" -name "*.guide" -size +0c | grep -q .
timeout 280s bash ./gradlew --no-daemon --no-configuration-cache -PonboardingPhase=resume runOnboardingProbe 2>&1 | tee "$out/resume.log"
grep -q 'SAO_ONBOARDING_REOPEN_PASS' "$out/resume.log"
grep -q 'SAO_AVATAR_8K_REOPEN_OK' "$out/resume.log"
for image in 00-avatar-import 01-wardrobe 02-character-identity 03-link-start 04-started 05-guide 06-guide-menu 07-guide-favorites 08-npc-closeup 08-npc-blink-half 08-npc-blink-closed 08-npc-speaking 09-guide-complete reopened; do test -s "$client/onboarding-evidence/$image.png"; done
printf '%s\n' 'SAO_ONBOARDING_PASS real client confirmation, inventory rejection, replay, graceful reopen' | tee "$out/result.txt"
