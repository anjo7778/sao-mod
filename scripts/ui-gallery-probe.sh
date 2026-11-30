#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
client=run-ui-gallery
out=build/ui-gallery-probe
for path in "$client" "$out"; do
    if [[ -e "$path" || -L "$path" ]]; then
        printf 'UI acceptance requires a fresh path: %s\n' "$path" >&2
        exit 1
    fi
done
mkdir -p "$client" "$out"
printf '%s\n' 'version:3955' 'onboardAccessibility:false' 'pauseOnLostFocus:false' 'renderDistance:4' 'simulationDistance:5' 'maxFps:30' 'tutorialStep:none' 'guiScale:2' > "$client/options.txt"
export LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.5 ALSOFT_DRIVERS=null
timeout --kill-after=30s 660s bash ./gradlew --no-daemon --no-configuration-cache -PepicFightIntegration=true runUiGalleryProbe 2>&1 | tee "$out/client.log"
for marker in SAO_UI_FIXTURE_SEED SAO_UI_INVENTORY_OK SAO_UI_VIEWPORT_PASS SAO_UI_WORLD_MENU_OK SAO_UI_GALLERY_PASS; do
    grep -q "$marker" "$out/client.log"
done
test "$(grep -c 'SAO_UI_VIEWPORT_PASS' "$out/client.log")" -eq 2
test "$(grep -c 'SAO_UI_INVENTORY_OK' "$out/client.log")" -eq 2
test -s "$client/saves/sao-ui-gallery-test/level.dat"
test -s "$client/ui-gallery-evidence/frames.tsv"
python3 - <<'PY'
from pathlib import Path
import csv
from PIL import Image
root=Path('run-ui-gallery/ui-gallery-evidence')
rows=list(csv.DictReader((root/'frames.tsv').open(),delimiter='\t'))
assert len(rows)>=56, 'Incomplete real UI gallery'
names={r['image'] for r in rows}
assert len(names)==len(rows), 'Duplicate framebuffer receipt'
required=['menu-character','menu-equipment','menu-tech-tree','menu-professions','menu-social','menu-world','menu-controls','menu-camera','menu-guide','inventory','tech-tree','creator-race','creator-body','creator-skin','creator-hair','creator-clothing','creator-identity','identity-dialog','camera','link-start','hud-compact','hud-standard','hud-classic','hud-low','hud-chat','hud-hidden','npc-conversation','npc-profile','npc-profile-scrolled','npc-world-menu']
for prefix,logical,physical in [('wide-', '640x360',(1280,720)),('compact-','320x240',(640,480))]:
    for name in required:
        assert prefix+name in names, 'Missing '+prefix+name
    for row in (r for r in rows if r['image'].startswith(prefix)):
        assert row['logical_gui']==logical, row
        with Image.open(root/(row['image']+'.png')) as img:
            assert img.size==physical, (row,img.size)
            img.verify()
print('PASS: exact real framebuffer sizes and complete active-screen gallery')
PY
printf '%s\n' 'SAO_UI_GALLERY_VERIFIED real screens, two GUI sizes, server-confirmed item movement and dialogue, normal save/quit' | tee "$out/result.txt"
