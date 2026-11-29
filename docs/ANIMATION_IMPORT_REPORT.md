# Animation library import report — 29 November 2026

This branch adds a repeatable acquire, scan, segment, retarget, review and
package pipeline. Downloading, numerical conversion and actual Minecraft
acceptance are counted separately. The dedicated CMU importer did not exist
in the reference branch: the working reference is the UAL2 GLB converter.
The new importer adds BVH support without re-downloading the existing CMU cache.

## Inventory

| Measure | Count | Meaning |
| --- | ---: | --- |
| Libraries evaluated | 18 | Seven acquired; eleven deferred with reasons |
| Libraries downloaded | 7 | Actual BVH/glTF payloads; no unresolved LFS pointers |
| Original animation records acquired | 4,522 | Alternate format exports are not additional records |
| Derived candidate segments | 2,728 | Separate from original acquisitions |
| Numerically converted candidates | 5,251 | Includes segments; does not mean in-game acceptance |
| Rejected records | 1,314 | Includes derived segments |
| Original long takes represented by segments | 683 | Originals retained |
| Long takes still needing segmentation | 2 | Not packaged |
| In-game approved body previews | 11 | Nine public previews and two earlier Bandai personal-use reviews |
| Additional public previews packaged | 9 | Two ACCAD captures and seven authored game animations |
| New combat or NPC behavior assignments | 0 | These require separate behavior/contact validation |

The status counts reconcile across 7,250 original/derived records:
5,240 pending converted candidates + 11 approved previews + 1,314 rejected +
683 segmented source takes + two awaiting segmentation.

| Library | Original records | License | Distribution decision |
| --- | ---: | --- | --- |
| Bandai Namco Research | 3,077 | CC BY-NC 4.0 | Personal noncommercial bundle only, with explicit opt-in |
| Ubisoft LAFAN1 | 77 | CC BY-NC-ND 4.0 | No retargeted output in distributable bundles |
| Ohio State ACCAD | 299 | CC BY 3.0 | Attribution and modification notices retained |
| KayKit Character Animations | 173 | CC0 | Reviewed subset only |
| Quaternius UAL1 | 43 | CC0 | Reviewed subset only |
| Quaternius UAL2 Standard | 43 | CC0 | Reviewed subset only |
| 100STYLE | 810 | CC BY 4.0 | Reviewed subset only; current locomotion candidates withheld |

Exact source URLs, pinned revisions, archive hashes, credits and acquisition
methods are in [sources.json](../tools/mocap/sources.json). Machine-readable
[counts and deferred sources](../animation-library/reports/summary.json) and
[animation inventory](../animation-library/reports/animations.csv) accompany
this report. The original payloads and candidate outputs stay in the ignored
`.local/datasets/` cache, outside compiled resources. They are not pushed to
GitHub. Re-running acquisition reuses verified downloads.

Additional sources checked include Rokoko, MoCap ATLAS, SFU, Mixamo, AMASS,
UMONS-TAICHI, MA-Pose, MoCap Online and duplicate CMU/ACCAD/100STYLE re-exports.
Reasons for deferral are recorded individually: interactive authentication or
checkout, research-only or redistribution restrictions, unresolved license
conflicts, unsupported marker/keypoint formats, or already-held motions.
No account, personal details or marketing consent was submitted.

## Quality findings

The rejection list contains 1,211 segments crossing author-provided 100STYLE
setup/calibration cuts, 62 rotation discontinuities, 16 reference/calibration
poses, twelve unreachable planted-foot corrections, six zero-duration clips,
four unsupported animated bone scales, and three combined discontinuity and
root-speed failures. These counts describe rejected candidates, not damaged
original source files. Originals remain available for future adapters.

The successful contact-measurement run actually rendered twelve clips in
Minecraft. Nine passed body-preview review: two standing idles, cheering,
dancing, idle, talking, interaction, folded arms and another idle variation.
Three 100STYLE forward/backward/turning clips remain withheld: their exit
heading snaps back to the player's idle heading. Good displacement/foot
metrics alone did not earn approval.

The two ACCAD standing clips have measured planted-foot drift below 0.0024
blocks over the measured source-guided contact windows. All twelve observed
root endpoints were within 0.018 blocks of the expected endpoint. This is a
single-player fixture measurement, not a terrain, NPC crowd or multiplayer
certification. Frame-time telemetry excludes screenshot capture samples;
no production-scale performance claim follows from it.

[Review findings](../animation-library/reviews/2026-11-29/reviews.json),
[actual runtime observations](../animation-library/reviews/2026-11-29/runtime-evidence.json),
[contact measurements](../animation-library/reviews/2026-11-29/contact-measurements.json),
and three real framebuffer contact sheets are retained:
[sheet 1](../animation-library/reviews/2026-11-29/sheet-0.jpg),
[sheet 2](../animation-library/reviews/2026-11-29/sheet-1.jpg),
[sheet 3](../animation-library/reviews/2026-11-29/sheet-2.jpg).
The sheets show the first playback pass; telemetry is from the subsequent
successful contact pass. Full local evidence includes the original frames
and observed review pack. Failed runs are retained and confer no approval.

