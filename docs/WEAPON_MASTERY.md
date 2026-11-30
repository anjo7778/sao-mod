# Weapon mastery tech trees and native Epic Fight combat

Decision date: 2026-11-29. The v0.2.86 source implements the first player sword tree and retires custom player casting. The release workflow requires actual gameplay and persistence acceptance; a source implementation or pure check is not by itself a verified download. This document controls conflicting earlier combat plans in ROADMAP.md, RPG_SYSTEM.md, AINCRAD_UI.md and WORLD_DEPTH.md; historical implementation and acceptance records remain valid for their original source.

## Implemented first slice

**Open B**, or **M → Mastery → Open sword tree**. B replaces the previous SAO skillbook binding; the former X/R technique and F10 cast bindings are no longer registered. Epic Fight keeps its own inputs. The guide's former favorites step now observes this tree, while retaining its historical saved step key.

The bundled UTF-8 catalog is `src/main/resources/data/sao/mastery/sword.properties`. It uses stable node IDs and validated costs, ranks, prerequisite edges and bounded effect values. This is bundled content, not a claim of live datapack reload support. A later catalog format can add other families without changing identity or fabricating XP.

| Node | Max ranks | Sword mastery required | Cost per rank | Prerequisite | Damage benefit |
| --- | ---: | ---: | ---: | --- | --- |
| Sword Fundamentals | 1 | 2 | 1 | None | +3% |
| Tempered Edge | 2 | 3 | 1 | Fundamentals 1 | +2% per rank |
| Steady Blade | 2 | 4 | 1 | Fundamentals 1 | +2% per rank at health ≥75% |
| Last Resolve | 2 | 4 | 1 | Fundamentals 1 | +3% per rank at health ≤35% |
| Sword Mastery | 1 | 8 | 2 | Tempered Edge 2 | +3% |

Point allowance is **max(0, Sword mastery level − 1)**. Cumulative Sword XP for level L is **25 × (L − 1) × L**, using the existing progression model. Fully researching the tree costs nine points and requires mastery level 10 for that budget. Existing earned mastery supplies the same allowance on upgrade; logging in does not award additional points.

The unconditional maximum is +10%. Steady Blade makes the healthy total +14%; Last Resolve makes the wounded total +16%. These are additive within the tree and become one multiplier on the original native damage calculation. Only a recognized SAO Sword family item whose actual Epic Fight capability is SWORD / ONE_HAND, used in the player's current main hand with an empty offhand, qualifies. Native source/item identity excludes projectiles, offhand hits and delayed weapon swaps. Unsupported styles and other families retain their own native behavior without this bonus.

The integration uses the pinned release's server `DELIVER_DAMAGE_PRE` hook and `EpicFightDamageSource` modifier. It does not schedule a second hit. A weak source-to-factor map adjusts only the tree's own previous factor if a damage source is reused, preventing repeated applications from stacking. Animation registration, native slots, timing, colliders, movement and stamina are not modified by the tree.

`CharacterProgressData` schema 4 stores node ranks, spent budget and monotonically increasing purchase revision beside each durable player identity. Schemas 1–3 load with an empty allocation and unchanged mastery, attributes, professions and reward watermarks. An authenticated request supplies only catalog version, node ID and expected allocation revision. The server determines the owner, price, requirements and effect, and commits the purchase once. Stale requests cannot buy the next rank. Unknown saved IDs remain inert with their spent points reserved; invalid budgets/ranks are rejected instead of silently granting replacement points. Respec and automatic balance-change migrations are not included yet.

Only player Sword purchases and passives are implemented. The v0.2.87 source adds the separately gated [native NPC sword attack adapter](NPC_NATIVE_COMBAT.md); NPC research allocation, other weapon trees and profession trees remain future work. Earned NPC progression and historical data are preserved.

### Acceptance fixtures

`verifyWeaponMastery` exercises the pure catalog and purchase rules. Four Minecraft GameTests exercise actual NBT migration, saved purchases/replay/owner separation, corrupt records/unknown IDs and bounded payload construction. The opt-in `WeaponMasteryClientProbe` uses a controlled starting XP grant, ordinary screen purchase controls, a real native sword kill to earn the next mastery milestone, a normal save/close, and a second client process that reopens the same world and compares the saved allocation and effects. Fixture grants are identified explicitly and do not count as earned-combat evidence. Release packaging excludes this fixture.

