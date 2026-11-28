#!/usr/bin/env bash
set -euo pipefail
mkdir -p run-epic-fight build/epic-fight-probe
test ! -e run-epic-fight/saves/sao-epic-fight-test
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:6' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' > run-epic-fight/options.txt
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log=build/epic-fight-probe/client.log
setsid bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true runEpicFightProbe >"$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+900))
while ((SECONDS<deadline)); do
    if grep -q 'SAO_EF_PROBE_PASS' "$log"; then
        for mark in PARKOUR_STACK_OK HD_SKIN_OK SKIN_RELIEF_OK APPEARANCE_OK OWNER_OK WALK_OK RUN_OK ATTACK_OK SKILL_HORIZONTAL_OK SKILL_SLANT_OK SKILL_VERTICAL_OK SKILL_SONIC_LEAP_OK LEAP_BLOCKED_OK SKILL_PROGRESSION_OK SKILL_HORIZONTAL_SQUARE_OK SKILL_VERTICAL_SQUARE_OK SKILL_TWIN_FANG_OK SKILL_CROSS_SLASH_OK SKILL_TEMPEST_OK SKILL_RISING_ARC_OK SKILL_STARFALL_OK SKILL_ECLIPSE_OK CHAIN_INTERRUPT_OK WEAPON_DAGGER_OK WEAPON_LONGSWORD_OK WEAPON_GREATSWORD_OK WEAPON_SPEAR_OK MENU_OK MENU_GESTURE_OK MODE_TOGGLE_OK DEVELOPER_TEST_OK CREATIVE_NO_TARGET_OK; do grep -q "SAO_EF_$mark" "$log"; done
        grep -q 'SAO_EF_HD_SKIN_OK resolution=1024' "$log"
        grep 'SAO_EF_' "$log"
        # Captured Minecraft frame sequences, not generated/synthetic artwork.
        out=run-epic-fight/epic-fight-probe
        mkdir -p "$out/videos" "$out/motion-stills"
        for name in skill-horizontal skill-slant skill-vertical skill-sonic_leap skill-horizontal_square skill-vertical_square skill-twin_fang skill-cross_slash skill-tempest skill-rising_arc skill-starfall skill-eclipse menu-first-person menu-third-person developer-dummy-hit developer-no-target-x developer-square-preview; do
            dir="$out/frames/$name"
            mapfile -t frames < <(find "$dir" -maxdepth 1 -name '*.png' -type f | sort)
            n=${#frames[@]}
            test "$n" -ge 3
            ffmpeg -hide_banner -loglevel error -y -framerate 10 -pattern_type glob -i "$dir/*.png" \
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
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 80 | cut -c1-500 || true
tail -n 80 "$log" | cut -c1-500
exit 1
