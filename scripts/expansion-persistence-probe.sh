#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
dir=run-expansion-persistence
world="$dir/mts-expansion-test"
out=build/expansion-probe
client=run-expansion-travel
test ! -e "$world"
test ! -e "$client/saves/mts-expansion-test"
mkdir -p "$dir" "$out" "$client/saves"
printf '%s\n' 'eula=true' > "$dir/eula.txt"
cat > "$dir/server.properties" <<'PROPERTIES'
level-name=mts-expansion-test
level-type=sao:aincrad
level-seed=42
server-ip=127.0.0.1
server-port=25566
view-distance=4
simulation-distance=4
difficulty=peaceful
online-mode=true
enable-rcon=false
enable-query=false
motd=Isolated SAO expansion test
PROPERTIES
timeout 420s bash ./gradlew --no-daemon --no-configuration-cache -PexpansionPhase=write runExpansionPersistenceProbe 2>&1 | tee "$out/write.log"
grep -q 'SAO_EXPANSION_WRITE_OK cleared=1000' "$out/write.log"
for saved in sao_world sao_characters sao_population; do
    # Population filename is checked by the actual saved NPC identity on reopen.
    if [[ "$saved" != sao_population ]]; then test -s "$world/data/$saved.dat"; fi
done
pack="$world/datapacks/expansion-test"
mkdir -p "$pack/data/expansion_test/sao/floor_ranges"
printf '%s\n' '{"pack":{"pack_format":48,"description":"Isolated expansion regression fixture"}}' > "$pack/pack.mcmeta"
printf '%s\n' '{"schema":1,"first":1001,"last":10000}' > "$pack/data/expansion_test/sao/floor_ranges/continuation.json"
timeout 420s bash ./gradlew --no-daemon --no-configuration-cache -PexpansionPhase=resume runExpansionPersistenceProbe 2>&1 | tee "$out/resume.log"
grep -q 'SAO_EXPANSION_RESUME_OK frontier=1001 limit=10000' "$out/resume.log"
grep -q 'SAO_EXPANSION_RETAINED_OK' "$out/resume.log"
for floor in 1000 1001 10000; do grep -q "SAO_EXPANSION_LANDING_OK floor=$floor" "$out/resume.log"; done
# Reject removal in an isolated COPY, not the original acceptance save.
# The third launch uses the unchanged successful expansion save.
negative="$dir/mts-expansion-removal-test"
test ! -e "$negative"
cp -a "$world" "$negative"
rm -rf "$negative/datapacks/expansion-test"
cp "$dir/server.properties" "$out/server.properties.good"
sed -i 's/^level-name=.*/level-name=mts-expansion-removal-test/' "$dir/server.properties"
# ServerStartingEvent must reject the missing expansion before ServerStartedEvent.
before=$(sha256sum "$negative/data/sao_world.dat" | cut -d' ' -f1)
set +e
timeout 180s bash ./gradlew --no-daemon --no-configuration-cache -PexpansionPhase=resume runExpansionPersistenceProbe > "$out/removal.log" 2>&1
status=$?
set -e
cp "$out/server.properties.good" "$dir/server.properties"
if [[ "$status" -eq 124 || "$status" -eq 137 ]]; then
    tail -n 80 "$out/removal.log"
    exit 1
fi
grep -q 'Installed floor ranges cannot be removed, renamed or replaced in an existing save' "$out/removal.log"
! grep -q 'SAO_EXPANSION_RESUME_OK' "$out/removal.log"
after=$(sha256sum "$negative/data/sao_world.dat" | cut -d' ' -f1)
test "$before" = "$after"
printf '%s\n' 'SAO_EXPANSION_REMOVAL_REJECTED_OK saved progression unchanged' | tee "$out/removal-result.txt"
cp -a "$world" "$client/saves/mts-expansion-test"
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:4' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' > "$client/options.txt"
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
log="$out/travel.log"
setsid bash ./gradlew --no-daemon --no-configuration-cache runExpansionTravelProbe > "$log" 2>&1 &
pid=$!
trap 'kill -TERM -- "-$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT
deadline=$((SECONDS+420))
while ((SECONDS<deadline)); do
    if grep -q 'SAO_EXPANSION_TRAVEL_PASS' "$log"; then
        for mark in RETAINED_OK TRAVEL_REQUEST_OK NEW_FLOOR_OK OLD_FLOOR_OK; do grep -q "SAO_EXPANSION_$mark" "$log"; done
        grep -h 'SAO_EXPANSION_' "$out/write.log" "$out/resume.log" "$out/removal-result.txt" "$log" | tee "$out/result.txt"
        exit 0
    fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 1
done
grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$log" | tail -n 80 | cut -c1-500 || true
tail -n 80 "$log" | cut -c1-500
exit 1
