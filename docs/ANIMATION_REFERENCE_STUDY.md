# Uploaded animation reference study — 2026-11-29

Source: ten user-provided release JARs, inspected as ZIP/JSON and Java class metadata/bytecode, not launched. This is reference research and a corrective implementation specification, not a claim of a new exported animation or successful Minecraft test. Do not commit or redistribute the uploaded JARs, meshes, textures, keyframe arrays or modified copies of their restricted animations.

## Inventory

Timed Epic Fight JSON tracks under animmodels/animations (excluding data subfolders, armatures, models and metadata; identical track data can recur across packs):

| Reference release | Timed clips | Biped path clips | Formats (matrix / attributes) |
| --- | ---: | ---: | ---: |
| Epic Fight 21.17.3.1 | 386 | 272 | 357 / 29 |
| Weapons of Miracles 2.0.178 | 489 | 376 | 489 / 0 |
| DawnDay 21.17.1.2.1 | 347 | 347 | 50 / 297 |
| Epic Fight Extra 1.2.2 | 543 | 429 | 522 / 21 |
| WoM Plus 21.17-1.0.1 | 112 | 112 | 0 / 112 |
| Simply Swords Epicfied Reforged 0.6 | 213 | 213 | 171 / 42 |
| Blades of Majestica 1.0.0 | 25 | 25 | 25 / 0 |
| Eternal Hunts 0.3.2 | 0 | 0 | 0 / 0 |
| Legendary Monsters 2.2.2 | 0 | 0 | 0 / 0 |
| L'Ender's Cataclysm 3.27 | 0 | 0 | 0 / 0 |

Total 2,115 timed JSON files; 1,740 exact canonical animation-array SHA-256 hashes (not a claim of 1,740 distinct artistic motions). The last three use different systems: Legendary Monsters and Cataclysm contain Java animation classes for creature/boss models, and Eternal Hunts contains no comparable timed biped clips. Prioritize WoM, DawnDay, Epic Fight Extra and WoM Plus for current humanoid movement. Inspect monster classes when authoring species and bosses.

## Concrete measured examples

Representative file paths below are relative to each JAR's assets/<namespace>/animmodels/animations/biped/. Measurements are peak horizontal *raw root track* displacement from its first key, in asset coordinate units, not measured in-game displacement or permissible SAO travel. Matrix root data uses Blender XY plane (Z up); attribute root locations use XZ plane (Y up). Epic Fight's pinned JsonAssetLoader converts matrices through BLENDER_TO_MINECRAFT_COORD and bind transforms; attribute records provide loc/rot/sca directly. Never equate raw movement with server-approved displacement; animation properties, target scaling, clipping and root correction affect gameplay.

| Reference | Clip | Duration seconds | Root keys | Tracks | Raw horizontal peak |
| --- | --- | ---: | ---: | ---: | ---: |
| Epic Fight | combat/sword_auto1.json | .60 | 4 | 20 | .24 |
| Epic Fight | combat/sword_auto2.json | .60 | 6 | 20 | .99 |
| Epic Fight | combat/sword_dash.json | .60 | 5 | 20 | 1.48 |
| WoM | combat/moonless_crescent.json | 1.90 | 15 | 22 | 1.78 |
| WoM | combat/katana_harusaki.json | 4.67 | 30 | 22 | 4.64 |
| Epic Fight Extra | combat/sword_auto1.json | 1.10 | 34 | 20 | 1.20 |
| Epic Fight Extra | combat/sword_dash.json | 1.40 | 43 | 20 | 4.11 |
| Epic Fight Extra | skill/rushing_tempo1.json | 1.10 | 34 | 20 | 2.13 |
| Epic Fight Extra | skill/step_forward_onehand.json | .80 | 25 | 20 | 3.90 |
| DawnDay | combat/milady_onehanded_dash.json | 1.25 | 76 | 20 | 2.60 |
| DawnDay | skill/quickstep_forward.json | .97 | 59 | 30 | 4.99 |
| DawnDay | skill/spinning_shadow.json | 2.28 | 138 | 20 | 5.49 |
| WoM Plus | combat/evil_tachi_new_dash_skill.json | 2.67 | 161 | 30 | 2.56 |
| WoM Plus | combat/evil_odachi_auto1.json | 3.50 | 211 | 28 | 5.97 |
| Blades of Majestica | cleave/strike.json | 1.10 | 25 | 20 | 0 |

