#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

game_dir=run-npc-skins
output_dir=build/npc-skin-probe
evidence="$game_dir/npc-skin-probe"
# Both phases use this one disposable directory. Never erase an earlier save or
# accept results left by another run, including through a dangling symlink.
for path in "$game_dir" "$output_dir"; do
    if [[ -e "$path" || -L "$path" ]]; then
        printf 'Refusing to overwrite an existing NPC skin probe directory: %s\n' "$path" >&2
        exit 1
    fi
done
mkdir -p "$game_dir" "$output_dir"
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:4' 'simulationDistance:4' 'maxFps:30' 'tutorialStep:none' > "$game_dir/options.txt"
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
write_log="$output_dir/write.log"
resume_log="$output_dir/resume.log"

run_skin_phase() {
    local phase="$1" phase_log="$2" limit="$3" status
    # The completion marker precedes Minecraft.stop(). Wait for a successful
    # process exit so LoggingOut and the integrated-server save finish before
    # launching the second client against the same world.
    if timeout --kill-after=30s "$limit" bash ./gradlew --no-daemon --no-configuration-cache \
        -PepicFightIntegration=true "-PnpcSkinPhase=$phase" runNpcSkinProbe >"$phase_log" 2>&1; then
        status=0
    else
        status=$?
    fi
    if [[ -d "$game_dir/logs" ]]; then
        mkdir -p "$output_dir/$phase-logs"
        cp -a "$game_dir/logs/." "$output_dir/$phase-logs/"
    fi
    if ((status != 0)); then
        grep -E 'SAO_|Exception|Caused by:|FATAL|ERROR|Description:' "$phase_log" | tail -n 100 || true
        tail -n 100 "$phase_log"
        return "$status"
    fi
}

verify_evidence() {
    python3 - "$1" <<'PY'
import json
import struct
import sys
import uuid
from collections import Counter
from pathlib import Path

phase = sys.argv[1]
directory = Path("run-npc-skins/npc-skin-probe")
catalog = json.loads(Path("src/main/resources/assets/sao/npc-skins/catalog.json").read_text(encoding="utf-8"))["skins"]
assert len(catalog) == 46, "Expected the complete 46-skin library"
models = {skin["texture"]: skin["model"] for skin in catalog}
assert len(models) == 46 and Counter(models.values()) == {"classic": 41, "slim": 5}
expected = json.loads((directory / "expected.json").read_text(encoding="utf-8"))
assert len(expected) == 46 and set(expected.values()) == set(models), "Every artwork must have a persisted identity"
for identity in expected:
    uuid.UUID(identity)

def result(name, counts):
    value = json.loads((directory / f"{name}.json").read_text(encoding="utf-8"))
    assert value["phase"] == name and value["complete"] is True, f"Incomplete {name} phase"
    records = value["evidence"]
    assert Counter(record["check"] for record in records) == counts, f"Missing or duplicate {name} evidence"
    return records

def check(records, name):
    record = next(record for record in records if record["check"] == name)
    assert record["result"] == "passed", name
    return record

def png(name, size=None):
    with (directory / f"{name}.png").open("rb") as stream:
        header = stream.read(24)
    assert len(header) == 24 and header[:8] == b"\x89PNG\r\n\x1a\n" and header[12:16] == b"IHDR", name
    width, height = struct.unpack(">II", header[16:24])
    assert width > 0 and height > 0, name
    if size is not None:
        assert (width, height) == size, name

written = result("write", {
    "automatic_selection": 1, "artwork_render": 46, "relief_cache": 1,
    "reload_and_missing_asset_restore": 1, "player_custom_skin_isolation": 1,
})
automatic = check(written, "automatic_selection")
assert automatic["sample"] == 32 and 12 < automatic["unique_skins"] <= 32
rendered = [record for record in written if record["check"] == "artwork_render"]
assert {record["texture"] for record in rendered} == set(models)
for record in rendered:
    assert record["result"] == "observed" and record["frames"] >= 2
    assert record["front_and_back_captured"] is True
    assert record["arm_width"] == (3 if models[record["texture"]] == "slim" else 4)
relief = check(written, "relief_cache")
assert 0 <= relief["entries"] <= 12 and relief["builds"] > 12 and relief["submitted_frames"] > 0
check(written, "reload_and_missing_asset_restore")
assert check(written, "player_custom_skin_isolation")["size"] == 1024
for batch in range((len(catalog) + 5) // 6):
    for angle in ("front", "back"):
        png(f"batch-{batch:02d}-{angle}")
png("player-1024-isolation")
png("player-1024", (1024, 1024))
if phase == "resume":
    resumed = result("resume", {"graceful_restart": 1, "player_custom_skin_reopen": 1})
    assert check(resumed, "graceful_restart")["restored_assignments"] == 47
    assert check(resumed, "player_custom_skin_reopen")["size"] == 1024
    png("player-1024-isolation-resumed")
print(f"Verified {phase} NPC skin evidence: 46 artworks, 41 classic/5 slim rigs, and the 1024-player fixture")
PY
}

run_skin_phase write "$write_log" 760s
grep -Eq 'SAO_NPC_SKIN_PROBE_COMPLETE phase=write checks=50([[:space:]]|$)' "$write_log"
test -s "$game_dir/saves/sao-npc-skins-test/level.dat"
verify_evidence write
test ! -e "$evidence/resume.json"
test ! -e "$evidence/player-1024-isolation-resumed.png"
sha256sum "$evidence/expected.json" > "$output_dir/expected.sha256"

run_skin_phase resume "$resume_log" 420s
grep -Eq 'SAO_NPC_SKIN_PROBE_COMPLETE phase=resume checks=2([[:space:]]|$)' "$resume_log"
grep -Eq 'SAO_NPC_SKIN_RESTART_OK count=47([[:space:]]|$)' "$resume_log"
sha256sum --check "$output_dir/expected.sha256"
verify_evidence resume
grep -h -E 'SAO_NPC_SKIN_(PROBE_COMPLETE|RESTART_OK)' "$write_log" "$resume_log" | tee "$output_dir/result.txt"
