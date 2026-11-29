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

## Original skin-branch verification on 2026-11-29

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

Unedited representative screenshots and machine-readable results are in [evidence](evidence/npc-skins). These embedded images and the table above retain their original skin-branch provenance from checkpoint `5583eaf312ebb659876bfe746eb3a5bb4564f3d7`. The visual-review manifest records SHA-256 hashes for every inspected front/back frame. New combined-source captures are linked in the integration record below.

![Classic NPC artwork in Minecraft](evidence/npc-skins/batch-00-front.png)

![Alternating slim and classic NPCs](evidence/npc-skins/batch-02-front.png)

![Additional slim and classic artwork](evidence/npc-skins/batch-07-front.png)

![Custom player skin retained after restart](evidence/npc-skins/player-1024-isolation-resumed.png)

## Combined equipment integration verified on 2026-11-29

The two-parent integration [`55c9258`](https://github.com/anjo7778/sao-mod/commit/55c92589f7169aaab6c0f0854c50b44f9d351674) preserves the skin assets, IDs, credits and license texts while retaining the equipment renderer's actual armor layer. [Verification #100](https://github.com/anjo7778/sao-mod/actions/runs/46318439222) passed the complete build, all **53 required GameTests**, all 3 Python regressions, source/JAR audits and both real-client write/reopen jobs. [Build #738](https://github.com/anjo7778/sao-mod/actions/runs/46318439224) also passed the existing Epic Fight, expansion and onboarding regressions.

The integrated skin probe again observed all 46 artworks and both measured rig widths, verified reload/fallback/restoration, and reopened all 46 fixture assignments plus the late shutdown assignment. A custom 1024-pixel player skin remained active across both processes. Its comparison file was unchanged. All 16 front/back frames and both player captures in [skin evidence #100](https://github.com/anjo7778/sao-mod/actions/runs/46318439222/artifacts/15333355877) were visually reviewed. No missing-texture checkerboards, blank bodies, scrambled visible UVs or obvious rig mismatch were found. Capes/head attachments obscure some underlying surfaces, so these views do not establish every pixel or camera angle.

The same integrated source passed real dungeon combat, contributor-owned armor collection, return and a second-process saved-world reopen. Both returned adventurers show distinct personal skins and their acquired armor in [dungeon evidence #100](https://github.com/anjo7778/sao-mod/actions/runs/46318439222/artifacts/15332434636). This adds a controlled two-member armor/combat case; it does not establish every skin/armor combination or crowded-city performance. See the [full integration acceptance record](STAGE_2.md#v0285--accepted-npc-skin-and-equipment-integration) for the tested JAR, checksum and limits.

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

CI uses `scripts/npc-skin-probe.sh` to require two successful process exits, every emitted JSON check and screenshot, the saved world, and unchanged assignment expectations. On a Linux graphics runner, invoke `xvfb-run -a -s "-screen 0 1280x720x24 +extension GLX" bash scripts/npc-skin-probe.sh`. The harness refuses existing `run-npc-skins` or `build/npc-skin-probe` directories so stale evidence cannot pass.

The graphical fixture is excluded from release JARs. Run `./gradlew runNpcSkinProbe -PnpcSkinPhase=write -PepicFightIntegration=true` in a fresh `run-npc-skins` directory, then `./gradlew runNpcSkinProbe -PnpcSkinPhase=resume -PepicFightIntegration=true`. It creates only its named disposable save, writes results and screenshots under `run-npc-skins/npc-skin-probe`, and exits. Retain or move an earlier fixture directory before a new write run; the probe refuses to overwrite its existing test world. Review the resulting frames before declaring visual acceptance.
