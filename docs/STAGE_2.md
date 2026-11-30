# Stage 2 — Living world (D, F, G, H)

Stage 1 v0.1.6 remains the verified baseline. Experimental v0.2.0 is developed on stage2/settlements. No user testing required for development; cloud CI and real client verification before main integration.

| ID | Task | Source status |
|---|---|---|
| D1 | Town of Beginnings, central spawn | 608×608 plan, flat terrain, explicit plaza spawn, per-chunk building generation |
| D2 | Capital on each upper floor | 384×384 layout and theme material palette |
| D3 | Regional towns, villages, outposts | Pending |
| D4 | City safe zones | Spawn placement and entity-caused damage restrictions; guardian outside wall |
| D5 | Roads, gates, districts and buildings | Prototype grid, seven role-based lot types |
| D6 | Teleport plazas | Existing gated travel targets center; physical portal UI pending |
| D7 | Furnished and functional buildings | Basic interior fixtures; real jobs, service and detailed designs pending |
| F1–F4 | Identity, persistent needs, goals, decisions | v0.2.1 experimental roster branch adds save-backed immutable profiles, visited-capital discovery, needs and utility decisions; physical entities pending |
| G1–G3 | Relationships, memories and dialogue | Persisted bounded memories and relationship calculations; live social event dispatch and conversations pending |
| H1–H3 | Schedules, movement, daily activities | Pending |

Capital generation uses stable floor addressing, a city biome, a blended flat density region and one decoration feature writing only the requested chunk. No global placement task or per-floor dimension. The first city uses 608-block square and upper capitals 384 blocks; these sizes are provisional. No NPC populations, real shops, terrain-adapted organic street plans, canals or detailed handcrafted designs yet. Current feature can be affected by other mods' worldgen and neighboring feature spillover. Safety rules cover standard hostile spawn placement and entity-caused attacks, not arbitrary commands, all modded damage sources, environmental damage or total grief protection. Guardian encounters must occur outside safe zones. New worlds only for new generation. Verify actual spawn, adjacent chunks, interiors, city protection, guardian progression, travel and save/reload before acceptance.

## NPC roster prototype

100 residents + 48 adventurers for Floor 1; 36 + 24 for a typical upper capital. Counts are tuning defaults, not loaded entity counts. Generate only when the player visits an unlocked capital; no global preallocation or automatic distant AI tick. Versioned separate SavedData stores all visited profiles and mutable state snapshots. Test deterministic generation, identities, memory idempotency, needs and NBT round trip. No automatic conversation, real NPC rendering or actual job actions yet. Cloud test results required before merging.

## v0.2.0 settlement verification
Build 46077361153 passed compilation, layout checks (100 starting plots; 36 sampled upper plots; seven roles) and 6 GameTests. Actual graphical run 46077450200 passed city spawn, floor 1 and floor 2 generated plaza, roads, wall/gate, doorway, furnishing, hostile-spawn event rejection, player-attributed damage cancellation, guardian challenge outside safe zone, real death unlock and upper capital arrival. Screenshots show a plain repetitive building prototype; architectural detail and organic city plans still need work. Not yet verified on the new NPC branch.

## v0.2.1 roster verification
Run 46077737385 passed 60,088 generated NPC records across 1,000 capitals and all 7 Minecraft GameTests, including the population/memory NBT round trip.

## v0.2.2 entity slice — verified initial client behavior
Custom humanoid entity and client renderer using built-in player textures; independent UUID/name binds to roster. Nearby-only projection budget (4 per reconciliation, 32 around an active player), loaded chunks only, no permanent entity save or forced chunks. Basic schedules and road waypoints, initial work/training item poses, right-click contextual greeting, persistent once-per-day relationship change, rest recovery. No real job output, sleep pose, equipment economy, death, independent guilds, parties, distant simulation or complete city navigation yet. No custom skins yet. User-visible results need actual client probe before acceptance.

Build 46079042677 passed all eight GameTests and 8,462 schedule waypoints. Client run 46079113692 verified 32 visible NPCs, 148 profiles, actual player greeting memory, 12 daytime movements, 32 rest activity transitions, 29 movements after schedule change and preserved profile after leaving. Screenshot confirms player-style rendering; buildings and clothes still provisional.

## v0.2.3 social slice (verified)
- Reciprocal NPC-to-NPC conversations in loaded city space, physical pause/look, same-floor checks, line of sight, personality and trust, local chat only. Three contacts per actor/day, one per pair/day, at most 64 eligible pair checks and one exchange per five-second pass. Uses elapsed game time for NPC social days. Atomically records both memories, bounded to existing 128-event window, with NBT persistence.
- Friendly encounters and disagreements affect trust/friendship. Topic depends on job/ambition, not fake world events. Player dialogue can reference stored rescues and ambitions. Low-supply/poor-equipment adventurers seek real market/forge plots; no free items or trade implementation.
- Still no actual beds, meals, inventory transactions, off-screen routine simulation, unique skins or finished architecture. Client run 46082483181 passed actual autonomous reciprocal conversation, saved social state replay rejection, greetings, movement and schedule transitions.

## Scope decision and v0.2.4 flexible routines

The user agreed that the project must feel like a singleplayer MMORPG, not a colony simulator. Keep generated cities, characters, social memories and relationships. Prioritize autonomous adventurer goals, progression, independent expeditions, gear, companions, quests and competition. Simple service NPCs support the player and other adventurers; do not expand into complex worker production chains or colony management.

Replace universal nighttime rest with stable early, regular, late, nocturnal and flexible preferences derived from existing NPC identities. Rest windows vary by day; unhealthy NPCs prioritize recovery. Awake adventurers can train, socialize or seek needed equipment/supplies at night. Some innkeepers and healers can operate at night. No new identity fields or save migration. Rest means a routine/destination, not a verified sleep pose or fatigue model; outdoor adventuring, emergency exceptions, meals, commerce, actual beds, persistent fatigue and off-screen progression remain future slices. New tests require both awake and resting characters at midnight, daytime rest, deterministic schedules and existing need/route invariants. New build and client results pending.

## v0.2.4 acceptance
Build 46083004230 passed ten GameTests and mixed midnight routine checks; client 46083039202 verified 26 resting, 6 awake and 24 moved after schedule change. Actual reciprocal social interactions and persistence were also verified.

## v0.2.5 independent-world routine slice (pending verification)
Visited, unlocked capitals only; round-robin up to eight adventurers per 20 ticks, one sample per 600 elapsed ticks per actor, skipping backlog instead of granting retroactive rewards. Ledger persists practice rank, fatigue, preparation/rest counts, update count and last activity; fatigue can cause recovery before training. Unrepresented adventurers abstractly follow routines and can converse with nearby-in-plan unrepresented peers via existing reciprocal, daily-budgeted memory rules. Visible characters use actual destination/activity checks for sampled credit. No chunk loads from simulator, no offline clock, no automatic floor unlocking, combat level, real loot, quest, dungeon or guild outcomes. `/sao adventurers <floor>` displays results. Test bounded updates, duplicate epochs and reload, plus real client away-from-city behavior. Full RPG progression and independent expeditions remain separate.

## v0.2.5 client verification
Client 46083423115 passed actual off-screen progression: 84 abstract updates and 52 practice points after the player left, without nearby projections, and ledger NBT round trip. Main build 46083386713 passed 11 GameTests and 578,880 pure routine updates. Dedicated server run 46083513546 passed independent progression of 48 and 24 adventurers on two capitals with zero connected players, no loaded upper chunks, and an identical restart snapshot (144/72 updates, 56/12 practice, 74/36 memories).