Some deliberately stationary attacks (Majestica cleave) are valid; root motion should be skill-specific, not artificially applied to everything. Dense baked sampling is useful for complex fast rotations and blended footwork, but key count alone is not quality. DawnDay includes eight limb KINEMATICS helper tracks in 245 clips; WoM Plus in 101 clips. These are evidence of authored helper tracks, not evidence all are processed identically by the runtime. Several releases also include explicit Coord tracks.

## Actual pinned Epic Fight API findings

- JsonAssetLoader accepts both 16-value matrix tracks and attributes (loc, rot, sca). It has loadAnimationClip(Armature), loadClipForAnimation(StaticAnimation), and matrix/attribute-aware getTransformSheet. Use the pinned loader/exporter and verify coordinate/bind conventions instead of inventing a parallel transform format.
- ActionAnimation exposes COORD, COORD_SET_BEGIN, COORD_SET_TICK, COORD_GET, MOVE_TIME, MOVE_ON_LINK, STOP_MOVEMENT, REMOVE_DELTA_MOVEMENT and MOVE_VERTICAL. MoveCoordFunctions exposes MODEL_COORD, WORLD_COORD, RAW_COORD, TRACE_TARGET_DISTANCE and other target/rotation providers. Actual ActionAnimation.move calls LivingEntity.move(MoverType.SELF, getCoordVector(...)) and synchronizes animation positions. This is a real motion interface, not a visual-only translation. Do not blindly enable stock motion because existing SAO validates target, floor and safe zones; avoid double motion with the separately driven step controller.
- AttackAnimation supports Phase arrays, collider phases and timing. Epic Fight Extra includes MultiPhaseDashAttackAnimation and DodgeAttackAnimation. This is a useful architecture reference for one continuous master action with discrete hit windows, without importing that mod's assets/code or weakening the existing paid-strike sequence.
- InverseKinematicsProvider exposes applyFabrikToJoint, ray-cast tip positioning and related simulation hooks. Evaluate the actual biped support and integration contracts before using it for feet; presence of an IK API (including dragon-specific functionality) does not prove it works for humanoid foot locking out of the box. Authoring-time IK with Blender is a viable primary route.
- Epic Fight Extra has directional step/roll variants, one-/two-handed variants, guard, active guard, guard break and greatsword dodge-attacks. DawnDay and WoM Plus have weapon-specific guard/parry/stance/dash tracks. Use these patterns to inform our original unified K menu's contextual defensive techniques, rather than giving every weapon one generic animation.
- Majestica has separately authored cleave windup/strike/cancel, judgement raise/call/cancel and plunge charge/plunge/cancel clips. Use explicit cancellation/recovery and preview evidence instead of hiding animation interruptions. Simply Swords Epicfied also has declarative constructor/properties entries and animation tracks: useful for future content tooling, not a reason to trust arbitrary external invocation strings.

## Correct the current SAO pipeline

The current EpicFightSaoAnimations.SkillStrike overrides getCoordVector to return Vec3.ZERO. The original motion-less behavior was intentional because the server separately drives Sonic Leap. The new experimental SaoSwordMotion/EpicFightSkillBridge adds short real ground steps, but the skeleton is not yet matched to those movements, and the branch has not been runtime accepted. EpicSaoSwordPath synthesizes a weapon-arm trajectory on a time-scaled stock attack, adds separate stance offsets and model-only turns. That can produce inconsistent hips/shoulders/legs, sliding feet and mismatched timing; the previous numerical blade/hit checks do not establish natural choreography.

