# Stage 1 — A / B / C / R

## Confirmed v0.1.4 baseline
- Main CI run 46074714712: successful compilation, JAR checks, 40,020 simulation assertions, 200,000 address cases, 64 castle checks and 4 required GameTests.
- Graphical run 46074763323: fresh world, safe spawn, actual generated castle pillar/ceiling, locked travel refusal, synthetic victory, Floor 2 landing and Floor 1 return.
- Dedicated-server restart run 46074892525: progression and a modified upper-floor block survived a real graceful shutdown and restart.
- Test Bridge run 46074058019: 4 cloud scenarios passed including v0.1.3 SAO terrain. Cloud performance samples do not predict real GPU FPS.

## v0.1.5 verification
- Main CI 46076003821: compilation, 5 required GameTests, 441,000 biome samples covering 13 palette entries.
- Client CI 46076098874: guardian challenge, duplicate rejection, abandonment, actual player-attributed entity death unlocked Floor 2, real travel and return, actual generated taiga biome on Floor 2; the Floor 2 screenshot nevertheless appeared enclosed/dark.
- Dedicated CI 46076176219: progression, modified upper-floor block and active encounter UUID survived restart. Eight separated floor centers generated including floors 1,000, 10,000 and 12,967,202. All eight unloaded with zero remaining upper-realm chunks and no forced tickets after 600 ticks. Sampled new chunk generation 574–1,142 ms, sampled peak heap 570 MiB on the empty cloud server; not a modpack benchmark.

## v0.1.6 foundation acceptance — verified on cloud CI

