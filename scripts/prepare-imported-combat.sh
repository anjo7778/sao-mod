#!/usr/bin/env bash
set -euo pipefail
out="${1:?Provide an output directory}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
# Exact CC0 mirror matches SHA-256 of the user's original supplied archive.
curl -fL --retry 3 --output "$out/ual2.zip" https://github.com/WaviestSun/atelier-packs/releases/download/packs-2/Universal-Animation-Library-2-Standard.zip
echo "4008ea208a604773a2b2177d965f0f5d3195498b5bf838c3f5785d68e95f2a68  $out/ual2.zip" | sha256sum -c -
curl -fsSL --retry 3 https://api.modrinth.com/v2/version/8HHhJt6i > "$out/ef-version.json"
ef_url="$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); f=next(f for f in d["files"] if f["filename"]=="epic-fight-21.17.3.1-mc1.21.1-neoforge.jar"); print(f["url"])' "$out/ef-version.json")"
curl -fL --retry 3 --output "$out/epicfight.jar" "$ef_url"
echo "8b882554cf10086398340fbdc741819ee72a801a3adce516c7f4768326a39526  $out/epicfight.jar" | sha256sum -c -
python3 -m venv "$out/venv"
"$out/venv/bin/python" -m pip install --disable-pip-version-check numpy==2.3.5 scipy==1.17.0
"$out/venv/bin/python" scripts/retarget-ual2.py "$out/ual2.zip" "$out/epicfight.jar" "$out/lab.zip"
"$out/venv/bin/python" scripts/prepare-imported-combat.py "$out/lab.zip" "$out/combat.zip"