## v0.2.6 autonomous reconnaissance (verified initial slice)
Prepared, rested adventurers may independently choose a gate and a short outside survey, spending abstract supply points. Persistent outbound/survey/return phases with fatigue recovery, timeout-to-return, cooldown and observed-vs-abstract completion counts. Loaded actors attempt to navigate actual terrain through gates and only advance on arrival; absent actors progress abstractly. Nearby active expeditions can be projected outside city walls without loading new chunks. No combat, real loot, actual dungeon discovery, full wilderness route or boss unlock. This is a first short scouting slice, not a complete adventuring system. Ledger schema 2 loads schema 1 with an idle trip. Test ordinary routes, cooldown, duplicate epochs, no fake visible arrival and migration. Runtime outside movement and persistence must be separately verified.

Build 46083996434 passed 12 GameTests, 99 simulated starts/returns and 297 route waypoints. Controlled-start client run 46084074631 verified a physical east-gate crossing, survey and return (one fully observed expedition). Dedicated run 46083938242 verified 34 and 9 autonomous abstract completed trips, correct supply costs, no loaded upper chunks, no floor unlock and identical restart digest.

## v0.2.7 knowledge and autonomous direction choice (verified)
Per-adventurer three-mask journal (personal surveyed, physically observed, reported), stable gate directions, bounded storage, recorded only on successful return. Abstract surveys are not terrain observations. Friendly reciprocal encounters can exchange firsthand accounts; hearsay is not forwarded as firsthand. Route choice favors personally unvisited approaches, with risk/discovery preferences choosing known reports vs unknown routes. Existing schema 1/2 ledgers load without invented history. Preparation thresholds match scouting eligibility; no replenishment until the economy has a legitimate source of supplies. `/sao recon <floor>` reports aggregated knowledge; idle social NPC dialogue can mention their own account. This remains a four-gate reconnaissance prototype, not full floor discovery, combat or an economy. Verify journal invariants, NBT, actual two-floor autonomous knowledge exchange and persisted state before acceptance.

Build 46084883609 passed all 13 GameTests and 139,264 journal checks. Dedicated run 46084906239 verified 48 completed autonomous trips, 52 reported directions, 17 multi-direction scouts and identical saved state after restart. No upper chunks loaded or physical observation claims from abstract trips.

## v0.2.8 city architecture pass (not accepted visually)
New city_detail noise settings select richer chunk-local architecture using the original plot geometry. Legacy city noise settings retain v1 generation. Eight styles, actual oriented stair roofs, mixed masonry, timber/plaster, windows, chimneys, bed pairs, role-specific interiors, crenellated gate lintels, decorative plaza arch and planted corners. Vanilla blocks only, no new external mods or resource pack. Keep center and entrances clear, unchanged NPC destination/road/gate geometry, and bounded height; no existing block replacement. Tests verify all seven sampled capital layouts, roof cells, bed pairing and spawn/road clearance. Actual client screenshots and NPC/guardian regression tests still required. Future: organic districts, regional settlements, landmarks, detailed custom assets, service UI. Do not claim genuine sleeping or upper-story interiors from beds or tall facades.

Build 46085786974 passed 13 GameTests and geometry checks, but visual probe 46085805093 failed at the guardian entity lookup. Screenshots showed overly large, dark, sparsely furnished interiors. Do not treat the detailed city as accepted.

## v0.2.9 fixed template library (candidate)
User approved a library-first approach: use authored, frozen building layers, deterministic placement, validated geometry/orientations, actual Minecraft inspection before accepting any template. First eight candidate layouts, smaller footprints and explicit fixtures with light sources. Stable plot coordinates and city routes preserve previous adventurer systems. New generator keys select templates; old saves retain legacy/detail geometry. No new mandatory resource pack or third-party assets. Runtime test must exercise all eight actual builds, light, functional orientation, beds, paths and screenshots. See BUILDING_TEMPLATES.md. Expand toward 30–50 only after quality acceptance. No rotations in this slice; new rotations require their own validation. Stage 2 goals still include regional settlements, long-term adventurer goals and migration.

## v0.2.9 verification and visual rejection
Build 46086601262 passed 13 GameTests. Client run 46086635777 validated cottage and townhouse actual states, lighting and NPC paths but failed inn minimum block light (5, required 6). Screenshots show improved roof geometry but sparse interiors and excessively wide/empty lots. Dedicated run 46086753589 compared 67,112 actual states per floor across 8 styles, preserved exact hashes after restart and retained a test block edit. Library not yet accepted.

## v0.2.10 template v2 candidates
Keep all v1 assets and keys unchanged; new worlds use versioned v2. Add supported pendant lighting and conservative modeled block-light floor of 8; five inn sleeping alcoves, common seating and reception. Preserve all plot identities, service points and roads. Run full actual visual probe again at unchanged or stricter lighting threshold. Runtime save/reload must be retested for v2. Compact/organic city layout and further artistic detailing remain pending; no template accepted solely by math or build.

## v0.2.10 actual acceptance evidence
Build 46087116462 passed 13 GameTests, 135,360 layer cells over v1 and v2, all modeled v2 light checks. Runtime 46087150117 passed all eight floor-one exact block states, minimum actual block light 9–10, real entrance-to-destination path creation, NPC presence, real guardian kill and upper-floor travel. 19 actual screenshots archived. Dedicated 46087169590 preserved 134,224 real block states across two floors after restart plus a test block edit. Visual review: inn has functioning room divisions, roofs/windows coherent and interiors lit; other service rooms remain sparse and roofs repetitive. Structurally verified templates are suitable for layout prototyping; artistic approval and advanced rooms still pending.

## v0.2.11 compact district experiment (pending tests)
Versioned city_districts generator adds exact unchanged v2 cottage/townhouse infill in gaps between original primary plot columns, with deterministic open courts, narrow paving strips and side alleys. Preserve city envelope, main gates/plaza, all canonical plot coordinates and NPC destinations. Primary and extra footprints must not overlap or be clipped; cross streets remain clear and all existing waypoints and doors must connect to the central plaza. Extra homes are scenery until real lodging assignment exists; no inflated NPC counts. Reuse verified templates rather than expand the library prematurely. Actual city density and paths require client regression test. Keep all older generator keys unchanged.

## v0.2.11 structural verification
Build 46087584955 passed 13 GameTests, 316 primary plots + 266 infill across seven sampled capitals, 1,141,532 connected positions and 3,560 existing route waypoints. Starting city 184 buildings; floor 2 65. Runtime district acceptance tracked in run 46087660868.

## v0.2.12 district landmarks (candidate)
Four fixed public-space layouts reuse deliberate empty infill courts without modifying existing v2 buildings. Residential garden, market awnings, guild monument/lecterns, target yard. All fixtures have explicit states and supports; no simulated shop transactions or XP rewards. New city_landmarks generator keys; legacy city_districts keys unchanged. Structural acceptance checks all site boundaries, supported furniture, canopy support, connected walking positions and existing NPC routes. Actual Minecraft block-state, path and visual inspection still required. Region towns, long-term adventurer goals and migration remain Stage 2 work.

## v0.2.13 personal objectives and active district venues (candidate)
Persistent bounded goals (practice points, completed reconnaissance, friendly adventurer conversations) chosen by ambition, with deadlines, completion/expiry counters and cooldowns. Goal credit follows actual practice ledger updates, actual completed trips (abstract vs observed still tracked separately), and accepted reciprocal social encounters. No pretend quests or combat rewards. Landmark-world discretionary routines use public training yards, guild squares, market courts and residential gardens; existing worlds use previous schedules. Rest, health/supply/equipment needs and active scouting take precedence. Connect court routes via north entrance and existing horizontal roads. Goal schema 4 reads schemas 1–3 with empty goal state. Add checks for priority, goal credit/expiration, route endpoints and persistence. Real-world venue path and behavior testing pending. Migration and regional settlements remain pending.

