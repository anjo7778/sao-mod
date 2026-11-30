#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
client=run-weapon-mastery
out=build/weapon-mastery-probe

# Refuse reused worlds/evidence (including dangling symlinks); do not silently
# delete them and risk accepting an earlier run's receipts or screenshots.
for path in "$client" "$out"; do
    if [[ -e "$path" || -L "$path" ]]; then
        printf 'Mastery acceptance requires a fresh path: %s\n' "$path" >&2
        exit 1
    fi
done
mkdir -p "$client" "$out"
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:4' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' 'guiScale:2' > "$client/options.txt"
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null

# pipefail requires the client/Gradle exit itself to succeed, including normal
# world shutdown. A pass marker printed before a crash or timeout is not enough.
timeout --kill-after=30s 420s bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true -PmasteryPhase=write runWeaponMasteryProbe 2>&1 | tee "$out/write.log"
for marker in SAO_MASTERY_FIXTURE_SEED SAO_MASTERY_UI_OPEN_OK SAO_MASTERY_UI_PURCHASE_OK SAO_MASTERY_COMPACT_LAYOUT_OK SAO_MASTERY_NATIVE_EARNED_OK SAO_MASTERY_SERVER_STOPPED SAO_MASTERY_SAVE_QUIT_COMPLETE SAO_MASTERY_WRITE_PASS; do
    grep -q "$marker" "$out/write.log"
done
test -s "$client/saves/sao-weapon-mastery-test/level.dat"
test -s "$client/saves/sao-weapon-mastery-test/data/sao_characters.dat"
test -s "$client/weapon-mastery-evidence/write-receipt.properties"
test -s "$client/weapon-mastery-evidence/write-native.properties"
cp "$client/weapon-mastery-evidence/write-receipt.properties" "$out/write-receipt.properties"
cp "$client/logs/latest.log" "$out/write-client.log"

timeout --kill-after=30s 360s bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true -PmasteryPhase=resume runWeaponMasteryProbe 2>&1 | tee "$out/resume.log"
for marker in SAO_MASTERY_PERSISTENCE_OK SAO_MASTERY_NATIVE_REOPEN_OK SAO_MASTERY_SERVER_STOPPED SAO_MASTERY_SAVE_QUIT_COMPLETE SAO_MASTERY_REOPEN_PASS; do
    grep -q "$marker" "$out/resume.log"
done
test -s "$client/weapon-mastery-evidence/reopen-receipt.properties"
test -s "$client/weapon-mastery-evidence/resume-native.properties"
cmp "$out/write-receipt.properties" "$client/weapon-mastery-evidence/write-receipt.properties"
cmp "$out/write-receipt.properties" "$client/weapon-mastery-evidence/reopen-receipt.properties"
cp "$client/logs/latest.log" "$out/resume-client.log"
for image in 01-wide-locked 02-wide-allocated 03-compact-320 04-native-earned 05-full-tree 06-reopened-tree 07-native-reopened; do
    test -s "$client/weapon-mastery-evidence/$image.png"
done
printf '%s\n' 'SAO_WEAPON_MASTERY_PASS production UI purchases, native kill-earned point, wide/320px layouts, exact two-JVM save/reopen, native combat after reopen' | tee "$out/result.txt"