1. Author original Horizontal master action on the official compatible rig, with one continuous whole-body timeline: weight shift into preparation, step timed with pelvis motion, natural grip/wrist/elbow, chest rotation, planted support foot, free-arm counterbalance, contact, follow-through and recovery. Establish ground reference and separate authored physical-motion curve from local skeletal pose. Keep vertical movement and body turning bounded to legal action. Export via Blender/API and validate the same asset drives collision and rendered pose. Use original animations; no copying measured trajectories or restricted keyframes.
2. Select a single physical movement owner. Either native Epic Fight coordinate motion with SAO-authorized bounded segments and verified network behavior, or existing server-authoritative movement driven by the exported phase curve, not a disconnected constant push. If the latter, keep the Epic Fight coordinate override intentionally disabled and reconcile the pose with measured displacement. Never apply both motion paths, teleport through walls or allow client authority over hits. On blocked movement, target loss, safe-zone/floor boundary, interruption or incompatible traversal, stop safely and choose valid in-place/cancel behavior; test different distances.
3. Author all other skills individually. Keep Slant diagonal and Vertical overhead with genuine weight shift; Sonic Leap is a longer measured advance, not frozen dash; Horizontal Square requires lateral/rotational advancing footwork, Vertical Square coordinated rising/descending strikes and alternating steps. Rebuild Twin Fang, Cross Slash, Tempest, Rising Arc, Starfall and Eclipse as distinct continuous full-body actions. If separate runtime clips are retained, slice them from the same master action with shared boundary pose and velocity rather than reset legs to unrelated animations. Genuine pivots require feet/hip timing, not merely spinning the model in place. Preserve known hit/cost/wear/mastery/recovery/Skill Connect contracts or explicitly revalidate any changed timings.
4. Compare actual real-client capture at front/side/three-quarter camera, full speed and slow motion, with measured entity displacement and timestamps for preparation, contact, follow-through and recovery. Inspect foot drift, knee/elbow orientation, grip, clipping, support foot, pelvis, pose continuity, hit/collider agreement, obstructed step, interruption, terrain and near target. Keep actual no-collateral, stamina/cooldown, save/reload and current Phase 1 gates. Do not mark complete until all twelve original animations look good in game. Preserve fallback until imported pilot and full roster accepted.

## Asset permissions

Epic Fight explicitly distinguishes GPL-3.0 code from all-rights-reserved assets (LICENSE-ASSETS); WoM, DawnDay, Epic Fight Extra, WoM Plus, Majestica and Eternal Hunts declare all rights reserved, Cataclysm distinguishes LGPL code from restricted assets, Legendary Monsters has an unresolved mod_license placeholder. Simply Swords Epicfied declares GPL-3.0-or-later but carries reimported asset namespaces; do not infer third-party art rights from the overall label. Treat uploaded clips as research/reference only unless exact permissions are verified. Keep any local reference files out of shipped mod and Git. No new runtime dependency is necessary for this study.

Next implementation gate: one properly authored original full-body Horizontal with native export, synchronized measured movement and visually accepted gameplay before expanding roster. No Blender installation or manual animation required from player. Current execution environment has no Blender executable or Minecraft client available for that validation; do not claim completed import/render based on this analysis.


## Native Horizontal pilot — implementation candidate

An original 0.72-second, 20-joint native attribute-format animation is now present at assets/sao/animmodels/animations/biped/combat/horizontal_authored.json. It was authored offline from an original phase timeline, using only the installed biped bind rig for compatibility, with a two-bone leg and arm solve; no reference animation tracks were copied. There are 20 sampled keys per joint. Horizontal now loads this native asset through Epic Fight rather than rebuilding a stock swing. The other eleven skills retain their previous choreography pending their own original rebuilds.

Original authoring key poses (seconds, pelvis height, hip yaw, torso yaw): 0/.68/8/-6; .10/.65/-13/-20; .19/.65/-22/-21; .31/.67/4/9; .43/.66/26/25; .54/.67/16/12; .72/.68/8/-6. Active hit interval remains .19–.43. Nominal actor displacement is .18 forward and .16 actor-right, eased over .19 s; right foot steps during preparation, left foot remains the support through contact and follows in recovery. The nominal plan can be reduced or blocked in real terrain; true terrain-dependent foot locking and stationary fallback choreography are still open. The real server velocity is driven from the backend's active clip phase, not during its link animation. Epic Fight's native coordinate output remains disabled to prevent double motion. No hit, mastery, stamina, cooldown, damage or reach rule is removed.

Offline reconstructed skeletal interpolation (not actual Minecraft): 20-joint/20-key committed asset values match the locally checked quantized export. Minimum active blade-direction dot 0.99974; tip horizontal span 2.4174 model units; tip height range .01386 model units; nominal planted foot drift .01330 model units. These are mathematical model-space checks, not visual/runtime proof. Native clip loading and original collider-path validation, live forward/right displacement and existing damage/wear/proficiency/cooldown/no-collateral checks are required in the client probe. All 33 non-rush strikes also have experimental safe movement profiles, with Sonic Leap retaining its separate driver; none of those new movement changes is runtime accepted yet. No new mandatory dependency. Blender is not installed in this execution environment, so the pilot uses original keyframed native data generated with Python/Scipy rather than a Blender export. Do not declare all sword animations remade or Stage 1B finished. Next: actual Minecraft client acceptance and visual refinement of Horizontal, then the remaining original skill assets individually.