A final replay against the merged combat/NPC source also completed all twelve
clips with synchronized root endpoints. Its observations are retained in
[final-baseline-replay.json](../animation-library/reviews/2026-11-29/final-baseline-replay.json)
and [three](../animation-library/reviews/2026-11-29/final-replay-0.jpg)
[additional](../animation-library/reviews/2026-11-29/final-replay-1.jpg)
[contact sheets](../animation-library/reviews/2026-11-29/final-replay-2.jpg).
The same three locomotion clips remain withheld after that replay.

Credits for these rendered motions: Ohio State University ACCAD (CC BY 3.0),
Ian Mason / Mason, Starke and Komura's 100STYLE (CC BY 4.0), Kay Lousberg's
KayKit Character Animations and Quaternius Universal Animation Libraries
(CC0). Captures were retargeted to the Epic Fight biped, with unit/facing
normalization, separate root travel and contact-gated foot correction where
reported. Original notices for shipped motions are retained in the bundle.

## Preservation and integration

All 92 selected resource bytes from the existing working wheel-polish JAR
are preserved under a hash manifest: 87 animation JSONs and five catalog/license
resources. This retains the 34 UAL2 paid strikes, seven UAL2 previews,
34 KayKit previews and twelve authored fallback motions. Existing NPC skins,
party features and custom combat source remain present. No installed mod or
existing player world is overwritten by this work.

Resource preservation is distinct from runtime eligibility. The imported
dash failed the actual Sonic Leap collider test at a 3.05-block approach,
including after a movement-budget adjustment that was subsequently reverted.
Observed root travel arrived too late for the captured blade sweep. That dash
remains a lab resource. Paid Sonic Leap uses the existing authored fallback,
which landed a real hit and moved 1.76 blocks in the disposable test world.
The other 33 paid strike slots keep their original imported assets. The hit
test still requires real damage; no enlarged collider or synthetic hit is
introduced.

The nine additional clips register under separate `sao:mocap/` IDs. They are
available through `/saomocap list` and `/saomocap preview ID` in the existing
single-player Creative operator test mode after `/sao test on`. They are not
silently assigned to NPC professions or paid combat. Native crossfades are
used and entry/exit motion is reviewed. Public default packaging excludes
NC/ND assets, unknown licenses, raw datasets and unvalidated candidates.
The active additional set is bounded to 64 clips / 32 MiB.

The source checksum guard, offline ZIP audit and compiled-JAR byte audit
protect the accepted resources. The main GitHub workflow keeps the existing
foundation, full Epic Fight graphical, expansion and onboarding acceptance
gates. Compile-only candidate artifacts remain explicitly separate.

## Verification and remaining work

Local verification on the merged source:

- Thirteen Python importer/packaging tests passed, including rejection of changed review evidence.
- `gradlew --no-daemon build runGameTestServer` succeeded; all 51 required
  Minecraft foundation tests passed.
- The final JAR reports mod `sao`, version `0.2.86`, Minecraft 1.21.1.
  Its 96 animation JSONs comprise the 87 preserved resources plus nine new
  public previews. Both new development probes are excluded.
- The real isolated combat run completed all twelve skills and 34 confirmed
  strikes, with actual target health loss and stamina costs. The authored
  Leap fallback is included in that result. See
  [combat runtime evidence](../animation-library/reviews/2026-11-29/combat-runtime.json).
- ZIP/JAR audits passed: all 92 baseline resources match their manifest,
  and all nine approved additions match their reviewed converted hashes.
- Ubisoft's acquired LFS objects passed `git lfs fsck`; the payload ZIP has
  actual ZIP bytes and no unresolved pointer. Original Bandai payloads match
  the pinned Git revision.

The full local Windows keyboard/camera suite has not passed: it encountered
camera settling and F10 input ownership failures in separate runs. The
bounded camera wait keeps its original assertions. Actual keyboard and UI
acceptance remains required in the main Linux graphical CI before a release
artifact can be published; consult the branch's Actions results. The isolated
combat pass does not override that gate.
A Creative test records ordinary zero weapon wear; it does not establish
Survival durability correctness. Keyboard, camera and UI acceptance remains
the responsibility of the full graphical regression suite.

Open work includes locomotion heading handoff, NPC classic/slim-rig playback
and behavior routing, prop contacts for professions, weapon-specific grip and
collider calibration, multiplayer/terrain synchronization and crowded-scene
performance. Katana, rapier, dual swords, daggers, polearms, axes, scythes,
crossbows, executions, swimming/climbing and facial animation remain priority
gaps. No animation in those categories is called ready merely because its
source filename or numerical retarget succeeded.