The existing Epic Fight probe now covers the native sword plus dagger, longsword, greatsword and spear, appearance/HD skins, camera, menu and physical guard/parry/release. Its retired custom-technique and cast-wheel checks are replaced by native attack frames and rejection of obsolete cast intents. Existing NPC/dungeon/skin, expansion/travel and onboarding gates remain.

## User decision

- Replace SAO's custom activated Sword Skills with weapon-mastery tech trees.
- Use existing Epic Fight animations/movesets for every weapon added. Retire the plan to author custom weapon attack clips, custom stances, per-Sword-Skill choreography and a separate SAO Skill Connect execution system.
- Keep Epic Fight responsible for native attacks, combos, attack movement/timing, hit detection, guard, dodge, and the selected weapon's existing mechanics. The tree provides progression and supported contextual passive effects.
- Start from existing native `epicfight:*` types. Additional add-on movesets are not automatically approved by this decision. Existing third-party weapon mechanics are not to be rewritten by a generic SAO stance or combo controller.
- Retain earned character/weapon/profession progression, inventories, personal NPC identities and appearance. No mandatory permanent combat class; changing weapons retains previously earned mastery.

Epic Fight itself calls basic attacks, guard, dodge, weapon passives and weapon innates "skills" internally. Retiring SAO's activated skills does not mean clearing or disabling those engine categories. Native baseline defense is already granted by the existing integration and must remain usable during migration.

## How the progression should work

1. Fight with an explicitly supported weapon using its normal Epic Fight controls.
2. Legitimate combat rewards advance that weapon family's mastery. The first implementation reuses the existing qualifying-kill pipeline; swings, misses and animation playback grant no XP. Genuine-hit XP is a possible later adapter with its own duplicate/farming checks.
3. Mastery milestones earn points for that weapon family's tree. These are separate from character attribute points, profession points and vanilla XP.
4. Spend those points on nodes whose mastery, prerequisite and rank requirements are satisfied.
5. Learned passive effects apply automatically only while their actual weapon/backend/context requirements are met. Switching weapons removes the old family's effects without losing its progression.
6. Later, autonomous adventurers choose nodes with their own earned points through the same rules, using equipment, preferences and experience. Offscreen practice does not fabricate a kill or physical combat reward.

The first slice should be one complete one-handed sword tree. Define a small coherent set of nodes and ranks after confirming their real effects; do not present unavailable branches as functional. A bounded family-specific native damage benefit is the first effect candidate. Defense, stamina efficiency and handling are possible later branches after their exact Epic Fight hooks and behavior pass tests. Avoid attack-speed, reach, extra-strike, cancel-window, invulnerability or automatic-combo changes in the first slice.

Native weapon attacks remain usable before buying the first node. The tree must not newly lock existing guard/parry, reset a native weapon's special mechanic, force dual wielding or turn an unsupported pairing into a legal moveset. No new combat activation hotbar or button sequence is required by this design. The first-slice thresholds, point cadence and percentages are listed above. Additional specialization exclusions and respec remain future balancing work.

## Responsibilities

| System | Owns |
| --- | --- |
| Epic Fight | Existing weapon capability/type, native animations and combos, attack phases/movement, colliders and damage delivery, guard/dodge and supported native weapon behavior |
| SAO progression | Earned mastery, point allowance, node prerequisites/choices, character/NPC identity, persistence, UI and bounded supported passive effects |
| Weapon content | Actual item/model/material/rarity, explicit SAO family and Epic Fight type, native grip/offhand compatibility, visually fitted collider and verified integration |
| NPC adapter | Real decisions and use of the selected backend; shared eligibility/progression rules; no invented offscreen hits or rewards |

One action keeps one animation owner and one damage/resource authority. A passive modifies the existing native calculation through a supported hook; it does not cause a second attack, damage event, collider, movement controller or stamina debit.

