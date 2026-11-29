# NPC skin library — v0.2.85

The mod now includes 46 distinct community skins for persistent personal NPC appearances. Residents and adventurers draw from the same shared library; professions, weapons and equipment do not assign an identity. Exact UUID resource-pack overrides still take precedence.

| Content | Count |
| --- | ---: |
| Artwork candidates visually reviewed | 130 |
| Selected, UV-converted and bundled | 46 |
| Classic rigs | 41 |
| Explicit slim adaptations | 5 |
| Candidates left out of this curated set | 84 |
| Duplicate decoded images in bundled set | 0 |
| Bundled skins rendered and visually reviewed in Minecraft | 46 |

The collection covers everyday townspeople, travelers, traders, royalty and fighters. Source titles are artwork descriptions, not enforced NPC roles. The original artists are Nero3605, addi, lovehart, Misty, TenPlus1, Rin0002, Extex, sdzen and Celtina. Full per-image titles, author names, source URLs, licenses, original hashes and modifications are in [credits](NPC_SKIN_CREDITS.md) and `assets/sao/npc-skins/catalog.json`. The PNGs total 115,998 bytes, and their base decoded RGBA pixels total 753,664 bytes. Texture addresses 1000–1045 are reserved permanently.

Sources came from [SkinsDB](https://skinsdb.terraqueststudios.net/), whose [updater documents bulk acquisition](https://github.com/minetest-mods/skinsdb/blob/master/updater/update_skins.py) and retains per-skin authors and licenses. Only the selected images are packaged. The full source catalog and unrelated original images stay outside the mod. All selected originals were unambiguous legacy classic 64x32 textures; conversion mirrors the left limb faces, applies vanilla legacy opacity rules and produces modern 64x64 UVs. Five selected images have explicit three-pixel slim arm face adaptations. The bundled adaptations retain their credited CC-BY-SA-3.0, CC-BY-3.0 or CC0-1.0 terms; the mod code's license does not override them. Full license texts and credits ship inside the JAR.

## Stable identity and limits

Automatic selection hashes the NPC UUID over the actual installed entries. This fixes the old sparse-wraparound bias that assigned nearly every NPC the first entry in a small pack. The first chosen asset path is saved in the singleplayer world. Adding more artwork does not reroll saved appearances. Missing saved resources temporarily use vanilla; restoring that resource path restores the appearance. Orderly logout now flushes recent assignments before the client stops. Corrupt assignment files are retained without overwriting them.

NPC skins have independent 1024-pixel, 8 MiB encoded and 128 MiB aggregate base RGBA admission limits. Relief uses an independent 12-entry LRU and 12-request queue, renders within 12 blocks, and builds at most one candidate per 100 ms on client ticks. Render callbacks request cached work without decoding PNGs. These limits do not change player 8192-pixel support and do not measure total GPU allocation. See [local resource-pack instructions](HD_AVATARS.md).

## Verification on 2026-11-29

| Check | Observed result |
| --- | --- |
| Full Java 21 / NeoForge build | Passed; all configured regression tasks completed |
| Actual Minecraft dedicated GameTest server | All 51 required tests passed |
| Offline artwork and attribution audit | All 46 valid, distinct, credited PNGs; both explicit rigs |
| Import/UV regression tests | 3 passed: mirrored limbs, explicit slim UVs, duplicate/broken-file handling, stable filenames and retained credits |
| Reproduction from pinned cached originals | All 46 reproduced with matching decoded hashes |
| Release JAR audit | All bundled PNGs/catalog/credits/licenses match source; privileged client fixture excluded |
| Actual client artwork rendering | All 46 observed on real roster-bound `CityNpc` entities; 16 front/back framebuffer captures inspected |
| Rig selection | Classic arm widths 4; slim arm widths 3; alternating models checked in the renderer |
| Resource reload | Saved choices retained; missing assigned texture fell back, restored path recovered it, removal fell back again |
| Actual separate client restart | All 46 fixture choices plus the assignment created immediately before shutdown restored |
| Player isolation | A custom 1024-pixel player skin stayed active through NPC rendering, resource reload and a separate client restart |
| Relief/cache exercise | 46 builds; 12 cached entries; 10,166 frames with relief geometry submitted; largest observed build 13.7154 ms |

Graphical checks used Minecraft 1.21.1, NeoForge 21.1.268 and the existing pinned optional Epic Fight 21.17.3.1 stack. Fixture NPCs use actual roster profiles and production assignment storage; their AI is paused on a disposable observation platform. These checks accept the skin/rig/persistence slice. They do not accept new NPC behavior, combat responsiveness, equipped-armor combinations, every player HD resolution, or crowded-city performance. The measurements cover six foreground NPCs at a time and are not a GPU memory benchmark.

Unedited representative screenshots and machine-readable results are in [evidence](evidence/npc-skins). The visual-review manifest records SHA-256 hashes for every inspected front/back frame. A complete local gallery accompanies the test JAR.

![Classic NPC artwork in Minecraft](evidence/npc-skins/batch-00-front.png)

![Alternating slim and classic NPCs](evidence/npc-skins/batch-02-front.png)

![Additional slim and classic artwork](evidence/npc-skins/batch-07-front.png)

![Custom player skin retained after restart](evidence/npc-skins/player-1024-isolation-resumed.png)

## Reproduce and extend

```sh
python -m pip install -r scripts/npc-skins-requirements.txt
python scripts/check_npc_skins.py
python -m unittest discover -s scripts -p 'test_npc_skins.py'
./gradlew --no-daemon build runGameTestServer
python scripts/check_npc_skins.py --jar build/libs/sao-0.2.85.jar
```

To reproduce the reviewed artwork into a separate directory, run `python scripts/rebuild_npc_skins.py ../npc-skin-originals --output ../npc-skin-reproduced`. It downloads only missing pinned original files, verifies both original and converted hashes, and refuses to replace changed existing destination art. The source cache must stay outside `src`. Normal builds and gameplay require no downloads from skin services.

For owner-obtained additions, use `scripts/import_npc_skins.py` with explicitly modeled `classic/` and `slim/` input directories and attribution records. It appends stable unused IDs, reserves the bundled addresses, skips decoded-image duplicates and broken artwork, and carries credits into the generated resource pack. Uncredited files are flagged for permission review before sharing. Keep existing texture paths stable when expanding a pack.

The optional graphical fixture is excluded from release JARs. Run `./gradlew runNpcSkinProbe -PnpcSkinPhase=write -PepicFightIntegration=true` in a fresh `run-npc-skins` directory, then `./gradlew runNpcSkinProbe -PnpcSkinPhase=resume -PepicFightIntegration=true`. It creates only its named disposable save, writes results and screenshots under `run-npc-skins/npc-skin-probe`, and exits. Retain or move an earlier fixture directory before a new write run; the probe refuses to overwrite its existing test world. Review the resulting frames before declaring visual acceptance.