## v0.2.14 upward migration (candidate)
Fix v0.2.13 venue probe failure: local approach routes no longer detour through the plaza; practice/contact goals defer new scouting. First conservative migration: absent actors only, one upward move after completed scouting and personal objective, healthy/rested and adequately supplied, appropriate ambition/courage; only discovered unlocked landmark destination, source floor retains >=12 adventurers, destination <=48. Residence and birthplace separately persisted in population schema 2; legacy schema 1 readable. Lifetime ledger remains under birth floor (no cross-file relocation of progression); current/archived local journals scoped in schema 5; legacy schemas readable. Preserve relationships and goals, assign an existing inn destination. No automatic discovery/unlock, new rewards or visible portal travel. GameTests cover transfer/save/load and journal isolation; dedicated test of autonomous relocation required. Regional settlements remain pending.

## v0.2.13–14 runtime acceptance
Dedicated 46088346505 (v0.2.13 initial) passed 72 adventurers over 58,000 ticks, 144 completed goals, 215 scouting returns, 1,541 sampled venue plans, exact restart state. Client 46088866375 after detour fix passed actual training-yard arrival in 181 ticks and physical practice credit. v0.2.14 build 46089003514 passed 15 GameTests and 44 migration candidate checks. Dedicated 46089099470 used a controlled eligibility fixture, proved locked floor rejection, then actual simulation transfer of one identity with source 47/destination 25, retained memories, practice and scoped journal; identical restart, no upper chunk loading.

## v0.2.15 regional geography (candidate)
Four deterministic hubs per floor: market town (8 buildings), three villages/refuges (4 buildings each). Chunk-aligned envelopes, distinct services, unchanged v2 templates, central connected lanes, no overlapping capital or edge. Versioned new regional density graph and optional biome-source setting keep earlier worlds unchanged. Regional safe zones separate from capital population detection; no synthetic residents or transactions yet. `/sao settlements` lists coordinates, not generated/discovered history. Validate layouts, actual generation/paths, terrain edge and safe zones in Minecraft; regional NPC services and travel remain pending.


## v0.2.16 regional edge candidate