- Release source commit `1e13fc26afd3ac9cbdcf16db59b93fb208860b93`, main build [46076471652](https://github.com/anjo7778/sao-mod/actions/runs/46076471652): compilation, JAR metadata, all 5 required GameTests, 441,000 biome samples, 200,000 addresses and 64 castle checks passed.
- Client [46076500068](https://github.com/anjo7778/sao-mod/actions/runs/46076500068): real guardian challenge/death, locked-floor refusal, upper arrival and return with outdoor checks, actual taiga chunk, castle blocks, screenshots. Floor 2 daylight screenshot inspected; previous dark arrival corrected. Castle screenshot viewpoint was obscured by a tree; architectural blocks, not final artistic quality, verified.
- Dedicated server [46076545243](https://github.com/anjo7778/sao-mod/actions/runs/46076545243): real save/restart, active guardian UUID persistence, upper block persistence, production safe arrivals on 8 distant centers, covered arrival rejection, 8 centers unloaded with 0 upper-realm chunks and no forced tickets after 600 ticks. Sampled generation plus arrival search 487–1,449 ms, sampled peak heap 601 MiB on empty cloud server.
- Release JAR `sao-0.1.6.jar`, SHA-256 `0c978e8fb47a36a71e0eb667cc12be35d38654b9a9d8de1e171b88d21992956b`. Visual/persistence probe classes are excluded from the main release. No Windows modpack test yet.

Stage 1 foundation acceptance passes; user gameplay feedback and visual polish remain. Unique authored floor content, NPCs, physical gate art, full world climate and large-scale populated runtime tests are not claimed complete.

| ID | Feature | Status |
|---|---|---|
| A1–A4 | Build, Java, runtime, graphical test infrastructure | Verified v0.1.6 |
| B1–B3 | Preset, floating terrain, castle skeleton | Verified on baseline |
| B4 | Distinct floor environments | 441,000 samples passed; generated taiga verified in upper realm |
| C1 | Persistent progression | v0.1.5 real restart verified saved active encounter UUID, block and progression |
| C2 | Floor travel | v0.1.6 verified real daylight landing, return and covered landing rejection |
| C3 | Boss unlocking | v0.1.5 client test verified real player-attributed death, duplicate prevention and abandon without unlock |
| R1/R2 | On-demand chunks and region addressing | v0.1.6 eight real distant centers and safe arrivals verified; all unloaded; no permanent tickets |
| R3 | Performance | Java and real empty-server generation/unload benchmark verified; long-duration populated modpack performance is later work |

## Architecture and limits

Floor 1 is the Overworld; all upper floors are islands in `sao:upper_floors`. Stable square-spiral addresses use 16,384-block strides and support up to 12,967,202 floor numbers within the world border. This is addressing capacity, not authored content. No per-floor dimension, registry entry or forced chunks. Retain layout version 1 and old terrain settings for existing worlds. New saves have a stable theme by floor number, 13 vanilla biome choices, local biome patches, clear plains in central courtyards, and sand/red sand/snow surface rules. Terrain noise remains seeded. Floor 4 has wetlands rather than custom lakes/oceans, and volcanic/celestial themes use terrestrial placeholder biomes; distinct bespoke climate, architecture, settlements, rivers and dungeons belong to later content work. Daylight lattice roof and pillars are structural primitives, not a finished castle recreation.

Create a fresh Aincrad world for v0.1.6. On non-Peaceful difficulty near the central courtyard, `/sao challenge` starts the current frontier guardian. A real player-attributed death of the exact persisted UUID on the correct floor unlocks one additional floor; random mobs, duplicate deaths, abandoned encounters and environmental deaths cannot unlock. `/sao abandon` resets an encounter without victory. Stale guardians are discarded on tick. Use `/sao travel <number>` for unlocked floors. No physical gate or unique custom boss yet; no command directly grants victory. Singleplayer-first, no personal computer runner. Full modpack performance, detailed visuals and later NPC systems remain unverified.


## v0.2.59 expansion-aware foundation candidate

Retains layout v1 and later Stage 2 systems. Separates address capacity from declared campaign availability. Base preview declares floors 1–1,000; this is a progression boundary, not a claim of 1,000 finished floors. The terminal guardian victory records completion without an unavailable unlock. Appending a contiguous range resumes exactly at the next floor. Save schema 3 stores range IDs and terminal completion; schema 1/2 progression and active encounters migrate, including grandfathered already-unlocked prototype floors beyond 1,000. Existing terrain, addresses and seeds are unchanged.

Data pack manifests: `data/<namespace>/sao/floor_ranges/<name>.json` with `{"schema":1,"first":1001,"last":10000}`. The file identity is permanent. Base range implicit; expansion files must form contiguous non-overlapping ranges within layout capacity, and preserve the installed prefix. Start/reopen the world to apply changes. Startup rejects removed/replaced previously installed range manifests. /reload does not apply a new campaign extent. This is a range declaration, not an asset or gameplay generator.

Added a pure Java 10,000-floor progression check and a Minecraft GameTest for manifest parsing, legacy save migration, terminal completion, NBT round trip, append-only extension, replay rejection and retention of previously unlocked prototype floors. Build and live acceptance must be checked separately. A real two-launch expansion/travel regression and full populated-world performance acceptance are still required. Character creation, races, custom bosses, physical gates and world-content catalogs remain subsequent roadmap slices.

### v0.2.59 first expansion verification

Build [46182306929](https://github.com/anjo7778/sao-mod/actions/runs/46182306929) passed the Java checks, all 45 required Minecraft GameTests, packaged dependency lock and actual Epic Fight graphical acceptance (including all four additional steel weapon types). Added a further release gate on the current branch: an explicitly disposable dedicated server seeds the old terminal frontier via the trusted progression API (not 1,000 actual fights), stores an altered terrain block with a real named, worn Masterwork sword, NPC identity and RPG XP; shuts down; adds a real expansion datapack; reopens; checks the new frontier and preserved data; checks safe generated landings at 1,000, 1,001 and 10,000; shuts down again. An isolated singleplayer client opens the expanded save and uses the production player travel API for locked/unavailable refusal, 1,001, 1,000 and 1. Test classes are excluded from the shipped JAR. This new gate is pending actual CI evidence, not an assertion that it passed. It does not claim actual 10,000-floor populated content or performance.


### Expansion finalization safeguards (candidate)

Preserved the latest HD skin/custom avatar roadmap from commit `fe05e3ab989cf6d2d22beb31ce4cc99c5ddceddc` without implementing or selecting additional avatar dependencies. Added a required JAR inspection to exclude the privileged expansion and Epic Fight probe classes and include the actual production catalog/loader. Added a negative restart of a copied expansion save with its installed expansion removed: the real startup loader must reject the missing range before the server-started probe and the saved progression file must remain byte-identical. The original successful expansion save is not modified by the negative fixture. These extra gates require CI acceptance; they do not expand the authored content scope of Stage 1.


Expansion run [46183097133](https://github.com/anjo7778/sao-mod/actions/runs/46183097133) confirmed the dedicated restart, persisted terrain/gear/NPC/mastery, and safe generated landings at 1000, 1001, 10000. The client never entered the save before timeout. Replace Quick Play arguments with explicit WorldOpenFlows.openWorld from the title screen. Retain all previous gates and missing-pack rejection; live travel remains pending.


## Stage 1B — extended foundation candidate

Based on the latest sword-turns-and-capture source, not the old main release. The original Stage 1A verified baseline remains valid for its tested scope. Prior expansion run 46183780590 verified dedicated restart, retained world/gear/NPC/mastery, distant safe landings, and rejection of removed expansion with unchanged saved progression, but failed graphical travel. Latest build 46214876134 passed compilation and foundation GameTests but failed the Epic Fight Sonic Leap confirmed-hit probe, skipping expansion. The workflow now allows the expansion probe to run independently after successful foundation tests and graphical preparation even if Epic Fight fails. Both gates remain mandatory for release artifact publication. The existing travel assertions and backup-prompt handling are unchanged.

First avatar identity slice: common Java profile codec maps existing Human/Beastkin geometry to stable namespaced race and ancestry IDs, accepts all legacy schema 1 .looks profiles, and writes schema 2 on an explicit cosmetic save. Existing skin PNG, gameplay, body/relief options, atomic file replacement and defaults remain intact. Unknown or incompatible IDs are rejected; existing AvatarLooks error handling renders the default without modifying the original file on load. Deterministic tests cover all existing geometry/body/hair/outfit/relief combinations, legacy migration, duplicate identity checks and invalid race/ancestry pairs. This is a built-in shared codec, not yet a loaded datapack catalog or persistent server/NPC appearance system. It does not add new race models, first-entry creation or character equipment grants. Build and actual graphical save/reload acceptance remain pending.


### Stage 1B — persistent shared NPC cosmetics candidate

Population schema 9 stores a bounded appearance code per durable roster identity (capital and regional NPCs). Schema 1–8 saves receive a deterministic v1 cosmetic bootstrap using only the UUID; existing base skin selection, identity, equipment, needs, relationships and progression are unchanged. Relocation moves the same identity, and saved appearance takes precedence over future generation. Bounded unknown IDs are retained while rendering the standard fallback. No distant chunk work, texture downloads or per-frame parsing; a synchronized string is decoded only on change. Nearby NPCs use the existing player-rig head/body attachment renderer, with original modular clothing, armor suppression and a 24-block distance cutoff. Human-only generated cosmetics are a conservative temporary choice pending Classic/Expanded world-mode approval; no race gameplay modifiers or automatic race changes. New deterministic checks and a Minecraft GameTest exercise schema migration, relocation, reload and unknown-ID fallback. The current branch is a code candidate, not visually accepted: real populated city screenshots/clips, equipment/animation and performance tests remain required. Licensed community skin packs and NPC HD texture import are not yet implemented.


### Stage 1B — character creation first slice

The preceding commit 703e72d passed full CI [46216909831](https://github.com/anjo7778/sao-mod/actions/runs/46216909831), including required Epic Fight and expansion travel gates and JAR publication. Expansion architecture runtime acceptance is recorded; this does not imply authored content for 10,000 floors. NPC cosmetics passed automated GameTests but dedicated populated-city visual acceptance is open.

F8 wardrobe now stages 3D choices and renders them through a scoped preview; Apply 3D commits atomically to the existing .looks file, Cancel/Escape discard the draft. Existing PNG import/reset/arm-model operations are still independent immediate local saves; this is explicitly not an atomic whole-avatar transaction yet. Race selection separates Human from Beastkin, then selectable supported ancestries; randomization stays in the selected race. The new Identity panel sends a bounded server request; the first confirmed alias and starter preference are stored by player UUID in separate SavedData and the alias appears in the real RPG profile snapshot. Identity is optional and immutable once confirmed; account name, progression, equipment, inventories, vanilla worlds and existing saves remain unchanged. No automatic new-world prompt or item entitlement/grant yet. Added name/ID validation, idempotent save/reload GameTest, and client preview draft isolation check. Dedicated runtime identity-screen/packet and visual acceptance remain open. Next: fresh-world-only onboarding marker and one-time real equipment grant, with save/respawn/duplicate protection; Link Start and tutorial after that.


### Stage 1B — opt-in new adventure and starter equipment candidate

New world preset sao:aincrad_adventure uses the exact existing terrain and regional biome source with an optional serialized onboarding flag; absent in old saves and the original preset. This is an explicit migration-safe opt-in, not a world-age heuristic. The new world offers the existing F8 wardrobe automatically once per client level session; Continue applies the 3D draft, then opens identity confirmation and an explicit Link Start. Identity confirmation alone grants nothing. The server checks the opt-in overworld, singleplayer, survival, living player, actual safe capital, normal inventory menu, confirmed UUID identity and available empty main slots. One starter weapon (stone sword/axe or bow and 16 arrows), leather tunic/boots and eight bread are provisional choices. All-or-nothing insertion into empty slots only; no overwrite or drops. The claim flag is in player persistent NBT, in the same normal save as inventory, copied on respawn; no new grant after death/replay. No absolute guarantee against external save rollbacks or abrupt crash between ticks and world/player saves. The intro starts only after an acknowledged claim and is skippable. No actual tutorial or cinematic teleport yet. New inventory-plan GameTest covers all kits and insufficient space, but real fresh-world onboarding, packet replay, death and graceful restart tests are still required; the existing original-preset tests remain unchanged. Network profile protocol bumped to 5 for the new request/snapshot format. Do not declare this complete until actual gameplay and visual inspection.


### Onboarding client acceptance gate (candidate)

Added a separate required real-client two-launch acceptance fixture using the opt-in adventure preset. It exercises automatic wardrobe, actual UI identity and bow selection, explicit Link Start, rejection with only two empty slots, successful retry, exact starter inventory and duplicate request rejection, graceful shutdown, actual saved-world reopen and repeated rejection. Captures wardrobe, identity, intro, started and reopened frames. Fixture is excluded from the release JAR and its exclusion checked. The screen ignores a stale failure snapshot from an earlier Link Start request when retrying. No completion claim until CI passes and captures are visually inspected; death/respawn and full tutorial acceptance still separate.


### Shared skill-input foundation candidate

Added a bounded, distinct direct-skill packet action 7 (normal gameplay), separate from privileged developer action 6. It resolves the chosen skill in one server request through the same native or Epic Fight action backend, with unchanged mastery, equipment, target, safe-zone, stamina and cooldown restrictions. The Epic Fight ledger reserves the requested skill and updates the selection only on accepted start. Existing legacy selection/cast controls are not removed. The pure eight-sector gesture state defines delayed reveal, neutral release, direct 1–8 chord deduplication, chord suppression of release-to-cast, and cancellation. Added pure checks for both components. Physical mouse/key adapter, favorites UI/persistence, real wheel and chord integration, right-click defense and camera are not implemented in this commit. Minecraft and visual acceptance pending. Existing onboarding gates retained.


### F10 skill-wheel candidate

User confirmed the G502 sniper button is mapped to F10. Default configurable modifier is F10, with conflict rejection, optional remapping to another free keyboard key or auxiliary mouse button. B opens the eight-slot sword favorites editor, old cycling remains optionally bindable, and X remains legacy during verification. Hold/flick/release or modifier+1–8 sends a single direct-skill intent. Mouse motion is collected while the wheel owns it, with a neutral deadzone, delayed reveal and release suppression after a number chord. Cancel on focus/screen/invalid combat state; no cursor unlock. Favorites are bounded versioned local per-world/UUID preferences, not progression, using namespaced IDs and an atomic write. First wheel uses circular slot indicators and true learned/cost labels; only selected-skill cooldown is currently synchronized, no claim of authoritative all-slot cooldowns. No buffering/Skill Connect or other weapon-family loadouts yet. Added pure favorite round-trip checks and F10+1 callback regression in the existing paid Horizontal probe, retaining actual hit/wear assertions. Real raw physical sniper press, radial aim restoration, focused/GUI rejection, collision with other mods and visual review remain separate. Prior onboarding run 46218820710 passed first-entry, exact kit, duplicate and graceful reopen, but Epic Fight graphical gate failed; no release from that run. Right-click defense and advanced camera are still pending.
