# Native Epic Fight sword combat for autonomous adventurers

Version 0.2.87 continues the [weapon mastery direction](WEAPON_MASTERY.md) from the accepted player Sword tree. The first NPC adapter uses Minecraft 1.21.1, NeoForge 21.1.268 and the pinned Epic Fight 21.17.3.1 release. It reuses that release's existing humanoid one-handed sword attacks. It adds no custom attack animation or weapon moveset.

This document describes implementation and required acceptance. A source change, syntax parse or compile alone does not establish gameplay or visual acceptance. Final workflow evidence is recorded for its exact source in [PR #2](https://github.com/anjo7778/sao-mod/pull/2).

## What changes in game

When Epic Fight is present, a represented adventurer with a recognized Sword item and an actual native `SWORD / ONE_HAND` capability fights its authorized quarry through Epic Fight's humanoid animation engine. Compatible shields remain equipped. Unsupported weapon styles do not fall through to a second melee executor.

The existing solo and party hunt services still acquire and validate the target, approach real reachable ground, choose cooperative attack openings, cover wounded members and withdraw. They request an attack only at the native humanoid AI's two-block approach distance, with actual line of sight and a valid live hunt. Epic Fight decides whether the animated weapon actually collides. A started attack can miss or be interrupted; requesting an animation grants no hit, XP, loot or currency.

The existing party ledger records real positive hits. A genuine fatal contributor is retained before the death event closes the hunt; the final damage callback normally records the contribution first, and the death handler's confirmation is idempotent. Existing funded bounty, assigned treasure, inventory ownership, physical return and replay protection remain in their original systems.

Native hits on an owned steel sword cause one existing inventory wear transaction. The transaction uses the weapon captured by the real native damage source, not a later displayed item. A native attack serial prevents repeat payment of the same wear transaction. Existing enchantment/durability rules still apply; the plain-weapon fixture expects exactly one damage point per hit.

## Single combat authority

`CombatBackend.npcUsesEpicFight` establishes ownership before checking whether a patch is ready. An initializing or unsupported native patch therefore cannot cause a legacy attack as fallback.

`SwordCombat.npcStrike` routes to `NativeNpcCombat` before creating or advancing the old sword clock. Native NPCs do not receive the legacy damage multiplier, custom guard/dodge responses, custom attack/reaction poses or skill execution. Historical saved clocks, learned data and earned progression remain intact. The previous executor is retained for the optional standalone load path without Epic Fight.

`EpicCityNpcPatch` extends the pinned `HumanoidMobPatch`. It registers the native BIPED armature and the attributes required for a custom humanoid entity. Automatic Epic Fight attack/chasing goals are suppressed so they cannot independently start attacks outside the SAO hunt/party controller.

The adapter requests the native `epicfight:biped/combat/mob_onehand1` and `mob_onehand2` clips. Their original anticipation, rotation, movement, phases, collision and recovery remain unchanged. The patch delegates only from the real native collider callback into Epic Fight's normal `MobPatch.attack` path. There is no separate timer that calls `hurt`, no additional collider and no forced successful hit.

Before delivery, the patch requires the exact quarry, level, current target, original held-stack identity and unchanged item state, supported native capability, current line of sight and a still-authorized hunt. It rejects other collided entities and repeated delivery attempts for the requested single-hit clip. Its exact in-flight damage-source identity remains valid through synchronous Incoming, death and Post callbacks, including a displayed-item refresh after wear.

An invalid unclaimed attack is canceled through the native animator. A delivered attack keeps its native recovery even after the target dies or the inventory display changes. Live attack authorization is transient; no in-progress animation becomes a saved reward or resumed synthetic hit.

The party controller validates the live hunt, arena, deadline and critical health, and yields a wounded member's turn before deferring to native action/hurt movement. It does not declare a withdrawal path blocked while Epic Fight has suspended the mob's ordinary movement tick, or while Minecraft's ground navigator cannot update its path (for example, during airborne knockback). Reachability is evaluated again when native movement ends and pathfinding is available; an actually unavailable cover path still causes the existing retreat.

## Appearance and renderer ownership

The patched renderer is active for native action/recovery and hurt states. Accepted noncombat walking, menus, work, eating and skin-gallery poses retain their existing renderer.

During native combat, the existing NPC skin catalog and saved appearance determine texture and classic/slim rig. The native mesh is BIPED or ALEX accordingly. Epic Fight supplies animated held-item and armor layers. NPC head/body cosmetics use the actual animated Head/Chest joints; relief binds the existing NPC masks to the native mesh's weighted triangles.

The vanilla cosmetic and relief layers are suppressed for that native render so they cannot duplicate geometry or drift with a root-only transform. Decoding and geometry preparation happen on client ticks with bounded twelve-entry caches/queues. Resource reload invalidates the native bindings. Correct classic/slim vanilla model selection is retained when populating the shared NPC relief cache.

NPC texture limits, stable skin assignments and all credited assets are preserved. Player skin selection, the separate 8192-pixel import path, player relief state and the player Sword tree are unchanged by this adapter.

## Required acceptance

The main release workflow must pass the native NPC dungeon gate before JAR publication. The existing separate NPC skin/dungeon workflow remains required regression evidence.

- Compile and run the configured pure checks and Minecraft server GameTests, including the standalone load path.
- Retain native player weapon/defense/camera, Sword research purchase/earned point/two-process persistence, expansion travel, onboarding and player-skin acceptance.
- In an explicitly controlled initial fixture, prepare two autonomous party members, real owned plain steel swords, armor, one classic and one slim credited appearance, and navigable shrine approach/withdrawal terrain.
- Reject an unauthorized quarry request and a plain legacy outgoing attack. Neither negative check may count as a successful hit, earned progression or reward.
- Let production navigation, hunt selection, native animations/colliders, actual damage, kill settlement, assigned loot and return run normally. No later damage, teleport, XP or reward injection may satisfy the success scenario.
- Independently observe real positive Post damage with the exact native source/animation, one wear transaction per successful native attack, matching displayed/owned weapon, unchanged legacy sword clock and both actual contributors.
- Observe actual native render callbacks for classic and slim meshes, animated armor, changing Tool_R pose and captured framebuffer frames. Produce and inspect the motion clip and original frames; source registration alone is not visual acceptance.
- Exit the writing process successfully, reopen the same world in a separate JVM and compare cleared site, exact equipment and worn weapon, saved appearance, paid receipt and replay rejection. Require both real process exits, logs and evidence files.
- Inspect the final packaged JAR for the new integration classes, existing dependency lock and credits, and exclusion of every development probe family and nested class.

The fixture's initial gear and appearance assignments are identified test inputs. They are not evidence of autonomous crafting or acquisition. Existing earned combat and item-transfer evidence remains distinct.

## Scope and remaining work

This is the first native **NPC sword attack** adapter. It does not implement NPC research-point choices, additional weapon-family trees, dual wielding, ranged/magic migration, native NPC guard/parry/dodge decisions, broad mixed-class parties or guilds. Carrying a compatible shield is not a claim that the new adapter supplies shield tactics.

The client acceptance covers a controlled floor-one two-member shrine encounter and graceful reopen after completion. Mid-encounter/crash recovery, arbitrary terrain and larger group coverage, every skin/armor combination and crowded-city performance remain separate gates. The bounded caches prevent unbounded per-NPC texture work; they are not a measured FPS guarantee.

## Exact API reference

The adapter was checked against the official [Epic Fight 21.17.3.1 sources archive](https://cdn.modrinth.com/data/vu3NZ5Ma/versions/8HHhJt6i/epic-fight-21.17.3.1-mc1.21.1-neoforge-sources.jar), SHA256 `0598783743ef6e506b72c5c8059c1a3b0a39927d3861586289edc518c47ee458`. Relevant primary classes are `HumanoidMobPatch`, `MobPatch`, `AttackAnimation`, `MobCombatBehaviors`, `ServerAnimator`, `MixinDamageSources`, `PHumanoidRenderer` and the Epic Fight registry/render event hooks. Runtime acceptance remains necessary even when these API signatures match.