## Three basic cuts — native asset implementation candidate (2026-11-29)

Extend the original Horizontal pilot with separately authored Slant and Vertical; no third-party animation keyframes copied. All three use the exact installed Epic Fight 21.17.3.1 biped rig and native attribute-format JSON, with distinct anticipation, pelvis/torso posture, lead/support feet, wrist/weapon trajectories and recovery. Slant steps left and cuts diagonally across the body; Vertical steps right, raises the sword overhead and transfers weight into a descending strike. The existing attack contact timings, damage, costs, reach and hit counts remain unchanged.

| Skill | Duration / contact window (s) | Joint tracks / keys per track | Nominal forward/right step | Offline blade-direction minimum dot | Offline support-foot drift |
| --- | --- | --- | --- | --- | --- |
| Horizontal | .72 / .19–.43 | 20 / 20 | .18 / .16 | .99974 | .01330 |
| Slant | .68 / .18–.40 | 20 / 22 | .20 / -.14 | .99976 | .00565 |
| Vertical | .77 / .23–.46 | 20 / 22 | .19 / .10 | .99739 | .00536 |

Original Slant posture samples (time, pelvis height, hip yaw, torso yaw): 0/.68/8/-6; .09/.65/-14/-25; .18/.61/-21/-26; .29/.61/5/10; .40/.59/29/24; .52/.62/17/10; .68/.68/8/-6. Right support foot stays planted through the contact, left foot steps in preparation. Slant's measured offline tip delta is -1.729 X, -1.635 Y, with mid-contact Z -1.479. Vertical posture samples: 0/.68/8/-6; .11/.66/-6/-8; .23/.68/-4/-4; .345/.64/3/3; .46/.61/9/6; .60/.65/10/-3; .77/.68/8/-6. Right lead foot steps; left support stays planted through contact. Vertical's measured tip delta is .016 X, -2.405 Y, with mid-contact Z -1.416. All measurements are offline model-space geometry under nominal motion, not Minecraft gameplay or artistic approval. Quantized data read back from GitHub matches the generated source checksums for all three files; explicit attributes, normalized quaternions, synchronized keys and durations checked.

Pinned JAR bytecode review revealed three pilot integration defects: JsonAssetLoader defaults to MATRIX without an explicit format; dedicated server attack loading prunes joints outside the collider ancestry; ActionAnimation.correctRootJoint removes horizontal root offsets and correctRawZCoord can re-add root Z during links. Add format=attributes to Horizontal, require full rig coverage on client but complete weapon ancestry on dedicated server, and preserve local pelvis offsets for our three native assets by overriding those correction hooks. Physical motion still has exactly one owner: the bounded SAO server step, not Epic Fight's native coordinate output. Generalize the eased preparation displacement from the actual clip clock to each cut's windup. Preserve collision, target distance, movement abort and existing hit authorization. No extra damage or reach. The existing experimental profiles for remaining strikes are not native choreography; Sonic Leap retains its original separate rush.

The client probe now requires each of the three cuts to load its independent native asset and produce real forward and appropriate lateral player displacement, in addition to all previous actual hit/stamina/wear/proficiency/cooldown/bystander gates. Deterministic simulation assertions cover the three preparation curves. These new assertions are committed but full compile, dedicated server, Minecraft client run, obstructed/shortened-step pose behavior and visual review remain pending. No new JAR released or version accepted by this entry. Remaining nine skills still need original full-body animation assets; next priorities are verifying the three pilots in Minecraft, then Sonic Leap and both square techniques with continuous footwork and real movement. Do not infer that all twelve animations are remade.


## Native Sonic Leap and Square candidates — 2026-11-29

