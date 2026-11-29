#!/usr/bin/env python3
"""Offline audit of preserved working assets and the approved preview bundle."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[2]


def check(jar=None):
    expected = json.loads((ROOT/'animation-library/baseline/manifest.json').read_text(encoding='utf-8'))
    baseline = ROOT/'animation-library/baseline/accepted-assets.zip'
    preview = ROOT/'animation-library/approved/public.zip'
    payloads = {}
    with zipfile.ZipFile(baseline) as archive:
        assert set(archive.namelist()) == set(expected['resources'])
        for name, digest in expected['resources'].items():
            content = archive.read(name)
            assert hashlib.sha256(content).hexdigest() == digest, name
            payloads[name] = content
    with zipfile.ZipFile(preview) as archive:
        catalog = json.loads(archive.read('assets/sao/mocap/catalog.json'))
        assert catalog['schema'] == 1 and catalog['review_only'] is False
        assert 0 < len(catalog['animations']) <= 64
        hashes = set()
        for clip in catalog['animations']:
            assert clip['in_game_validated'] and clip['validation_scope'] == 'player_body_motion_preview'
            assert clip['license'] in ('CC0-1.0', 'CC-BY-3.0', 'CC-BY-4.0')
            path = 'assets/sao/animmodels/animations/' + clip['path'] + '.json'
            data = archive.read(path)
            digest = hashlib.sha256(data).hexdigest()
            assert digest == clip['converted_sha256'] and digest not in hashes
            hashes.add(digest)
        for name in archive.namelist():
            if name.startswith('assets/'):
                assert name not in payloads, 'Preview overwrites an existing resource: ' + name
                payloads[name] = archive.read(name)
    if jar:
        with zipfile.ZipFile(jar) as archive:
            for name, content in payloads.items():
                assert archive.read(name) == content, 'Changed or missing packaged resource: ' + name
            assert not any(probe in name for name in archive.namelist()
                           for probe in ('MocapClientProbe', 'CombatAnimationProbe'))
    print(f"PASS: {len(expected['resources'])} preserved working resources, "
          f"{len(hashes)} distinct approved public previews" + ('; JAR bytes match' if jar else ''))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path)
    check(parser.parse_args().jar)
