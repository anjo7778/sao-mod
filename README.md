# SAO Mod

A Sword Art Online inspired mod for **Minecraft Java Edition 1.21.1** using **NeoForge**.

The mod includes experimental Aincrad world presets, saved RPG progression, autonomous city NPCs and optional Epic Fight compatibility. Version 0.2.85 adds 46 attributed community NPC skins with persistent local appearances and explicit classic/slim rigs. See [NPC skin library](docs/NPC_SKIN_LIBRARY.md), [Stage 1 status](docs/STAGE_1.md), and the [development roadmap](docs/ROADMAP.md). The world presets remain experimental; keep backups of existing saves.

## v0.2.88 — redesigned native interface

The active SAO screens now share a charcoal/slate and amber design, readable native text, consistent panels and native keyboard-focusable controls. **M** opens a larger responsive menu; **Equipment → Manage inventory** retains the real Minecraft item slots; **B** opens the redesigned Sword tech tree; **F8** opens the staged character creator. Character/identity, camera settings, Link Start, health/target/hotbar/guide displays and nearby NPC review cards use the same design. Existing unfinished services remain explicitly unavailable.

Empty-hand interaction with a resident now opens a portrait and their real server-authored conversation. Crouch-interaction opens a scrollable character profile with actual progression. The new presentation does not change greeting memories, purchases, item authority or Epic Fight weapon animations. The old activated skills remain retired.

A required real-client gallery covers normal and 320×240 compact layouts, actual production controls, server-confirmed inventory movement and NPC dialogue, live HUD pixels and normal Save and Quit. Existing combat, mastery, onboarding, skin and world regression gates remain required. See [UI redesign and verification scope](docs/UI_REDESIGN.md); screenshots and exact-source pass/fail results are attached to each workflow run.

## v0.2.87 — native Epic Fight sword combat for adventurers

With the pinned Epic Fight integration installed, represented sword-using NPC adventurers now request its existing one-handed humanoid attacks. Epic Fight owns animation phases, attack motion, collider contact and damage; the existing SAO hunt and party systems still choose the real quarry, formation, opening and withdrawal. Actual positive native hits update owned weapon durability once and feed the existing contribution/reward ledger. This first adapter supports native `SWORD / ONE_HAND`, including compatible shields, and leaves the player Sword tree unchanged.

Native attack and hit-reaction frames use each NPC's existing classic/slim skin, animated armor and held item, and joint-bound cosmetic/relief details. Noncombat walking, work, eating and menu poses retain their existing renderer. No new attack clips, NPC research choices, NPC guard/dodge AI, ranged migration or extra weapon-family trees are included. The standalone path without Epic Fight retains its existing executor. [Implementation and acceptance scope](docs/NPC_NATIVE_COMBAT.md).

