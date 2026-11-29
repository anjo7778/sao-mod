# Reusable motion import library

The additional importer lives in `tools/mocap/`. It reuses the unchanged
`scripts/retarget-ual2.py` UAL retargeting and wrist-grip code. The reference
pipeline supports UAL GLB, not CMU BVH. BVH support is new and requires visual
calibration; the fact that a dataset was downloaded/indexed is not playback
acceptance. Existing CMU data is not downloaded again.

## Workflow

The current acquisition and review counts are in
[`ANIMATION_IMPORT_REPORT.md`](ANIMATION_IMPORT_REPORT.md). The searchable
animation inventory is [`animations.csv`](../animation-library/reports/animations.csv).
Original datasets remain in the ignored `.local/datasets/` cache; they are
neither committed nor included in the mod JAR.

Use Python 3.11+ with `tools/mocap/requirements.txt` installed. Set `CACHE` to a
directory **outside** the mod source and resource directories. On Windows use
the same commands with an explicit Python executable if necessary.

```
python tools/mocap/import_library.py --cache CACHE acquire
python tools/mocap/import_library.py --cache CACHE scan
python tools/mocap/import_library.py --cache CACHE convert --ef-jar EPICFIGHT_JAR
python tools/mocap/import_library.py --cache CACHE segment --only lafan1 100style
python tools/mocap/import_library.py --cache CACHE convert --ef-jar EPICFIGHT_JAR
python tools/mocap/import_library.py --cache CACHE report --output REPORT_DIRECTORY
```

`sources.json` is the reusable source registry: stable source IDs, pinned Git
revisions/archive hashes, original links, licenses, attribution, source type,
and retarget profiles. Add sources there, review their actual terms, and add an
explicit bone mapping for a new rig. Supported import formats are BVH and
GLB/glTF; FBX/DAE files are retained in original archives, not falsely counted
as additional motions or silently converted without an importer.

Acquisition uses repository-local Git LFS, verifies LFS object integrity,
rejects pointer files, checks archive CRCs and configured cryptographic hashes,
and supports resumable HTTP downloads. Originals, extracted data, catalogs and
candidate outputs stay under `CACHE`, outside compiled resources. ZIP path
traversal, links and case aliases are rejected. HTTP downloads with published
checksums are verified before finalization.

`scan` inventories animations rather than counting alternate FBX/GLB exports
as separate motions. Apple resource forks and mannequin meshes are excluded.
Categories are inferred from filenames and remain explicitly subject to
semantic review. The catalog distinguishes capture from authored game motion.
Decoded duplicate detection includes joint rotations, positions, root travel
and timing; visually similar variants are not silently deleted.

The BVH reader uses each joint's declared intrinsic rotation order and actual
position channels. Six-channel child translations replace the offset, which
is essential for Bandai's exports. Retargeting normalizes units and initial
facing, retains subsequent turns and source sample times, maps the exact
pinned Epic Fight biped, collapses extra spine joints, and preserves captured
rotation changes. Root travel is extracted once into `Coord`, with vertical
body positioning in `Root`. Contact-gated two-bone leg IK reduces planted-foot
drift with a 0.1-second correction ramp. Large residuals, extreme rotations,
implausible travel, unsupported scale/morph animation, malformed files and
reference poses are withheld. Bone mapping, numerical checks and source
duration preservation are separate from visual acceptance.

Long takes remain intact. `segment` extracts at most four candidate segments
per long take at observed stance/contact or movement-energy minima, preserving
native frame ranges and source time offsets. No segment is approved by this
operation. Mixed-action semantics, source setup/T-poses, clip handoffs, terrain
contacts and profile-specific wrist/head alignment require review. Source
records and derived segments are counted separately in reports.
100STYLE's included `Frame_Cuts.csv` removes the author's setup/T-pose ranges;
the catalog records the exact source frame bounds. Segments outside those
bounds are withheld, and cuts that change a candidate invalidate its approval.

## Real Minecraft review

Choose a small, useful set of candidate IDs from `catalog.json`:

```
python tools/mocap/import_library.py --cache CACHE review-pack --personal --ids ID1 ID2 --output run-mocap/resourcepacks/sao-mocap-review.zip
```

This is an **unvalidated private resource pack**, never a release bundle.
Enable that pack in the disposable development run's `options.txt` (for
example `resourcePacks:["vanilla","file/sao-mocap-review.zip"]`). The generated
`review-catalog.json` is read only when `sao.mocapProbe=true`:

```
gradlew --no-daemon runMocapProbe -PepicFightIntegration=true -PmocapReviewCatalog=ABSOLUTE_REVIEW_CATALOG
```

The run creates a fresh `sao-mocap-test` world, uses the existing authorized
Creative test mode, plays up to sixteen clips on the real Epic Fight animator,
records actual displacement/pose observations and frame-time samples, and
captures bounded screenshots from the real framebuffer. Keep the candidate
pack external. The fixture is excluded from the release JAR. Use a fresh run
directory or retain/rename the prior disposable world before another run.