Added nine original 20-joint native clips, selected directly by Epic Fight: Sonic Leap (one), Horizontal Square (four), Vertical Square (four). These extend the three native basic cuts to six techniques / twelve separate strike assets. Authoring uses scripts/extract-sword-rig.py with the user's pinned 21.17.3.1 JAR (SHA-256 8b882554cf10086398340fbdc741819ee72a801a3adce516c7f4768326a39526), then scripts/author-sword-combos.mjs with the derived local bind-transform JSON. This is original mathematical IK/keyframe authoring, not a Blender export or Avalon's actual API. No third-party clip keyframes or reference meshes are shipped.

- Sonic Leap has its own crouch, alternating rush strides, forward lean, overhead blade path and landing/recovery. The existing measured physical advance and safety controller remain unchanged. Matching dynamic rush distance to exact foot contact still requires real runtime review.
- Horizontal Square has coordinated forehand/backhand/turning backhand/forehand, alternating leg and torso motion, a model-root pivot in the existing post-contact inter-strike turning window, and original boundary stances. Vertical Square has distinct overhead/ascending/ascending/overhead poses, changing lead feet and recovery. All six adjacent Square clip boundaries share exactly the authored local pose (quaternion sign equivalence allowed); the existing Epic Fight link and dispatch remain, so this alone does not establish seamless in-game playback.
- Both Square skills now use the actual per-strike frame-marker windup to drive the collision-checked SAO ground step, not an unrelated fixed-time impulse. Physical movement remains server-authorized with target gap, terrain, safe-zone and floor checks; native coordinate output is still disabled to avoid double movement. Shortened/blocked steps, turn foot planting, the rush and render/actual collider agreement require live inspection. Existing contact phases, costs, damage, reach, confirmed-hit sequence, cooldown, mastery, wear and no-collateral requirements are unchanged.

Offline checks on the generated native assets (model space, not gameplay): minimum active blade direction dot >= .99996 for the nine new clips; horizontal tip height span <= .005 model units and span >= 2.315 X; vertical tip excursion >= 2.366 Y. Nominal contact support-foot drift for Square clips <= .047 units; some IK reach clamping and turn-phase foot sliding remain possible. These are geometry checks, not guarantees of natural movement. GitHub readback verified 12 distinct native JSON assets, 8,860 joint keyframes, six matching Square handoffs, maximum component-boundary error 1.235e-7, correct phase keys, normalized quaternions and full track coverage. scripts/verify-native-sword-assets.py is now called by the real client probe before launch; the probe additionally requires all twelve native loader markers and actual bounded player displacement for the Square and basic cuts. Pure Java test assertions are extended, not claimed Gradle-tested in this session.

No compiled JAR, Minecraft client run or in-game visual acceptance from this environment. The six extended techniques (Twin Fang, Cross Slash, Tempest, Rising Arc, Starfall, Eclipse) still use the old choreography and need independent authored rebuilds. Preserve original branch history and all required real-client tests. Avalon remains optional and unverified; these assets do not depend on it.

## Actual client result #577 — real movement demonstrated; acceptance failed

Run https://github.com/anjo7778/sao-mod/actions/runs/46270409384 on 9468ff799c32d626e2cea796552592793ca3c60a passed compilation and foundation GameTests, launched the graphical Minecraft client, loaded all 12 native strike assets (34 total clips preloaded), rendered the new Horizontal and confirmed one landed hit. The regression assertion deliberately failed: observed server player displacement (-0.2444180935, 0, 0.2748066239) has horizontal length about .368 blocks, above the .34 test cap and greater than the nominal .241 step. This is actual player position movement, not model movement. Other skills' runtime movement remains untested in that run. Artifact 15313737702 contains the real frames and logs. Phase samples show windup at tick 8, landed hit during contact at tick 14 and follow-through at tick 19. The log also contains datapack animation constructor warnings for authored assets; all twelve explicitly registered clips subsequently loaded. Do not treat that as complete runtime acceptance.

Correct a plausible stop-packet defect: stopStep previously skipped the explicit stop when the server velocity was already zero, even if the client retained the last sent impulse. Send the zero horizontal motion packet when the server velocity is zero or still consistent with our owned step; preserve unrelated faster or transverse movement. Log measured step stops at debug level. This is a candidate correction, not proof of the overshoot's exact cause; retain the .34 acceptance ceiling and all existing safety gates. Run the actual graphical probe again before declaring success. Avalon binary audit is documented in DEVELOPMENT_TOOLCHAIN.md; no incompatible runtime dependency introduced.