## Existing source that can be reused

Audit baseline: [`75d144d`](https://github.com/anjo7778/sao-mod/tree/75d144dff60bce9da1fc443a012643f812059f7b).

| Source | Existing behavior | New work |
| --- | --- | --- |
| `CharacterProgress` / `CharacterProgressData` | Saved player/NPC identity, character XP, separate mastery tracks, attributes and replay watermarks | Versioned node-allocation records and mastery-point allowance alongside preserved progression |
| `RpgEvents` / `EpicFightPlayerBridge.killingWeapon` | Qualifying kill XP and actual used-weapon attribution | Preserve earned rewards; validate tree family attribution and avoid another reward for the same event |
| `ProfileNetwork` | Server snapshots and authenticated allocation requests | Node-purchase request/result, tree catalog revision, points and learned-node synchronization |
| `AincradMenu` | Existing M-menu mastery/Skills display and prerequisite presentation | Replace with the actual Weapon Mastery tree screen |
| `data/sao/capabilities/weapons/` | Five SAO items already select native Epic Fight types | Apply the same explicit, validated integration pattern to supported future items |

Current native mappings:

| SAO item | Epic Fight type |
| --- | --- |
| `sao:steel_sword` | `epicfight:sword` |
| `sao:steel_longsword` | `epicfight:longsword` |
| `sao:steel_greatsword` | `epicfight:greatsword` |
| `sao:steel_dagger` | `epicfight:dagger` |
| `sao:steel_spear` | `epicfight:spear` |

A mastery enum, item tag or similar weapon shape does not establish a working moveset. Every new item needs a real compatible type. Use the native type's grip, pairing and offhand rules. If a proposed weapon has no suitable existing Epic Fight moveset, keep it unsupported or adjust its content design; do not silently invent a custom animation or claim an unrelated preset is accepted. Legendary/Unique rarity alone does not grant an authored special moveset.

## Proposed implementation

### 1. Versioned tree catalog and saved allocations

Use stable namespaced tree/node IDs. A definition should contain family, display name/icon/description, point cost, required mastery, prerequisite IDs, maximum rank, supported passive effect ID, bounded effect parameters and backend requirements. Validate duplicate IDs, unknown effects, missing prerequisites, cycles, negative/overflow costs, impossible ranks and removed content.

Keep family mastery authoritative in the existing progression store. Add the allocation state beside the same durable character identity, preferably within the same saved transaction boundary: tree schema/catalog revision, node ranks, points spent and bounded request replay information. Derive earned point allowance deterministically from verified mastery milestones, rather than minting points again on every login/level scan. Never reuse character attribute points for this budget.

A client submits a node ID, expected current rank/catalog revision and request identifier; it cannot submit XP, a price, a bonus amount or an arbitrary owner's identity. The server checks actor/context, backend, mastery, prerequisites, rank and remaining budget, commits the purchase once, saves and sends the actual result. Duplicate/replayed or stale requests must not purchase the next rank accidentally.

Unknown/removed legacy node records must be preserved without applying unsupported effects. Refunds and catalog migrations need explicit versioned rules; removing and reinstalling a pack must not duplicate points. A later respec should refund actual allocations in one transaction while preserving mastery.

### 2. One supported passive and a complete menu

Use an exact-version Epic Fight hook to modify a supported native value. Recompute/apply family-scoped effects with stable identifiers; remove them on weapon changes, unload, logout, death/respawn as appropriate, and catalog/backend changes. Rebuild from saved allocations after reopening instead of stacking modifiers repeatedly. Bind benefit/attribution to the actual weapon used by the action where available, not a late equipment swap.

The existing M-menu entry becomes **Weapon Mastery**. Show supported family tabs, current mastery/next milestone, available points, connected prerequisite nodes, ranks, exact effects and requirements, and authoritative purchase feedback. Use the existing pale/light-blue SAO interface and orange selection. Preserve accessible controls, non-pausing behavior, Escape cleanup and screen scaling. The first slice reuses the former SAO B skillbook slot for Weapon Mastery and leaves F10 unbound by SAO. Additional shortcuts need a conflict audit.

### 3. Retire custom player casting safely

After the first native tree slice passes, remove the SAO player cast wheel, active-skill favorites/HUD and the custom player attack registration/execution path. Update tutorial/guide completion so it no longer requires opening favorites or casting a retired move. Replace obsolete activation tests with native attack, tree, input-focus and persistence checks; preserve the quality gates and historical evidence.

The old `SwordSkillData`, `SwordActions.Skill` enums and array-shaped payloads need versioned legacy readers/migration. Do not reorder/delete enum values casually, erase earned mastery, grant replacement kills/XP, or let a stale cast packet execute a retired player skill. Preserve the player's existing native guard/dodge choices.

### 4. Migrate NPC combat separately, then expand

The current `CombatBackend.playerUsesEpicFight` routes players only. `HuntService` calls `SwordCombat.npcStrike`, which still depends on old skill definitions and counters. Removing the shared sword classes now would break the accepted party/dungeon combat.

Retire player casting separately while retaining the NPC executor until an explicit Epic Fight-capable `CityNpc` adapter passes actual combat/animation acceptance. NPCs then use the same earned tree allocations and eligibility rules, with their own decisions and reaction limits. Re-run the existing real party/dungeon combat, loot, retreat and graceful reopen gates when that executor changes. The interim NPC path is a migration boundary, not acceptance that all NPC weapons already use Epic Fight.

Expand family trees only after their native attacks, grip/offhand behavior, item attribution and effects pass. Profession and noncombat trees remain separate future gameplay work; the weapon-tree decision does not erase their existing progression.

## Acceptance required for the first slice

- Pure rules: prerequisites, cycles/invalid catalogs, costs/rank caps, derived allowance, numeric limits, duplicate/stale requests, migration and removed-pack behavior.
- Server/runtime: only actual qualifying events award mastery; earned points cannot be forged or spent twice; bonuses apply once to the correct real native attack and disappear on weapon switch.
- Real client: normal Epic Fight attacks before/after a purchase, actual measured damage, unchanged native timing/combos/guard/dodge, no double damage or duplicate resource cost, input focus and complete tutorial flow.
- Persistence: old world keeps identity, XP, learned history, gear and NPC behavior; normal save/exit and a separate client reopen preserve allocations/effects without stacking or extra points.
- Visual: actual tree screenshots at representative GUI scales and actual native weapon/combat clips; no mockup or compile-only acceptance.
- Regression: maintain the accepted NPC equipment, skin, party/dungeon, onboarding/8K and travel behavior appropriate to the touched code. NPC backend replacement has its own acceptance gate.

## Primary Epic Fight references and version limits

Target remains Minecraft 1.21.1 / NeoForge 21.1.268 / Epic Fight 21.17.3.1; this document does not update dependency versions.

- [Official item capability guide](https://epicfight-docs.readthedocs.io/Guides/Weapons/page1/): item capability files select a native type and type-specific handedness/behavior.
- [Epic Fight 21.17.3.1 release and linked source archive](https://modrinth.com/mod/epic-fight/version/8HHhJt6i): the exact release source confirms the existing item/type lookup, native damage-modification event, post-damage observation event and stamina attributes. API existence is not runtime acceptance of an SAO adapter.
- [Official native skills documentation](https://epicfight-docs.readthedocs.io/Misc/Gameplay/skills/): Epic Fight's guard, dodge, passive and weapon systems retain their native role even though SAO's custom activated Sword Skills are being retired.
- [Official 1.21.1 changelog](https://github.com/Antikythera-Studios/epicfight/blob/1.21.1/CHANGELOG.md): capability APIs changed in 21.17.1. Implement against the pinned release, not an older tutorial's Java API.

The player-tree scope is the first Sword tree, its native passive and retirement of custom player casting. The subsequent v0.2.87 native NPC sword adapter is described in [NPC_NATIVE_COMBAT.md](NPC_NATIVE_COMBAT.md); NPC research allocation and additional trees remain unimplemented. The earlier migration proposal above records the boundary at the original v0.2.86 checkpoint. See the associated successful workflow run for compile, runtime and screenshot evidence for a particular source commit.