The runtime catalog registers additional IDs under `sao:mocap/` and does not
assign them to skills, movement or NPC behaviors. `/saomocap list` and
`/saomocap preview ID` use the existing single-player, Creative, operator test
authorization. Preview actions have no damage or progression effects and use
the existing collision/support guards. All 34 existing paid strike definitions remain intact.

Native Epic Fight crossfades use the catalog's 0.15-second default. This
provides blending machinery; it does not establish good handoffs. Inspect the
captured entry/exit motion, foot planting, grip, pose and movement sync. Combat
assets additionally need actual authorized hit/collider/responsiveness tests.
NPC playback/behavior routing, prop alignment and crowded-scene performance
must be tested before assigning clips to those systems.

## Approval and packaging

The accepted baseline is `animation-library/baseline/accepted-assets.zip`.
It retains all 92 selected resources from the existing working 0.2.81
wheel-polish artifact: 87 animation JSONs and five catalog/license resources.
The manifest records the artifact hash and every resource hash. This includes
34 imported paid strikes, seven UAL2 previews, 34 KayKit previews and twelve
authored fallback animations. The NPC skin implementation remains present.
The imported dash failed actual Leap contact at the supported approach
distance. It remains available as a lab resource; paid Sonic Leap uses the
existing authored fallback, which passed the actual hit test. The other 33
paid strike slots keep their imported resources. No collider enlargement or
synthetic damage is used to make the dash appear successful.
`tools/mocap/check_assets.py --jar BUILT_JAR` verifies exact preservation and
that the additional previews cannot overwrite baseline resources. Source
fallback files remain in the repository; the accepted archive owns their
packaged paths so regenerated approximations cannot silently replace them.

Playback observations never automatically mark an animation validated. For
each selected clip, write an evidence review with its ID, current converted
SHA-256, `runtime_evidence` and `resource_pack` paths, and test results. Set
`validation_scope` to `player_body_motion_preview`; NPC behavior and actual
combat routing are separate acceptance work. The review command verifies the
real runtime observations and exact bytes in the observed resource pack.
The `tests` object needs `skeleton`, `visual`,
`root_motion`, `foot_contact`, `transitions`, `performance`, `weapon_alignment`
and `combat_responsiveness`. Each test has `result` (`passed` or a justified
`not_applicable`), a concrete `reason`, and existing evidence file paths
relative to the review file. Skeleton, visual, transition and performance
checks cannot be skipped. Combat requires weapon and responsiveness passes.
Record only observations actually established by the real run and inspection.

```
python tools/mocap/import_library.py --cache CACHE record-review REVIEW_JSON
python tools/mocap/import_library.py --cache CACHE package --ids APPROVED_ID --output approved.zip
gradlew --no-daemon build -PmocapAssets=ABSOLUTE_APPROVED_ZIP
```

The checked-in `animation-library/approved/public.zip` is the small default
active set, containing only redistributable player-preview clips that passed
the recorded review. An explicit `mocapAssets` property replaces that set;
private noncommercial bundles are never silently selected for public builds.
The packager verifies current hashes and evidence. Gradle independently
rejects review packs, unvalidated entries, changed payloads, unexpected raw
files and ND derivatives. Active sets are limited to 64 clips / 32 MiB to bound
initialization and memory. A large source catalog does not load thousands of
animations into the game. Default builds include no unvalidated candidate data.

Bandai is CC BY-NC 4.0. Local noncommercial approved output additionally needs
`--personal` and `-PmocapNoncommercial=true`. Ubisoft LAFAN1 is CC BY-NC-ND 4.0:
private noncommercial experimentation is kept separate, and retargeted output
is **never** admitted to distributable bundles under those terms. ACCAD is
CC BY 3.0, 100STYLE CC BY 4.0, and the covered free KayKit/Quaternius packs CC0.
Source attribution, modification notices and original included license texts
are retained. Do not relicense a complete source archive based on a script's
MIT license. Check the source catalog before any public or commercial build.

## Verification

```
python -m unittest discover -s tools/mocap -p test_pipeline.py -v
python tools/mocap/check_assets.py
gradlew --no-daemon build
python tools/mocap/check_assets.py --jar build/libs/sao-0.2.86.jar
```

Reports provide source-level acquired counts, candidate-segment counts,
conversion/rejection reasons and actual in-game validation independently.
Numerical success or screenshots alone do not certify combat behavior, NPC
integration, facial support or performance at production scale.

For isolated real animation/collider regression, use a fresh disposable
`run-combat-animation/` directory and run
`gradlew --no-daemon runCombatAnimationProbe -PepicFightIntegration=true`.
It sends production server intents in authorized Creative test mode, records
real owned-dummy damage, stamina, weapon wear and animator observations, and
captures the actual framebuffer. This does not replace the full Epic Fight
input, camera and UI acceptance suite. Both development probes are excluded
from the release JAR.

The automatically registered probe subscribers keep Epic Fight API references
in lazy workers. Normal development clients without the optional dependency
can start without loading those workers; an explicitly enabled probe requires
the integration launch flag. Onboarding and expansion fixtures also remain
outside Git.