v0.2.15 build [46089487855](https://github.com/anjo7778/sao-mod/actions/runs/46089487855) passed; client [46089542911](https://github.com/anjo7778/sao-mod/actions/runs/46089542911) failed a road/foundation assertion at (-1040,97,0), the west boundary of Ironbrook. The failure did not distinguish obstruction from ground loss. A two-chunk decoration-free biome buffer is a targeted candidate for neighboring vanilla feature spillover; not a confirmed diagnosis or a guarantee against modded features. New presets opt in via a serialized optional flag (legacy defaults false); noise settings, safe-zone bounds, authored templates and existing chunks are unchanged. Geometry checks cover exact buffer boundaries. Repeat the actual client test without weakening any road or template assertion. Regional services remain deferred until runtime verification.

## v0.2.16 runtime acceptance

[Build 46089893175](https://github.com/anjo7778/sao-mod/actions/runs/46089893175) and [client 46089919130](https://github.com/anjo7778/sao-mod/actions/runs/46089919130) passed. All eight actual settlements on Floors 1 and 2: 324,856 exact template states, 40 entrance paths, exact cobblestone road/air checks, safety and decoration buffer checks, 16 screenshots. This is structural/runtime acceptance, not new artistic approval; screenshots not inspected in this continuation.

## v0.2.17 regional resident candidate

Discover a separate roster on visiting an unlocked regional site: 8 market-town residents and 4 per village/refuge (20 per fully visited floor). One identity per actual building, independent ID namespace, unchanged capital IDs and capital-only adventure ledgers. Schema 3 reads schemas 1 and 2 with no invented regional discovery. Local mixed work/rest/social schedules, bounded geometry-aware routes and existing loaded-only projection budget. Local reciprocal memories reuse existing social rules but cross-site exchanges are refused. No real service inventory, paid transactions, offline resident activity, new adventurer rosters or intersettlement travel. Verify real regional NPC presence, movement, dialogue and save/reload before acceptance.

## v0.2.18 regional journeys (candidate)

v0.2.17 build [46090726136](https://github.com/anjo7778/sao-mod/actions/runs/46090726136) passed. Graphical regional resident acceptance [46090776506](https://github.com/anjo7778/sao-mod/actions/runs/46090776506) was still pending when this slice began. Capital adventurers may independently choose up to four different regional destinations per current floor based on needs, ambitions and readiness. Supply cost is charged once at departure; abstract travel duration is distance based, only while unrepresented. Arrival initializes the regional roster without loading chunks or claiming a physical discovery. Visitors can be projected with the same UUID in the regional settlement, use existing local paths and greet the player; visible characters cannot depart abstractly. No concurrent scouting/migration, no combat/loot/transactions, no objective reward or fake terrain observations. Schema 6 reads schemas 1–5 without invented journeys. Verify pure transitions and save/load, then real autonomous travel, no chunk tickets and destination projections. Long-distance physical navigation, merchant trade and cross-roster conversations remain later work.

## v0.2.19 finite service economy (candidate)

Regional-world adventurers begin with a one-time 100 Col allocation; merchants offer 24 supply packs (12 Col, +24 supply points) and smiths 12 repairs (18 Col, +25 equipment condition). Finite stock and exact derived receipts, buyer needs and wallet persist atomically in population schema 4; legacy saves start with unused allocations. Purchases require matching work destination, open shop and funds, one per buyer epoch; if either actor is projected both must be present, at destination and within sight, otherwise no nearby player may observe a simulated purchase. Route selection prefers open stocked merchants; regional visitors can use appropriate local providers. No supply creation by repeated preparation, free repairs, restocking, income, actual Minecraft items or player shop UI. Completed scouting and regional journeys cause small condition wear (4/2). Build and persistence checks required, then dedicated autonomous transaction and client tests. The finite starting economy is not sustainable until combat/quest rewards and restock sources exist.

## Verified v0.2.17–19 results

Regional client [46091014923](https://github.com/anjo7778/sao-mod/actions/runs/46091014923): all 40 NPC projections across 8 sites, 48.65 blocks of physical movement, destination reached within 4 blocks after 1,061 server ticks, real greeting handler updated persistent memory. Regional dedicated [46091087211](https://github.com/anjo7778/sao-mod/actions/runs/46091087211): controlled readiness fixture, autonomous four-phase round trip to Wayfarer's Rest, one supply debit, local roster and exact restart, no forced or regional chunks. Economy build [46091372598](https://github.com/anjo7778/sao-mod/actions/runs/46091372598) and dedicated [46091425702](https://github.com/anjo7778/sao-mod/actions/runs/46091425702): controlled low-needs fixture, two supply purchases and one repair, balance 58 Col, receipts 42 Col, supplies 58, equipment 45, identical restart. Visible transactions and visual artistic approval still pending.

## v0.2.20 guild economy extension (candidate)

Standing guild reconnaissance commission: 10 Col per newly completed existing scouting trip, drawn from a finite 1,200 Col capital treasury, not combat XP or a claimed dungeon kill. Claim watermark persists with wallet and wear; missed/unfunded claims do not create backlog. Existing historical completions are not rewarded. Wholesale reserve 256 supply packs/128 repairs per capital, sold at 8/12 Col per unit to a depleted local or regional shop in batches up to six, using its own receipts. Refill and retail sale commit together in population schema 5. No currency creation beyond explicit starting allocations, no infinite restock, no new item stacks. Schema 4 and earlier preserve existing orders, stock and needs; new allocations begin once. Test treasury/stock conservation, replay, empty reserves, migration and actual independent service cycles. Renewable stock generation and real combat/quest reward sources remain later work.

## v0.2.20 verified guild cycle

[Build 46091718569](https://github.com/anjo7778/sao-mod/actions/runs/46091718569) and [dedicated 46091756710](https://github.com/anjo7778/sao-mod/actions/runs/46091756710) passed commission, wholesale debit, retail purchase and restart conservation using a controlled readiness/depleted-shop fixture.

## v0.2.21 real monster hunt candidate

First physical quest slice: eligible projected melee adventurers at a scouting survey can select one existing nearby zombie, husk, spider or skeleton; no spawning, no credit for abstract travel, no boss/guardian targeting and no combat in safe zones. A bounded three-epoch survey hunt window, vanilla melee damage, restricted retaliation and durable health/retreat (nonlethal clamp, no permanent death), actual matching death attribution, a 10 Col treasury-funded bounty and 2 equipment wear. One contract per survey, one active claimant per quarry, saved status and wallet counters in population schema 6; old saves remain compatible. No fake loot, combat levels, real player quest board, custom models, ranged/magic classes or remote combat yet. Verify real kill, actual damage, rejection of unrelated kills and restart before acceptance. Pure GameTest fixture exercises only settlement/persistence, not physical combat.

## v0.2.21 verified melee hunt

[Build 46091946304](https://github.com/anjo7778/sao-mod/actions/runs/46091946304) and [client 46092023142](https://github.com/anjo7778/sao-mod/actions/runs/46092023142) passed. Controlled reduced-HP husk and projected scout fixture; actual melee death, real mob-attributed injury (85 then 70 health), one 10 Col treasury debit, condition wear, duplicate rejection, saved-state round trip. No full restart or natural population encounter coverage yet.

## v0.2.22 combat classes (candidate)

Separate sword, knight and assassin attack cadence/reach/base attributes and knight damage reduction. Archer support with actual vanilla arrow, draw state, visible launch, one supply point charged only for a successfully spawned arrow, reserve of 15, no collectible ammo. Contract-bound damage guard validates exact target and current arena; tagged projectiles expire when owner, contract or arena invalid or after 100 ticks. No ranged reward without actual death attribution; same persisted bounty and health system, no new schema. Test actual ranged kill and supply debit, wrong-target denial, melee regressions and save/load. Mage/healer combat and custom monster assets remain pending.

## v0.2.22 status

[Build 46092297762](https://github.com/anjo7778/sao-mod/actions/runs/46092297762) passed; [archery client 46092325736](https://github.com/anjo7778/sao-mod/actions/runs/46092325736) was still running at continuation. No final ranged acceptance yet.

## v0.2.23 first original monster (candidate)

Frenzy Boar: registered living hostile quadruped, original 128x96 pixel atlas and model with a broad body, shoulders, mane, snout, tusks, ears, four animated legs and tail; 24 HP, 4 base attack, vanilla melee goals, 4 XP, one tusk and 1–3 porkchops via real loot table. Reuses vanilla pig audio for this slice. A loaded-only, eight-attempt local spawn pass per eligible player every 200 ticks, cap six within 96 blocks, plains/ancient forest floor themes, safe-zone and floor-edge exclusion, actual outdoor dirt support, vanilla mob-spawning rule and difficulty. Custom boar is eligible as an actual contracted hunt quarry; no automatic loot pickup or virtual kills. No new save schema, global spawns, third-party assets or mandatory pack. Verify actual model/texture, animation, spawned entity, real death and loot, safe zones, normal-world isolation, and hunt compatibility in client and dedicated tests. Spawn rates and visual design remain provisional.

## v0.2.24 RPG foundation (candidate)

All additional RPG proposals approved. [v0.2.22 build](https://github.com/anjo7778/sao-mod/actions/runs/46092297762) and [v0.2.23 build](https://github.com/anjo7778/sao-mod/actions/runs/46092531573) passed, but [archery client](https://github.com/anjo7778/sao-mod/actions/runs/46092325736) and [boar client](https://github.com/anjo7778/sao-mod/actions/runs/46092593350) failed with client crashes; full diagnoses pending. Do not accept either feature yet. Shared saved XP/attributes/masteries introduced without changing existing combat, reward or NPC simulation. Both identity kinds use identical rules, independent skill-family XP and event-source monotonic sequence guards. No event producers enabled: real source adapters must authenticate events and handle sequence persistence. See RPG_SYSTEM.md. Tests cover controlled combat/craft events, independent mastery, allocation, save/reload, replay and numeric bounds; compile/GameTest pending.

## v0.2.25 authenticated RPG XP (candidate)

Add server-side adapters for player actual hostile kills and meaningful iron/gold/diamond equipment crafting, first-time safe settlement discovery, NPC confirmed hunt/quest, completed reconnaissance, regional arrival and accepted shop services. Actual event sources only, no conversion of historical practice. Player kill XP tapers with character level vs provisional floor band; no creative/spectator awards, no guardian XP yet, no fabricated party credit. NPCs allocate points based on occupation and preferred current class; attributes do not modify combat yet. Discovery IDs and daily craft cap persist in character schema 2. Per-source replay protection and exact hunt closure; save-data boundaries still separate between existing simulation and character files. `/sao allocate <attribute> <points>` and crouch-empty-hand NPC inspection expose actual stats. Numbers provisional; build and runtime tests pending.

## v0.2.26 first functional menu candidate

[v0.2.25 build 46096889135](https://github.com/anjo7778/sao-mod/actions/runs/46096889135) passed. Real XP handlers not yet runtime-tested. Native SAO Utils reference screen-space menu, actual server-backed snapshot/attribute allocation payloads, read-only mastery views and clearly unavailable sections. Non-pausing and M fallback plus provisional two-button downward gesture; native world-space/finger animation and final visual fidelity pending. Archery and boar probe branches rerun with enhanced full crash diagnostics, not accepted yet. See AINCRAD_UI.md.

## v0.2.27 compatibility and spawn correction candidate

v0.2.26 build and [client probe 46097100943](https://github.com/anjo7778/sao-mod/actions/runs/46097100943) passed actual player kills, discovery, profile sync, allocation and mouse/keyboard opening; screenshots unreviewed. Boar probe failed before spawning: no outdoor surface. Replace roof-sensitive heightmap/sky requirement with a bounded terrain-band search using loaded chunks, dirt support, fluid/collision checks and six-block headroom; castle roof ribs above terrain are valid. Re-run graphical spawn/AI/loot tests; no verified fix yet. Weapon family resolver, actual item classification and compatibility GameTest added; combat enforcement and animation/skill implementation pending. Solo play added as explicit acceptance requirement in RPG_SYSTEM.md.

## v0.2.28 menu V2 candidate

[v0.2.27 build](https://github.com/anjo7778/sao-mod/actions/runs/46097389450) and [corrected boar client](https://github.com/anjo7778/sao-mod/actions/runs/46097402312) passed. Archery still unverified. New menu controls, atlas, grouped layout, animation and third-person world rendering require compile/client and visual acceptance. See AINCRAD_UI.md.

## v0.2.29 HUD/menu candidate

V2 client test passed input and profile but screenshot review found invisible world panel. See AINCRAD_UI.md for corrected render stage/model-view and visual acceptance gate. Added native survival HUD with real HP, hunger/air, hotbar, XP notices, target HP and clock; new original geometric lettering and compact animated menu. Test build and graphical pixel evidence pending. Preserve working combat/leveling. No new combat features.

## v0.2.30 exact-reference health gauge candidate

[v0.2.29 build](https://github.com/anjo7778/sao-mod/actions/runs/46099212169) and [corrected client test](https://github.com/anjo7778/sao-mod/actions/runs/46099639755) passed; visible world menu amber pixels and green/red HUD verified in controlled client. User supplied specific health gauge design; replace health panel with faithful charcoal/stepped bar geometry, clipped gradient and fitted white numeric labels. Preserve existing input, menu, XP and hunger. New screenshot test pending.

## v0.2.31 world entity indicator and equipment panel candidate

Add synced NPC role/level projection, depth-tested nearby NPC/targeted enemy diamonds, contextual HUD, and real equipped item summary with a vanilla inventory fallback. v0.2.30 compile error corrected; its separate client verification is ongoing. Archery probe client-side death-event assertion restricted to server events and rerun; no production combat change. Tests pending.

## v0.2.32 NPC menu presence candidate

[v0.2.31 build](https://github.com/anjo7778/sao-mod/actions/runs/46100234695), [v0.2.30 client](https://github.com/anjo7778/sao-mod/actions/runs/46100101367), [corrected archery](https://github.com/anjo7778/sao-mod/actions/runs/46100118474) passed. User clarified owner full-screen in all perspectives, NPC observer-only floating panels; no multiplayer synchronization now. Committed real observed ledger and RPG transaction review triggers, transient entity projection/gesture and bounded world rendering. New build and autonomous graphical acceptance pending. See AINCRAD_UI.md.

## v0.2.33 native inventory candidate

v0.2.32 build and graphical probe passed (46101134885, 46101111905); observed NPC menu from actual epoch 1 preparation and goal decision. Implement styled InventoryMenu screen preserving authoritative slots and native transfer behavior, owner menu return, NPC panel readability and smooth gesture holding. Test item conservation, shift-equipping, close with a carried stack, and screenshots. No new multiplayer implementation.

## v0.2.34 articulated menu gesture candidate

[v0.2.33 build](https://github.com/anjo7778/sao-mod/actions/runs/46101530248) passed. Native inventory runtime test pending. Added gesture-only digit geometry reusing the exact arm/skin consumer, two articulated extended fingers and curled other digits, free hand selection and opt-out. Preserve original skins, held equipment, menu and simulation. New graphical acceptance required.

## v0.2.35 interface completion candidate

Corrected native inventory and articulated mesh tests passed individually in 46101898101, but edge-positioned NPC menu fell outside its fixed screenshot sampling region. Record actual bounded projection coordinates for visual testing. Correct detached first-person arm and package five original UI audio resources; confirmation on authoritative allocation response. Full client verification pending. Combat after interface acceptance.

## v0.2.36 materials foundation candidate

User approved ore and material design before the first native one-handed sword. Establish actual steel bloom and blast-furnace refining with original items, independent material/quality/rarity rules, future floor-band metadata and native furnace GameTest. No placeholder ores, fake crafting XP, or new combat modifications. v0.2.35 production build passed; prior graphical test decoded and requested all five actual sounds, inventory pixels/transactions and player/NPC finger geometry passed, but NPC projected-bounds assertion failed (46102778608), so graphical gate remains open separately.

## v0.2.37 Tin/bronze candidate

v0.2.36 steel tests all passed (28). Introduce actual tin ore, raw/refined items, copper-tin alloy chain, native assets, safe bounded floor-aware worldgen and recipe/drop definitions. Add tests for deterministic plan, floor range, protection, recipes and tags. Runtime chunk evidence, harvest/drop verification, professions and more ores remain pending.

## v0.2.38 expanded material candidate

Tin actual worldgen passed on allowed floors and capital/out-of-range exclusion; native harvest failed. Fix custom ore properties, add silver/mithril/adamantite/orichalcum/celestium/astralite and ordinary advanced alloys, native steel sword/recipe/model. Vanilla materials remain in use. Player and NPC profession progression, higher-quality production, dragonsteel, special boss loot and full combat pending. Build and runtime checks required.

### Material professions

Added actual player ore-drop and furnace-extraction XP adapters (vanilla and custom ores), native sword crafting XP and independent persisted profession budgets. NPC work and mastery-driven craftsmanship not yet wired. New tests cover save/reload and caps; actual mining and smelting events need runtime proof.

## v0.2.39 forge candidate

v0.2.38 compiled and passed 31 GameTests. Added real material-funded self forge and physically available NPC commission, mastery-based craftsmanship with native persistent quality/damage/durability, transaction rejects missing materials or space without mutating inputs, preserves standard recipe. Player-funded commissions are not autonomous NPC supply. Runtime tests still required.

## v0.2.40 stocked workshop candidate

v0.2.39 real forge/self/NPC/persistence passed, 32 required GameTests passed, 3D model test failed; corrected inherited generated model. Real advanced ore generation passed, loot and mastery event passed, final drop entity test pending. Add exact assigned workplace supply/output barrels, native real furnace loading/collection, maker-tagged actual sword stock production, no fake materials. Real NPC mining and delivering stock remain pending; tests added for native furnace chain and resource conservation.

## v0.2.41 verification update

Full materials and 3D forge client probes passed. v0.2.40 all 33 GameTests passed. Correct commission access to assigned generated forge anvil; extend real native furnace production test to raw iron rather than pre-refined iron. Full generated-site autonomous tick probe pending.

## v0.2.42 physical starter supply candidate

v0.2.41 complete generated-workshop client probe and 33 GameTests passed. Add finite new-world gate prospects, real reach/LOS gathering, persistent tool wear and cargo, physical delivery after scouting, native deadwood-to-stick conversion. No offscreen resources, no arbitrary digging, no item duplication in ordinary server-thread transfers. Initial finite tools, no mining beyond designated prospects or automatic supply replenishment. Runtime supply validation pending.


## v0.2.78 — resume autonomous MMORPG society: voluntary parties (candidate)

Phase 1B build 508 accepted all required integration gates; owner manually accepted physical G502 motion. Carry its working controls and save format forward. Start a persistent party-membership slice from genuine reciprocal adventurer conversations, not generated fake guilds or colony assignments. Each NPC independently decides from sociability, loyalty, goals, health/supplies/equipment and existing mutual trust/friendship. One successful greeting is insufficient. Existing leaders can accept willing recruits; max four members, one group per actor, no automatic merges, low-sociability solo play remains viable. In-group severe relationship disagreement can cause voluntary departure; leader succession is deterministic; groups dissolve below two. Solo floor migration leaves the local group without moving or duplicating other members. Invitations and responses are emitted only on an actual accepted membership transaction; both memories and membership persist in the same population SavedData (schema 10, old schemas readable). Strict load rejects unknown, duplicate or oversized membership. Read-only /sao parties <floor> shows actual saved leaders/members and independent adventurers. No shared XP, currency, loot, group damage bonuses, teleportation, forced recruitment or claimed coordinated expedition: those require the next real gameplay slices. Added pure Java and Minecraft NBT GameTests; autonomous client observation, long-run balance and group rendezvous/combat remain pending. Also reserve the wheel hint above the hotbar as a small carry-forward visual correction; retain every Stage 1 regression gate.


## v0.2.79 — shared party reconnaissance (candidate)

Build 46231365445 verified v0.2.78's compilation, foundation Minecraft GameTests including party persistence, Epic Fight and expansion; full parent onboarding result remains independent. Add persistent local RALLY → OUTBOUND → SURVEY → RETURN plans to actual voluntary parties, evaluating at most four members on the existing leader's budgeted epoch. Need health, supplies, equipment, fatigue, motivation, rest windows and no active solo expedition, regional trip, resource cargo/work or pending equipment visit. Distinct cross-lane slots at the same gate keep the members apart; normal live navigation follows the existing gate route. Each represented member must physically reach its assigned plan; absent actors progress only as abstract simulation, and active reprojection or world reload irrevocably marks that mission abstract. All members must fund departure; one supply deduction per member in the same population SavedData phase transition. Return on dangerous/blocked outbound or survey, no fabricated return on timeout, no group XP, Col, items, combat contract, individual survey credit or automatic floor progression. Party-level personal/observed gate masks and counters persist in schema 11; schema 10/earlier load with empty mission state. Active group plans block overlapping solo services/migration and membership changes, and /sao parties <floor> displays mission phase and actual group history. Existing solo activity remains available when no group expedition is active. Tests cover pure barriers, resource cost/replay, aborts, distinct destinations, NBT round-trip, mixed/abstract classification and no ghost membership; real autonomous multi-member client capture and long-run balance still require verification. Group combat is the next distinct slice; do not pass route markers into solo hunting/resource APIs.


### Actual group reconnaissance acceptance probe

Parent v0.2.78 run 46231365445 completed every required integration gate and published the JAR. The v0.2.79 base run 46232177796 passed compilation and required foundation GameTests; remaining graphical regression checks continue independently. Added a dedicated physical two-member party client probe on stage2/party-expeditions-client. It selects real compatible roster identities, seeds prior reciprocal conversations through the legitimate memory/membership API, places both real NPCs on an unmodified generated gate road, and seeds only the initial rally. Every subsequent departure, one-time per-person supply deduction, navigation, survey, and return uses the ordinary server coordinator and live NPC movement, with no later teleportation of the adventurers. Only the disposable observer camera is moved. Requires both live members throughout, all four phases, real rally displacement, no unobserved leg, no fabricated wallet payouts, one fully observed returned mission, NBT reload, and five actual post-render screenshots. The fixture is a controlled-start gameplay test, not proof of spontaneous autonomous formation/expedition frequency or general pathfinding balance; those remain separate long-run acceptance work. Probe result pending.


## v0.2.80 — shared quarry melee cooperation (candidate)

Run 46232177796 completed all required v0.2.79 base gates and published the JAR. Dedicated run 46232551430 recorded both real adventurers walking to rally, through the gate, outside for the survey and back to town; each paid eight supply units, one fully observed completion and completed mission NBT round-trip passed. Visual review of actual artifact 15298603391 confirms both exterior/returned scenes; the first rally frame is sky-only because terrain had not yet rendered, so complete rally visual evidence remains open. The subsequent full build 46232551369 failed a separate Sonic Leap regression: measured travel 2.27417 exceeded the existing 2.2-block gate and no collider hit was attempted. Reduce maximum drive speed and planned travel with a more conservative braking margin; do not relax the hard displacement bound, target or collider checks. New runtime verification required.

For active fully represented party surveys, the first group-combat slice permits all-melee parties to select one actual nearby allowed hostile. The same shared quarry claim excludes solo hunts and other groups; all members must be physically present, healthy and equipped. Use existing native NPC sword attacks, stamina, animations, damage validation and actual retaliation. Positive confirmed damage records unique participants; a real attributed quarry death closes the contract exactly once. Unrelated targets, outsiders, dummy entities, safe zones, abstract travel and expired contracts cannot receive party credit. Critical injury closes the hunt, causes a group return, and prevents another paid/rewarded kill after retreat. Persist the latest contract and counters with membership/mission in population schema 12; active combat expires at reopen (no fabricated continuous physical encounter). No new group currency, inventory loot or kill-XP distribution yet: preserve ordinary drops and solo economy, next add conservation-safe sharing for confirmed contributions. Unsupported ranged/magic group compositions retain reconnaissance and solo behavior, not fake attacks. Added pure Java contract checks; actual multi-member attack, defense/retreat, victim drop, persistence and visual acceptance still required.


### Physical cooperative hunt and retreat acceptance

Added dedicated client matrix for two all-melee roster members on a real unmodified gate expedition. The successful-hunt scenario supplies an actual stationary hostile at the survey site (controlled no-AI fixture, not proof of hostile tactical AI), then requires both members to deal real damage, one attributed quarry death, no individual wallet payout, actual return, durable group combat record and screenshots. The retreat scenario additionally seeds a wounded member at 40% health and uses a real quarry attack through the existing damage path; requires the injury to cross the critical threshold, quarry to survive, one recorded group retreat, no completed survey or kill and both actors to return. No injected success damage, scripted party kill or NPC teleport after initial placement. Strengthened capture delay and loaded ground check following blank first rally frame. Runtime and visual evidence pending; loot/Col/XP sharing and physical protection maneuvers remain separate tasks.


## v0.2.81 — cooperative melee lanes and opening rotation (candidate)

The v0.2.80 build 46269785475 passed all existing regression gates including Sonic Leap, onboarding and save/reopen. Dedicated matrix 46269785541 failed: combat recorded one real shared-quarry death but only one contributor; actual screenshots show both members crowding the approach side. Retreat stopped earlier at its rally camera check, not a verified failed injury response. Add separate fan-shaped loaded approach positions around the quarry, and an exclusive new-strike opening that advances after real positive damage, with recovery delay and bounded timeout if the chosen member is blocked. All paid strikes still finish or fail through the existing sword clock, reach/LOS, stamina and damage engine; party mode only starts single-strike skills and does not launch leaps through companions. No forced contributions, invulnerability changes, target damage redistribution or increased hit range. At 35–55% health, a member withdraws toward the gate, and a healthy nearby companion (prefer knight) takes the forward cover position. This is positional protection, not guaranteed interception or artificial enemy retargeting; the existing critical injury group retreat remains. Actual positive-hit diagnostics are retained. Improve graphical fixture capture by checking actual represented members' ground and scene pixels, retrying only the observer camera on bounded intervals, rather than insisting on the average position's foot block. Both real contribution and real injury/return gates remain mandatory. Dedicated tests must still pass; currency/loot division and mixed ranged/magic tactics remain pending.


## v0.2.82 — reachable cooperative combat positions (candidate)

v0.2.81 integration run 46274605176 passed all required prior regressions and published a JAR. Dedicated matrix 46274605216: actual wounded-member retreat succeeded, including real retaliation, surviving quarry, both NPCs returning, abort count and saved hunt status. The combat case still recorded repeated real hits from only one participant. Captures show an uneven natural field; a specific failed path or facing cause was not measured by the old diagnostics. The new repair replaces three same-angle rounded coordinates with bounded angular/radial alternatives, real loaded ground/LOS/collision checks and reachable vanilla paths, caches per projected actor for 40 ticks, and avoids resetting an ongoing path toward the same goal. A member that already has genuine sword reach/LOS may attack when its opening arrives instead of waiting for an exact hypothetical slot. Idle player-looking and random gaze goals yield during the actual quarry focus lease; real facing/impact tests remain unchanged. Give an opening up to 100 ticks for natural movement; it still rotates after confirmed damage or a bounded timeout. Wounded actors cannot resume pursuit when their cover lane fails; request group retreat instead. Add actual approach, turn, and missed-strike diagnostics, plus pure candidate geometry tests. No synthetic contributions, reach increase, changed damage, terrain flattening, NPC teleports or acceptance relaxation. Both combat and retreat require the new real-client retest. The prior retreat fixture verifies a critical injury/return, not a full moderate-wound interception or AI-controlled monster battle. Group loot/Col/XP and mixed ranged/magic coordination remain separate.


## v0.2.82 accepted cooperative combat

Integrated run 46277201109 and both real-client scenarios in run 46277201098 passed. Two actual adventurers alternated six confirmed attacks on one stationary hostile; both were listed as contributors, exactly one group kill was recorded, both returned, and the completed survey and hunt survived NBT reload. The retreat scenario again recorded real critical damage, surviving quarry, both NPCs returning, one abort and no false kill. Reviewed artifact 15316338825: actual combat and return screenshots show both fighters; some distant terrain is still loading in the rally frame. Controlled-start melee fixture, not a claim of general mixed-class tactics or hostile AI acceptance.

## v0.2.83 — funded cooperative bounties (candidate)

One real group kill closes the shared claim and settles ONE existing 10 Col guild bounty in the same population SavedData. Split equally among distinct confirmed damage contributors (stable UUID-order remainder; no payment for merely nearby characters); unfunded/overflow settlement grants zero. Separate lifetime party-earned balance is spendable through existing real wallet, separate treasury party-commission counter conserves Col even after a member migrates or group dissolves. No false solo kill, retroactive credit, repeat payment, new item drops or XP. Receipt persists in latest hunt; population schema 13 reads older records with zero group earnings and validates total treasury debits against lifetime party earnings. Pure checks for 1–4 recipients, no funds, existing transactions, plus NBT/replay GameTest and actual successful hunt 5/5 split, no retreat reward, unchanged solo balances, real combat/return evidence required. New runtime result pending. The next content task is real NPC appearance artwork and persistent assignment, before expanding group combat to ranged/magic classes. Preserve player 8K and separate NPC performance budget. Item custody/loot distribution and party XP remain separate future slices.


## v0.2.85 — Autonomous gear candidate
Real stock purchases, weapon and armor upgrades, bounded spare inventory, optional shields, rings and amulets, optional Wayfarer armor set, native durability, physical smith commissions and compatible owned enchanted books. Resale transfers actual inventory to the smith's output barrel and spends only existing goods revenue after prior payments. The source saves schemas through 17. Actual successfully closed hunt drops transfer only eligible equipment to nearby contributors; unaccepted drops remain normal world loot. No class-based uniforms. New authored field reward prototypes: Wildwood Fang from rare natural boar elites starting floor 25, Eclipse Fang from unique elites starting floor 60, one successful issuance per world through separate unique claim SavedData. Names, chances (1/150 eligible boar spawns, 1/4 unique chance among elites on eligible floors), stats and gates are provisional. Regular forge mastery never guarantees rarity. Ring and amulet icons are provisional vanilla textures and NPC-only passive effects; jewelry visual geometry and player accessory screen not implemented. Gear set bonuses require three actually equipped pieces with an authored set ID. Dungeon loot transfer requires explicit generated cache registration and a real dungeon clear authorization. The field shrine integration and its acceptance are described below. Non-native weapons may be owned/resold but their combat backends are not integrated. The checkpoint below has passed simulation checks, Minecraft GameTests and the required graphical regressions. Broader autonomous shopping/smith travel and balance remain separate acceptance work. The accepted integration below reconciles the concurrent skin changes; main integration remains separate.


### Field dungeon integration — supersedes previous cache-only boundary
An eligible physically present melee party can encounter a small 7×7 outdoor ruined shrine with one real named husk guardian near its survey gate. At most one shrine per floor/gate, maximum 8192 sites, only loaded natural-material clear footprints; if no suitable site exists, the ordinary hunt remains available. Actual successful party kill (or eligible survival-player kill) authorizes the empty registered cache and deposits one authored armor reward per contributor. Only contributor-tagged equipment can transfer; no unrelated chest items. Lost/invalid guardians cannot reissue treasure. Nearby contributors navigate to the cache and may hold the survey for at most five epochs; no forced movement, teleportation, or offscreen completion. Floor 30 diamond threshold and guardian health are provisional balance choices. This is a small outdoor encounter, not a multi-room dungeon or boss-floor progression system. Cross-file crash atomicity is not established. Java 21 compiled the exact committed DungeonEncounter.java and DungeonEncounterChecks.java blobs locally and the regression passed. Full NeoForge compilation, GameTests and the controlled graphical encounter passed in the runs below. The graphical probe uses a disposable prepared terrain patch but production combat, structure placement, item transfer and return. The newer skin branch was separate at that checkpoint; the accepted integration below combines it with the equipment source.

## v0.2.85 — accepted controlled field dungeon loop

Verified code checkpoint: [049efb82393ab4c4dea369b738ad685271bbaacb](https://github.com/anjo7778/sao-mod/commit/049efb82393ab4c4dea369b738ad685271bbaacb), on `stage2/autonomous-equipment`, 2026-11-29. The final compiler repair uses Minecraft 1.21.1's six-coordinate `AABB` constructor for the shrine footprint.

| Verification | Result and evidence |
| --- | --- |
| Full build and regression checks | [Build SAO Mod #730](https://github.com/anjo7778/sao-mod/actions/runs/46305354204) passed compilation, all configured checks, packaged dependency/metadata validation, and produced `sao-0.2.85.jar`. |
| Minecraft server GameTests | All **53 required tests passed**, in both the full build and [verification run #92](https://github.com/anjo7778/sao-mod/actions/runs/46305354429). |
| Existing graphical regressions | Real Epic Fight client acceptance, expansion save/reopen and player travel, and first-entry onboarding/starter persistence all passed in build #730. |
| Live dungeon encounter | The `dungeon-client` job in run #92 passed generation, real combat, assigned treasure collection, funded bounty settlement and actual return. |
| Visual evidence | Reviewed all seven original PNGs in artifact `sao-dungeon-evidence-92` (ID 15327871796). Shrine/combat and returned scenes show both adventurers; returned equipment is visible. Some route angles partly occlude one actor, and distant rally terrain is still loading. |

The controlled floor-one, south-gate scenario recorded one production shrine and its exact real guardian. Both party members dealt confirmed damage, the guardian died, the site became CLEARED, and each contributor collected its own tagged armor from the registered barrel. The party then walked back into town. Assertions verified one eight-supply charge per member, one treasury-funded 10 Col bounty split 5/5, one fully observed completed expedition, and rejection of repeat hunt payment. A population NBT save/load preserved the party, mission, hunt receipt, wallets and each member's exact dungeon/actor-tagged equipped armor.

The equipment GameTests separately cover exact assigned-container transfer, rejection of the wrong dungeon, preservation of untagged/other-member items, transfer replay rejection, site-ledger NBT round-trip, one-time unique reward issuance, armor upgrades and retained spares, paid purchases, funded resale and one-time enchanted-book consumption. This verifies those inventory/settlement paths; the live dungeon scenario does not demonstrate every autonomous market or smith journey.

### Acceptance limits

- This is a controlled party and terrain fixture: prior friendship, initial placement/rally and one clear 7×7 patch are seeded. Production code performs shrine placement, guardian creation, combat, item transfer and the journey home. Spontaneous party formation, natural-site frequency and long-run balance were not measured.
- The accepted live case uses one seed, floor, gate and two melee members. Other gates/floors, three/four-member groups, the floor-30 diamond threshold and survival-player shrine clears still need their own runtime coverage.
- The guardian has production AI, but the success scenario does not require it to inflict damage or verify dungeon-specific retreat/retry tactics.
- Persistence evidence in this original checkpoint was **NBT round-trip**. The graceful shutdown/reopen acceptance below supersedes that limit for a completed dungeon expedition. Cross-file crash atomicity remains unverified.
- These original results apply to the equipment checkpoint before skin integration. The accepted integration below combines `stage2/npc-skin-library` with the equipment work. [PR #2](https://github.com/anjo7778/sao-mod/pull/2) remains a draft against the existing party-rewards checkpoint.

## v0.2.85 — accepted graceful dungeon reopen

Verified equipment code: [8c6ee627beefa2c4542ae555b926094b39900c0b](https://github.com/anjo7778/sao-mod/commit/8c6ee627beefa2c4542ae555b926094b39900c0b), 2026-11-29. [Build #736](https://github.com/anjo7778/sao-mod/actions/runs/46316979461) passed the complete build, all 53 required Minecraft GameTests, packaged metadata/dependency checks, Epic Fight client acceptance, expansion save/reopen/player travel and first-entry onboarding/starter persistence. [Verification #98](https://github.com/anjo7778/sao-mod/actions/runs/46316979502) passed the same 53 tests and the dedicated dungeon write/reopen scenario.

The dungeon harness now launches two synchronous client processes against one initially fresh test save. The first process completes the real encounter, individual armor collection, funded 5/5 bounty and physical return, writes a comparison receipt from the actual server state, and exits normally. Only after that process finishes successfully does the second process open the existing world through Minecraft's world-open flow. The resume phase has no party, terrain, guardian, inventory or reward setup path.

The second process verifies the saved CLEARED site and original guardian identity, completed observed mission, KILLED and paid hunt receipt, twenty shrine masonry blocks, registered empty barrel and its exact contributor marker, and exactly one owned/equipped tagged armor reward per contributor. It compares parsed item/cache NBT and wallet/treasury values against the writer receipt, rejects another hunt settlement through the production API, and checks again after the reopened shrine screenshot. Its process ID must differ from the writer. Both Java processes must exit with status zero; the shell also requires all completion markers, the saved level, comparison receipt and screenshots.

Artifact [sao-dungeon-evidence-98](https://github.com/anjo7778/sao-mod/actions/runs/46316979502/artifacts/15332731154) contains five journey captures, one actual combat capture, `06-reopened-shrine.png`, the comparison receipt and both client logs. The reopened screenshot was visually reviewed and shows the generated ruined shrine and cache in the loaded world. The assertions establish inventory contents and receipt state; the screenshot alone does not.

The initial write fixture now waits at least forty server ticks for the observer's starting chunks to become entity-ticking and fully entity-loaded before choosing unprojected NPCs and placing the initial party. It retains the original actor references and rejects replacement during the entire journey. This fixes a startup readiness hazard exposed by the first attempt without relaxing real movement, damage, loot or return checks.

This accepts a **graceful restart after a completed controlled two-member expedition**. It does not establish crash atomicity, mid-combat/mid-transfer recovery, spontaneous party formation, natural shrine frequency, broad terrain/group/class coverage or long-run balance.

## v0.2.85 — accepted NPC skin and equipment integration

The source merges the skin-library checkpoint [5583eaf312ebb659876bfe746eb3a5bb4564f3d7](https://github.com/anjo7778/sao-mod/commit/5583eaf312ebb659876bfe746eb3a5bb4564f3d7) into the verified equipment checkpoint above, preserving both parents. All 46 skin textures, permanent IDs, catalogs, credits and full artwork license texts carry over unchanged. The equipment renderer retains its real `HumanoidArmorLayer`; the skin changes retain stable individual appearances, explicit classic/slim rigs and bounded NPC relief work. Occupation and equipment do not assign skins. Separate player skin import/control and its 8192-pixel limit are unchanged.

Five overlapping files are reconciled: README, build configuration, workflow, mod properties and renderer comment. The workflow adds source and packaged artwork audits, Python regression checks and a dedicated real-client skin write/reopen job. The existing full regression build and dungeon write/reopen job remain required. The skin probe checks all 46 rendered entries, both rig widths, resource reload/fallback/restore, persisted NPC assignments and an active custom 1024-pixel player skin through a second process. The skin probe is excluded from the shipped JAR.

**Combined source accepted:** [55c92589f7169aaab6c0f0854c50b44f9d351674](https://github.com/anjo7778/sao-mod/commit/55c92589f7169aaab6c0f0854c50b44f9d351674), 2026-11-29. Both [Build #738](https://github.com/anjo7778/sao-mod/actions/runs/46318439224) and [verification #100](https://github.com/anjo7778/sao-mod/actions/runs/46318439222) completed successfully.

| Gate | Observed result |
| --- | --- |
| Build and server checks | Complete Gradle build and all configured regressions passed; all **53 required Minecraft GameTests** passed in both workflows. |
| Artwork/import/package checks | All 46 distinct attributed images and both rigs passed; **3 Python regression tests** passed; packaged PNG/catalog/credits/license bytes matched source. |
| Skin rendering and persistence | All 46 artworks observed on real NPC models, with classic/slim arm widths 4/3; reload/fallback/restore passed; 46 fixture choices plus the late assignment restored after normal exit and a second client launch. |
| Player isolation | The custom 1024-pixel skin remained active during the skin fixture and after reopening. The separate full onboarding gate also passed its existing 8192-pixel reopen assertion. |
| Dungeon with integrated appearances | Real generation, both-member combat contribution, exact guardian death, individually assigned armor collection, one funded 10 Col bounty split 5/5 and physical return all passed. |
| Dungeon graceful reopen | The second client loaded the cleared shrine, empty authorized cache, exact contributor-owned equipped armor, completed mission and paid receipt; replay remained rejected. Both processes logged successful saves and exited normally. |
| Existing graphical regressions | Epic Fight client acceptance, expansion save/reopen and player travel, and first-entry onboarding/starter persistence all passed. |
| Final JAR inspection | SAO 0.2.85; Minecraft [1.21.1]; NeoForge [21.1.268,); optional Epic Fight [21.17.3.1,21.17.4); complete artwork credits and all three license texts; both privileged client probes absent. |

### Combined-run artifacts and visual review

- [Tested mod JAR artifact](https://github.com/anjo7778/sao-mod/actions/runs/46318439224/artifacts/15332478250): `sao-mod-minecraft-1.21.1-738`, containing `sao-0.2.85.jar` (1,524,994 bytes). JAR SHA-256: `de055694d5b888e81684b80bacd41c6e88005ef5619957441502836471bf13c5`.
- [NPC skin evidence](https://github.com/anjo7778/sao-mod/actions/runs/46318439222/artifacts/15333355877): `sao-npc-skin-evidence-100`. All 16 original front/back batch captures and both player isolation captures were inspected. No missing-texture checkerboards, blank bodies, visibly scrambled UVs or obvious rig mismatch were found. Normal capes/head attachments obscure some underlying surfaces; the six-actor views do not expose every texel or measure crowded-city performance.
- [Dungeon evidence](https://github.com/anjo7778/sao-mod/actions/runs/46318439222/artifacts/15332434636): `sao-dungeon-evidence-100`. All eight original captures were inspected: five journey phases, two combat views and the reopened shrine. Distinct personal skins and acquired armor are visible on the returned pair. One outbound angle partly occludes a member and some distant terrain is still loading.
- Skin JSON recorded 23 distinct automatic selections from 32 identities, 51 relief builds, 12 cached entries and 5,672 submitted relief frames. The largest observed relief build was 10.34 ms in this fixture; this is a single-run measurement, not a general performance guarantee.
- Both artifacts contain separate write/resume logs and machine-readable comparisons. The skin assignment comparison file's checksum remained unchanged between processes. The dungeon receipt was checked again after the reopened screenshot.

The original skin-branch evidence and equipment runs #736/#98 retain their original source provenance; the results above apply to the combined commit. This accepts the controlled completed expedition and the skin/rig/persistence slice together. It does not add coverage for every skin/armor combination, every player resolution, crowded-city performance, mid-encounter/crash recovery or the broader gameplay limits described above. PR #2 remains a draft against the existing party-rewards checkpoint; no main-branch merge is implied.


## v0.2.87 — native sword adventurer adapter

The source now implements the first native Epic Fight sword attack adapter for represented adventurers while retaining existing party, equipment, appearance, dungeon and reward systems. [NPC native combat](NPC_NATIVE_COMBAT.md) records the exact scope, optional-mod boundary, source/weapon authorization, durability handling, native classic/slim rendering and required acceptance. The main release workflow now includes the strict native NPC dungeon write/reopen gate before JAR upload.

Implementation is distinct from compilation, gameplay and visual acceptance. Final results and downloadable artifacts belong to the exact source linked from [PR #2](https://github.com/anjo7778/sao-mod/pull/2). Previous v0.2.85/0.2.86 acceptance remains historical evidence for its original source. Native NPC guard/dodge decisions, ranged/magic adapters, NPC research choices, broader mixed-class groups and guilds remain subsequent work.