The main build now requires the native NPC dungeon write/reopen gate before it can publish a JAR, in addition to the existing player combat, mastery, onboarding, travel, server and artwork checks. The native fixture identifies its initial gear/appearance grants explicitly and requires actual animation/collider hits, exact weapon wear, classic/slim combat renders and a motion clip, real party rewards and a separate-process reopen. Source implementation is not a gameplay acceptance claim; use the successful workflow linked from [PR #2](https://github.com/anjo7778/sao-mod/pull/2) for a particular commit's results.

## v0.2.86 — first weapon mastery tree

Open **B**, or **M → Tech tree → Open sword tech tree**. The first tree has five connected, rankable sword-damage nodes. One research point is available for each Sword mastery level after level 1; the existing qualifying-kill rewards supply the mastery. These points are separate from character attributes and vanilla XP. Purchases are validated and saved by the server, and survive a normal save/reopen.

The first passives apply only to an actual native Epic Fight one-handed sword attack with an empty offhand. Maximum investment gives +10% unconditional damage, +14% total at or above 75% health, or +16% total at or below 35% health. Native attacks, guard and dodge remain available before any purchase. The five existing weapon items retain their native Epic Fight types; only the Sword tree is implemented so far. [Full rules and migration scope](docs/WEAPON_MASTERY.md).

The old player activated skills, X/R casting, F10 cast wheel, skill favorites HUD and custom weapon-attack registration are retired. Their historical data is retained; this checkpoint preserved the separate NPC executor pending the native adapter above. The guide now opens the mastery tree. The build checks rules, dedicated-server GameTests, real native combat and two-process purchase persistence before publishing a preview JAR.

## Previous verified checkpoint — v0.2.85

The combined equipment and NPC skin checkpoint at [`55c9258`](https://github.com/anjo7778/sao-mod/commit/55c92589f7169aaab6c0f0854c50b44f9d351674) passes the full build, **53 Minecraft GameTests**, artwork/package audits and real client verification. Two adventurers generate and clear a field shrine, collect their individually assigned armor, split one funded bounty and walk home. A second client process reopens the saved world and verifies the same cleared shrine, empty registered barrel, exact owned/equipped armor and paid receipt, with repeat payment rejected.

All **46 NPC skins** (41 classic, five slim) were rendered and reviewed in front/back captures. Skin choices, reload/fallback behavior and a custom 1024-pixel player skin passed a separate client restart. Real armor rendering and the separate player skin controls remain intact. The full build also passed the existing Epic Fight, expansion/reopen/player travel, and onboarding/starter/8K-skin persistence gates.

Download the tested `sao-0.2.85.jar` from [build #738](https://github.com/anjo7778/sao-mod/actions/runs/46318439224/artifacts/15332478250). [Verification #100](https://github.com/anjo7778/sao-mod/actions/runs/46318439222) contains the combined dungeon and skin evidence. See [the acceptance record](docs/STAGE_2.md#v0285--accepted-npc-skin-and-equipment-integration) for exact scope, artifacts and the JAR checksum.

This is an accepted controlled encounter and appearance checkpoint. Broad terrain/group/class coverage, mid-encounter restart, crash consistency and long-run balance remain unverified. [PR #2](https://github.com/anjo7778/sao-mod/pull/2) remains a draft against `stage2/party-rewards`; the skin source branch is preserved.

The versioned sections below retain the project's development history.

## Working through ChatGPT / Codex

1. Give ChatGPT / Codex access to this repository and describe the feature you want.
2. Have it implement the change, check the build, and save the code to GitHub.
3. GitHub Actions builds the mod whenever code is pushed. Pull requests also get a build check.
4. Open **Actions → Build SAO Mod**, select a successful run, and download the **sao-mod-minecraft-1.21.1-...** artifact at the bottom of the run page.
5. Extract the downloaded ZIP and place **sao-0.2.88.jar** (or the newer version) in the `mods` folder of a Minecraft **1.21.1 NeoForge** instance. Restart Minecraft to load it.

Java and Gradle are installed automatically on the GitHub runner. You do not need to install an IDE or run Gradle yourself to use this workflow. Minecraft still needs to be installed locally to play and test the mod. GitHub account Actions limits apply; the project does not require a paid service or API key.

You can also start a fresh build from **Actions → Build SAO Mod → Run workflow**. Download artifacts within 30 days, or run the build again to produce a new one. GitHub sign-in and repository access are required to download these artifacts.

## Project versions

| Component | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 (pinned build target) |
| Java | 21 |
| Gradle wrapper | 9.2.1 |
| ModDevGradle | 2.0.148 |
| Mod ID | `sao` |
| Java package | `dev.anjo7778.sao` |
| Mod version | 0.2.88 |

## Local builds (optional)

With a Java 21 JDK installed:

```powershell
.\gradlew.bat --no-daemon build
```

On Linux or macOS:

```sh
./gradlew --no-daemon build
```

The build runs `verifySimulation`, `verifyGeometry`, `verifyFloorLayout`, `verifyCastleGeometry`, `verifyFloorBiomes` and `verifyModJar` as part of `check`; it fails if a simulation assertion or packaging check fails. The finished JAR appears in `build/libs/`. The wrapper downloads the configured Gradle version automatically. The first build also downloads Minecraft and NeoForge dependencies and can take several minutes.

For headless runtime checks, run `./gradlew --no-daemon runGameTestServer`. For local development, the Gradle tasks `runClient` and `runServer` start development instances. Use a separate test world when trying new gameplay changes.

## Where to make changes

- `src/main/java/dev/anjo7778/sao/`: Java source.
- `src/main/templates/META-INF/neoforge.mods.toml`: mod metadata.
- `gradle.properties`: mod name, version, and dependency versions.
- `build.gradle`: NeoForge development and packaging setup.
- `.github/workflows/build.yml`: GitHub build and downloadable JAR artifact.

## Template credits

Based on the [official NeoForge 1.21.1 ModDevGradle MDK](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle), commit `d69737d705926b200c23769f0a674ff6379badb4`. Its MIT notice is preserved in `TEMPLATE_LICENSE.txt`. The new mod's default license metadata is **All Rights Reserved**.

## Stage 1 gameplay loop

Create a new Aincrad world to use the new regional biome palette. Existing saves retain their earlier generator settings. At the center of your highest unlocked floor, use `/sao challenge` on non-Peaceful difficulty to fight its persistent Ravager-based guardian. A real player-attributed kill of that exact guardian unlocks one floor. Use `/sao travel 2` after clearing Floor 1; `/sao travel 1` returns. `/sao abandon` cancels an active encounter, without unlocking anything. No debug unlock command. Boss design and balance are preliminary; unique monsters, arenas, boss bars, NPC raids and physical gates are later work.

Travel now accepts only open-sky, solid-surface arrival points with a walkable neighborhood; the old downward scan could choose an enclosed cavity. If the courtyard is obstructed, travel refuses rather than overwriting the world.

## Stage 2 city prototype

New worlds only: a 608×608-block Town of Beginnings and 384×384 upper-floor capitals, generated per decorated chunk. The central plaza is the initial spawn and unlocked-floor arrival target. Four districts, walled gates, role-based building shells and basic furnishings are initial templates, not working merchants or residents. The city biome has no natural spawns; hostile spawn placement and player/enemy damage across city boundaries are restricted. Start guardian challenges outside the walls within 192 blocks of the perimeter. See [Stage 2](docs/STAGE_2.md). See the NPC prototype below. v0.1.6 saves retain their original noise settings and biome source. New test world recommended.

## NPC population foundation (experimental)

The first visit to each unlocked capital creates persistent resident/adventurer profiles only for that capital. `/sao population` reports saved profiles. These have deterministic identities, names, occupations, assigned locations, personalities, ambitions, needs and bounded social memories. v0.2.2 adds temporary physical projections, initial schedules and greetings; actual combat, commerce, migration and abstract progression remain pending. Identity generator version 1 must not change for already-discovered capitals.

## v0.2.2 NPC prototype

In a generated capital, wait a few seconds: up to 32 nearby profiles materialize as humanoid mobs using local vanilla player skins. They follow initial day/night schedules and bounded local navigation, and can greet a player who right-clicks with an empty hand. Greetings persist once per NPC/player/day and influence relationships. No arbitrary language model or network skin calls. The roster is authoritative; projections are unsaved, invulnerable and carry display-only items (no drops). Unloaded/distant NPCs are not yet simulated over time. No real job output, combat, sleep animation, trade or independent expeditions; no claim of final NPC AI. New build needs runtime verification.

## v0.2.3 local social life

Nearby idle or preparing NPCs can hold short reciprocal conversations, stop and look at each other, and remember friendly exchanges or occasional disagreements. Each pair can meet once per elapsed in-game day, each NPC at most three such encounters per day, and at most one pair per local interaction pass. Memories persist in the existing roster schema. Only nearby players hear the short exchange; no global chat spam. Adventurers with low supplies/equipment seek a market/forge rather than receiving free goods. No actual buying, crafting or repair yet. Initial player dialogue can also reflect stored rescue memories and ambitions. All features require runtime verification.

## v0.2.4 individual routines

Characters have stable early/regular/late/nocturnal/flexible rest preferences with daily variation. Some stay active at night, train, socialize or seek supplies; some rest by day. Unhealthy characters prioritize recovery. This is schedule diversity only, not actual fatigue, sleeping poses, nighttime quests or combat. The project is an autonomous MMORPG adventurer simulation, not a colony-production management mod. Service NPCs support adventurers.

## v0.2.5 autonomous adventurer routine simulation

Visited capitals are processed in bounded round-robin batches (up to eight adventurers per 20 server ticks). Unrepresented adventurers can abstractly practice, prepare, rest and socialize while the world ticks; loaded NPCs are sampled at their actual scheduled destinations instead. Persistent practice points/ranks, fatigue and routine counts are separate from future combat XP and real items. Fatigue can override individual schedules. `/sao adventurers <floor>` reports observed simulation progress even when elsewhere. No chunk force-loading, offline time progression, retroactive reward bursts, fake inventory, dungeon discoveries or boss victories. Unvisited capitals are not allocated. Actual runtime validation pending.

## v0.2.6 independent scouting

Prepared adventurers can start short reconnaissance trips outside a capital on their own. Four gate directions, outbound checkpoint, nearby survey point and return checkpoint. Visible actors use loaded terrain navigation and must arrive before advancing; absent actors can complete the same stages abstractly. Persistent trip counters distinguish fully observed from abstract/mixed returns. A trip costs eight abstract supply points, has fatigue/health early-return rules and cooldown; no real items, combat rewards, dungeon discovery, guilds or boss wins yet. Actor projections remain temporary and invulnerable. `/sao adventurers <floor>` includes scouting status. New runtime verification pending.

## v0.2.7 exploration knowledge

Adventurers retain compact journals of surveyed gate approaches, distinguishing actual observed routes, abstract personal trips and secondhand reports. Future trips prioritize previously unvisited directions; discovery-minded and cautious characters prefer unknown and reported approaches respectively. Friendly same-floor conversations exchange only firsthand accounts. Right-click social dialogue can mention actual journal entries; `/sao recon <floor>` summarizes known reports. Old saves preserve trip totals without invented location records. Low supplies/equipment now trigger preparation at the same thresholds as scouting eligibility. Resupply still requires the later economy system; no free goods. No actual mapped dungeon locations, monster combat or loot. Runtime verification pending.

## v0.2.8 detailed capital architecture

Fresh Aincrad worlds use a versioned detailed capital generator, with eight role-specific styles, mixed stone/plaster/timber facades, directional stair roofs, chimneys, windows, paired beds, improved furnishings, gate lintels, masonry detailing and plaza landscaping. Uses only vanilla blocks; no resource pack or external mod required. Existing v0.2.x capital saves retain their previous generator keys and geometry; no retroactive world edits. Plot positions, sizes, doors, city limits, spawn, routes and NPC identities remain stable. Bed blocks are furnished but autonomous sleep behavior is still pending. This is a modular visual improvement, not organic urban planning or finished handcrafted cities. Runtime visual validation pending.

## v0.2.9 fixed capital building templates

New Aincrad worlds select immutable, versioned, text-layer blueprints for eight distinct building types. Explicit block positions, supported lights, directional stairs, aligned bed parts, correctly oriented furnaces and authored furniture arrangements replace per-lot procedural building shells. Smaller footprints fit inside the existing city plots with unchanged NPC destination coordinates, a clear entry aisle and garden space. The city still assembles plots procedurally, without a resource pack. Older city_detail and city generator keys retain their original geometry. This is a first candidate library, not a fully visually approved set; see [Building template QA](docs/BUILDING_TEMPLATES.md). NPC bed use and advanced services remain pending.

## v0.2.10 lighting and inn layout revision

New worlds select fixed v2 blueprints. Existing v1 files and generator keys remain unchanged. The inn gains five separated sleeping alcoves, a common room and reception counter; all models receive supported lighting based on a conservative air-only propagation check. No resource pack required. Actual runtime visual approval remains pending; the city grid is still too spacious for the intended final capital.

## v0.2.11 compact capital districts

New Aincrad worlds use versioned district generation with additional cottage/townhouse infill, narrower contrasting road surfaces, side alleys and paved neighborhood courts. All reused building layers are unchanged v2 models. Existing primary plot identities, service destinations, gates, spawn and cross-street geometry are preserved; secondary homes do not yet add NPC residents. Original v1/v2 generator settings and files remain frozen. Geometric/route checks and actual Minecraft inspection required; this is a denser grid, not yet a fully organic city.

## v0.2.12 distinctive public courts

New Aincrad worlds use a versioned landmark layout with four fixed public-space designs in reserved empty neighborhood courts: northwest residential garden, southwest covered market stalls, northeast guild square with monument/lecterns, and southeast target-practice yard. The unchanged v2 building templates and primary NPC assignments remain. Courts have supported lights, flower planters, explicit furniture and awning supports, no fluid placement or generated entities. These are physical amenities, not yet functional merchant, guild or training services. Preserve all older generator keys. Structural connectivity and actual in-game checks are required before visual approval.

## v0.2.13 personal goals and venue activities

In landmark worlds adventurers choose persistent practice, scouting or social-contact objectives based on ambition and feasibility. Goals progress from real ledger changes or accepted reciprocal friendly conversations only; deadlines/cooldowns allow replanning. Practice and social goals bias discretionary schedules, not rest, emergency preparation or active trips. A subset visits training yards, guild squares, market courts or gardens. Venue-specific routes use existing connectors, and training actors look toward targets. Loaded activity credit requires actual matching plan and arrival; off-screen routines use the same decisions. No combat XP, fake rewards, trade or guild membership. Old worlds retain existing schedules; old ledgers load with empty goals. Tests and actual client verification required.

## v0.2.23 upward migration prototype
Eligible offscreen adventurers in landmark worlds can independently relocate once to the next already discovered and unlocked capital after completing a personal goal and scout trip. Bound source and destination population; retain stable identity, needs, memories, goal/practice history, and separate local scouting journals. The lifetime ledger stays keyed to birthplace; residence is saved in the population file. No new unlock, physical portal animation, or generated terrain from migration. This is a one-way initial slice, not unrestricted floor travel. Nearby training routes avoid plaza detours; active practice/social objectives defer new scouting starts. Runtime acceptance pending.

## v0.2.15 regional settlements

Fresh Aincrad worlds add four regional hubs to every supported floor: Crossroads Market, Hearthvale, Ironbrook and Wayfarer's Rest. Compact town and village layouts reuse unchanged v2 templates; chunk-aligned sites blend into the terrain and have public lanes, plaza lights and safe-zone protections. `/sao settlements` lists locations on the current floor. Capital identities, city layout and prior generator settings remain unchanged. No regional residents, live trading, long-range NPC pathfinding or teleport services yet. Runtime verification required.

## Experimental Stage 2 regional settlements

New v0.2.23 Aincrad worlds include four regional settlements per floor using the existing v2 template library. A 32-block decoration-free biome buffer is intended to protect the settlement edge from nearby vanilla world generation without extending the combat safe zone. Existing saves retain their serialized biome-source setting and are not regenerated. Regional runtime acceptance is pending; see [Stage 2](docs/STAGE_2.md).

Visited regional settlements now have separate save-backed residents, one per building, with local home/work/rest/social schedules and loaded-only humanoid projections. Merchants, innkeepers and smiths are local characters, not a working transaction economy yet. Regional population and runtime verification are pending.

Regional adventurer journeys are an experimental abstract-travel slice: absent adventurers may choose a regional destination, spend supply points, travel over elapsed simulation epochs and return. At the destination they can be projected as the same character using local paths, without forced chunks. `/sao journeys <floor>` reports activity. Actual wilderness walking and service transactions are not implemented.

NPC economy prototype: 100 starting Col per adventurer, finite shop stock, paid supply replenishment and equipment-condition repairs. NPC-only simulation units, not player items or inventory trading. Transactions require an open local merchant and verified arrival when visible; distant transactions can run without loaded chunks. `/sao economy <floor>` reports sales and funds. 

NPC guild economy extension: each discovered capital has a finite 1,200 Col treasury and wholesale reserves of 256 supply packs and 128 repair units. A newly completed reconnaissance earns 10 Col if the treasury can fund it; an exhausted shop can buy up to six reserve units with its own receipts when a buyer arrives. These are simulation units and a finite bootstrap reserve, not farmed or crafted Minecraft items. No retroactive rewards or free restocking. Income from combat, player transactions, renewable goods and actual quest contracts are still pending.

Physical melee hunt prototype: prepared projected swordsmen, knights and assassins on a real scouting survey may accept one nearby vanilla hostile monster as a guild quarry. The actual attributed death pays 10 Col from the same finite treasury, with durable condition wear and bounded nonlethal injury/retreat. No simulated kill, generated hunt mob, custom model, boss unlock, combat XP, permanent death or player quest UI yet. Runtime verification pending.

Class combat candidate: distinct melee intervals/reach, knight damage reduction, and archers using actual noncollectible vanilla arrows, charged against existing supply points. Arrows are restricted to their live quarry contract, expire after the encounter or owner unload, and cannot intentionally damage other actors. No magic, custom monsters or item-based ammunition yet. Runtime acceptance pending.

First custom field monster candidate: Frenzy Boar (`sao:frenzy_boar`), with original cuboid geometry, a hand-authored procedural pixel-art atlas, walk/head/attack animation, vanilla melee goals and custom boar tusk (`sao:boar_tusk`) loot. Loaded wilderness spawn attempts are bounded and safe-zone aware. No third-party assets or external pack. Client rendering, real spawn and actual loot need runtime verification.


## v0.2.64 — Sonic Leap candidate

The sixth initial sword skill is being ported to the optional Epic Fight backend. At sword mastery 7, select Sonic Leap with M → Skills or cycle with B, then press X against a valid hostile with a clear ground approach. The action uses real collision-aware movement and the actual Epic Fight collider, with normal reach and measured advancement required at impact. No new skin changes. Build and runtime acceptance pending; see [RPG system design](docs/RPG_SYSTEM.md).


## v0.2.65 — sword proficiency candidate

Use actual unlocked sword techniques to earn five bounded proficiency ranks. M → Skills displays the rank and next mastery/use prerequisite; base skill unlocks remain unchanged. Complete all hits to earn one use; higher ranks add at most 12% skill damage. Players and NPCs share the progression rules. No skin changes. Build and runtime acceptance pending.


## v0.2.66 — Creative testing candidate

A local owner-only SAO sword test lab is available through `/sao test on` in Creative with the pinned Epic Fight integration and cheats. Temporary mastery/ranks, optional stamina/cooldown costs, one reusable training dummy and animation-only preview allow testing without modifying the real RPG or combat ledger. See [RPG system design](docs/RPG_SYSTEM.md) for commands and restrictions. Use a disposable test world. Runtime verification pending.


## v0.2.67 — expanded sword roster candidate

Six additional sword techniques extend the skill tree to twelve: Twin Fang, Cross Slash, Tempest, Rising Arc, Starfall and Eclipse. Intermediate, advanced and master unlocks combine actual sword mastery and branch proficiency. Up to six separately confirmed strikes per skill; no extra damage source. Skills menu page 2 and existing Creative test commands expose the new techniques. Older cooldown saves migrate without losing their original timers. Build and graphical verification pending; see [RPG system design](docs/RPG_SYSTEM.md).


## v0.2.68 — animation and input repair candidate

Creative test mode now automatically selects Epic Fight battle mode; X casts on a valid owned dummy or previews the selected skill without damage if none is available. `/sao test cast <skill>` provides a direct command fallback. The Epic Fight menu-opening free-hand gesture is restored through its own skeletal render paths. Real client captures and short MP4 evidence are part of the new acceptance gate. Build/runtime verification pending.

### Local action diagnostics (0.2.70+)
With an automatically collected Studio test session, the client logs mapped SAO gameplay actions and authoritative combat results in a small local `actions.jsonl`. Automatic clips start before the menu/skill/guard/dodge decision when video capture is enabled. F9 is optional; typed input and desktop activity are not recorded. No upload takes place from the mod.


## v0.2.71 — basic sword choreography candidate
Four original anticipation/follow-through profiles wrap the verified Epic Fight contact motion; twelve skills retain their hit counts, costs and unlocks, with differentiated impact colors. Real gameplay capture and full regression verification pending. No Test Studio update required.


## v0.2.72 — physical key-input regression candidate
X remains an additional Creative developer-test shortcut regardless of saved skill binding. Normal play respects remapping, shows the actual key, and diagnoses documented-default mismatch or a blocked menu press. CI now exercises real focused-window keyboard delivery. Existing Studio 0.4.7 reports are compatible.


## v0.2.73 — canonical sword path candidate
Six basic/combination sword techniques now define actual blade trajectories and use the same skeletal clip for visual movement and real collider. Test dummy keeps visible damage and explains previews. Original effects and animations still require graphical review; full acceptance pending. No Studio update required.


## v0.2.74 candidate
Author the remaining six advanced sword techniques on a separate branch from verified build 447. All twelve now have upper-body blade trajectories, with real weapon collisions, original progression and damage rules, and improved post-render visual evidence. Candidate not yet verified; no Studio update required.


## v0.2.75 candidate
Preserve verified v0.2.74 blade contact paths while authoring continuous preparation/recovery between consecutive strikes. Local Studio clips now use fresh post-render samples with the original private report format and bounded capture budget. Full acceptance pending. No Studio update required.


## v0.2.76 candidate
Add bounded footwork accents and free-arm balance to the authored sword animations, preserving the actual weapon transform and existing combat rules. Sonic Leap keeps its verified dash legs. Full-body spins, terrain-aware foot placement and visual review remain. Full acceptance pending; no Studio update required.


## v0.2.77 candidate
Full-model turn offsets between selected combination strikes, with no added rotation in the actual contact window. Fair local recording quota and skill-length-aware PNG clips preserve Studio compatibility. Build 450 is the prior fully verified release; this candidate still requires full acceptance.


## Extended foundation candidate

Stage 1B tracks expandable saves and shared HD-avatar/input foundations while retaining the existing Stage 2 code. The local F8 avatar wardrobe keeps standard Minecraft rigs and its existing cosmetic options. Existing schema 1 local cosmetic profiles remain readable; explicit changes save schema 2 stable race and ancestry IDs. The bundled NPC skin library now supplies persistent local shared appearances; broader NPC customization remains separate work. Only use a preview artifact from a successful full build and graphical acceptance run. See [Stage 1 status](docs/STAGE_1.md) for current evidence and [HD avatars](docs/HD_AVATARS.md) for supported local formats.


The Stage 1B NPC avatar candidate persists built-in cosmetic choices by roster UUID, preserving the original base skins. Existing worlds migrate without changing NPC progression or equipment. Full character creation, new ancestry catalogs, curated skin packs and graphical acceptance remain separate tasks.


The F8 wardrobe now previews 3D choices until Apply 3D; Cancel discards those choices. PNG operations still save immediately. The optional Identity tab confirms an RPG display name and preferred starter weapon in the world; it grants no equipment and changes no account name. First-entry onboarding and a safely persisted initial equipment grant are still pending.


For the candidate first-entry flow, select **Aincrad Adventure (Character Creation)** as the world preset when creating a new survival world. Existing Aincrad worlds do not automatically enter onboarding or receive a starter kit. After appearance and identity confirmation, Link Start requests one real server-validated kit. Reopen F8 / Identity to resume if dismissed. First-entry runtime/visual/restart acceptance remains pending.


The Stage 1B skill wheel candidate defaults to **F10** (the G502 sniper button assignment). B opens sword favorites; hold F10, flick and release, or hold F10 and press 1–8. X remains legacy while the new workflow is tested. Rebind the modifier in Controls; duplicate bindings are refused. Actual client and visual acceptance remain pending.


Camera candidate: open M > Settings > Camera > Configure camera. With Epic Fight, Apply changes its own client TPS settings (centered or shoulder modes) and preserves its existing camera ownership. Without Epic Fight, optional native centered distance uses vanilla collision with smooth outward recovery. F5 still switches view. This is an initial camera slice pending runtime and visual tests.


The first-entry candidate now includes an original animated Link Start with a skippable/reduced-motion presentation and optional persistent beginner guide (M > Settings > Guide). The guide observes real game actions and never grants items or experience. NPC skin overrides can be supplied via local resource packs; see docs/HD_AVATARS.md for stable filenames and UV limits. New HD relief and revised captures need graphical verification.


The RPG character studio candidate replaces F8's previous small wardrobe and separate identity popup with one full-screen creator. First-entry and existing-world customization use the same real 3D preview. PNG changes are staged until explicit confirmation. Only supported cosmetics are offered; editable individual face features are not yet implemented. Actual graphical acceptance is still required.


Current player skin import candidate: first-entry creator asks for a local square Minecraft UV PNG, any multiple of 64 up to **8192×8192**. Import via picker or drag/drop; explicit account fallback available. F8 reopens the studio. No scaling or custom mesh import. NPC textures retain their lower separate budget. 8K uses up to 256 MiB for one decoded RGBA image, plus its GPU allocation and temporary import overhead. Actual client verification pending.


RPG skill-wheel presentation candidate uses distinct technique icons, fixed radial slots, actual per-skill readiness/cooldowns and Skill Connect indicators. B directly assigns learned skills and toggles the optional favorites HUD. The verified F10 gesture and shortcut controls are retained; new visual acceptance is pending.


Physical skill-wheel acceptance: the owner confirmed their G502/F10 mouse-flick control works in game and approved manual hardware acceptance. Automated tests retain physical F10 hold/release and the actual selection, renderer, synchronized attack, damage/cost and save/reopen assertions, but deliver the motion delta through the production adapter in ordinary CI. Set `SAO_PHYSICAL_WHEEL_PROBE=1` to require virtual X11 pointer delivery as well. The prior X11 timeout is documented separately; manual acceptance is not an automated mouse pass.


Stage 1B integrated baseline v0.2.77 passed build 508, with physical G502 motion accepted manually by the owner. v0.2.78 starts the Stage 2 voluntary NPC party candidate: mutual trust and independent willingness create persistent local parties of up to four through real reciprocal encounters. /sao parties <floor> lists actual group memberships; no group loot, combat bonuses or forced grouping. New tests and actual long-running client acceptance remain pending. Small radial-footer layout correction carries forward the verified combat controls.


v0.2.79 candidate adds autonomous party reconnaissance: shared gate rendezvous, spaced destinations, actual live-member arrival barriers, supply-funded departure, scouting/return, retreat, and persistent fully observed versus abstract group knowledge. Existing solo routines remain available, with no fabricated group combat rewards or item production. /sao parties <floor> shows group missions. Actual live group travel and extended simulation acceptance pending.


A dedicated physical party reconnaissance probe now requires two actual CityNpc members to rally, walk through an existing gate, survey and return with one genuine observed completion and five real client screenshots. Only the initial party/rally is a controlled fixture. The normal live coordinator owns all subsequent movement and costs. Verification pending.


v0.2.80 candidate adds real shared quarry melee contracts for fully represented all-melee adventurer parties. Existing native sword combat remains authoritative; only real confirmed contributions and actual deaths count, and injury causes retreat. No group loot/currency duplication, automatic mage/archer attacks or abstract combat victories. Actual party-combat verification pending. Sonic Leap retains its hard travel/collider limits with a conservative drive-speed repair.


v0.2.81 candidate improves shared-quarry melee tactics with separate approach lanes, rotating real attack openings, and a wounded-member fallback behind a healthy companion. Existing combat validation and real retreat remain authoritative; physical cooperative combat/retreat are not yet accepted. The earlier v0.2.80 full regression build is green; dedicated combat tests need this retest.


v0.2.82 candidate improves group combat on real uneven terrain with reachable, cached approach positions, uninterrupted combat gaze, and a legal in-range fallback. v0.2.81 full integration and wounded-member retreat passed; both-member cooperative damage still needs the dedicated retest. Actual hit and movement checks remain intact.


v0.2.82 accepted cooperative melee and wounded-member retreat in real client tests. v0.2.83 candidate settles one treasury-funded group hunt bounty among confirmed contributors in the existing spendable wallet, with conserved Col and no duplicate solo reward. Party item loot and XP remain pending. Actual community/owner-supplied NPC skin artwork is the next prioritized Phase 2 content slice; local renderer support already exists, but the curated assets and visual verification are still pending.


v0.2.85 adds a bundled, attributed library of 46 community NPC skins (41 classic, five explicit slim adaptations). Nearby NPCs keep personal appearances across resource-pack expansion and normal save/reopen; occupation and equipment do not choose skins. NPC relief work is queued outside render callbacks with bounded caches. No in-game account or asset downloads are required. See [NPC skin library and verification](docs/NPC_SKIN_LIBRARY.md), [artwork credits](docs/NPC_SKIN_CREDITS.md), and [local-pack instructions](docs/HD_AVATARS.md).
