# v0.2.60 HD local avatar candidate

In an Aincrad singleplayer world, press F8 (rebindable in Controls), choose Classic or Slim, and drop one UV-mapped PNG on the screen. Supported resolutions are 64, 128, 256, 512 and 1024 square. Input PNG limited to 8 MiB, decoded RGBA to 4 MiB per active texture. Standard UVs only; arbitrary generated atlases must be remapped. Native image decoding retains exact resolution and overlay alpha; one active texture, explicit local import, no internet or account uploads. A valid saved selection is stored in the world under sao-avatar/<player UUID>.avatar; malformed/missing assets fall back to the account skin. Reset returns to account skin; unrelated worlds and multiplayer remain unchanged. Preview uses existing player geometry and vanilla inventory render. New tests verify PNG header bounds and actual Epic Fight client texture selection, invalid input rejection and local persistence reload. This candidate still requires real compile, runtime and visual acceptance. No user's artwork is committed publicly. Full NPC appearance pools, custom rigs, actual 3D ancestry attachments, quality LOD and full first-entry character creation remain future work.

Initial verification: build 46184425690 passed the real 256-pixel Epic Fight avatar test, compilation and Minecraft GameTests; the separate expanded-world client travel gate timed out after opening the save, so no new release artifact was certified. The next acceptance run requires 1024-pixel import, exact native texture dimensions, invalid import rejection and persisted reload with Epic Fight. The user-provided textures remain local; a synthetic test image verifies the renderer rather than claiming the supplied artwork was visually inspected in Minecraft.


## v0.2.61 — local modular avatar candidate

F8 now opens a compact SAO-style tabbed wardrobe. The background override suppresses the vanilla blur; drag the preview to rotate, scroll to zoom. Skin import still accepts standard UV PNGs through 1024 square without resampling. Body presets apply bounded visual-only width, height and depth scaling to the existing rig and equipped layers; they do not alter the player's collision, reach, speed or progression. Hair, Beastkin attachments, and clothing are original tapered 3D primitives, with independent hair and shared accessory/cloth color choices. Select Human, Wolfkin, Catkin, Foxkin, Rabbitkin, Lionkin, Deerkin, Bearkin, Tigerkin or Avian explicitly. Tail motion is cosmetic, and potentially conflicting attachments are hidden under head/chest/leg equipment. Reset 3D does not delete the imported PNG. The per-player .looks file is schema-versioned, bounded, atomic, independent of .avatar, and missing/invalid profiles use the original model. Only the eligible local singleplayer avatar is affected.

The native layer uses existing animated head and torso coordinates; a candidate optional Epic Fight layer adapter follows its head/chest joint matrices rather than creating a competing skeleton. A real graphical release gate requires F8 preview interaction, visible geometry submission, saved profile reload, a 1024 texture, and the existing combat/expansion regressions. Visual review and exact pinned API compatibility are not established until CI and screenshot inspection. This is not a full custom humanoid mesh or facial animation system, no community NPC skins or remote/model imports, no server races, no custom armor retargeting, and no racial bonuses. Height/width presets are render transforms only. All nine ancestries are selectable, but the first probe exercises one representative Foxkin outfit. Full NPC rig sharing, data-driven packs, physics, and per-ancestry visual acceptance remain separate work.


## v0.2.62 — native HD skin relief candidate

Imported local classic/slim skin PNGs keep their original resolution and transparent outer-layer UVs. The new renderer samples alpha masks at up to two cells per vanilla pixel, merges opaque rectangles, creates exposed edge walls, and binds relief to the existing animated surface triangles. It does not invent geometry for artwork painted on the base layer. The Skin tab offers Off, Subtle, Normal and Deep. Geometry is simplified with distance and hidden beyond 24 blocks (normal underlying outer layer remains). Armor-covered parts suppress the extra relief. Native articulated limb and Epic Fight weighted overlay triangles are supported through the existing renderer paths. No external skin-layer dependency or file migration is required. Local skin and profile changes invalidate cached geometry. First-person hands, translucent edge detail smaller than the mask grid and other players/NPCs are not yet part of this candidate. The new gate requires actual six-part submission with both classic and slim 1024 textures; screenshot review remains necessary to validate final appearance.


## v0.2.63 — atlas seam isolation

A UV edge can be shared by spatially unrelated surfaces (e.g. pants-side top and boot underside). Earlier relief clipping could bind side walls to both neighboring faces, even when the underside texture was transparent. Relief walls now require source-triangle area on the opaque side of the edge, and zero-area front intersections are rejected before clipping. The deterministic regression uses a small occupied mask cell adjacent to each sole's UV rectangle and requires no sole geometry while retaining the correct side wall. No PNG, skin profile, UV layout or animation changes are required. The user's reported detached pixels still require visual retesting.


## Stage 1B — stable cosmetic identity candidate

The current direction retains HD standard Minecraft geometry with improved 3D relief, hair/clothing/ancestry layers rather than mandatory full-body custom models. AvatarLooks now reads through the common AvatarProfileCodec: schema 1 stays readable and schema 2 writes stable race/ancestry IDs on explicit save, keeping all body/hair/ancestry/outfit/tone/relief choices. Files are not rewritten just by opening a world. Existing local skin assets are unchanged. Unsupported or mismatched IDs use the existing safe render fallback; keep original profile intact unless the user saves a new choice. The built-in codec is a prerequisite for future data-driven race catalogs and persistent NPC appearance, not their completion. Verify actual in-game reload, classic/slim, 1024 textures, existing geometry and Epic Fight compatibility before acceptance.


### Persistent NPC wardrobe candidate

NPC projections now read saved cosmetic identity and use the existing player attachment geometry. Local built-in vanilla base textures remain unchanged. The initial generated profiles use human ancestry, existing skin hair and standard body proportions with deterministic clothing accents; no external skins, gameplay changes or new geometry assets. Distant attachment rendering is suppressed. The NPC population owns the saved code so migration or unloading cannot reroll an appearance. Visual acceptance is separate and still pending.


### F8 creation preview and identity candidate

3D wardrobe modifications are now staged and previewed before Apply 3D; Cancel/Escape leaves the saved geometry unchanged. PNG import, reset and classic/slim texture selection remain explicit immediate saves, not part of the reversible 3D draft. Select Human/Beastkin then supported ancestry; randomize within the chosen race. Identity opens an optional separate confirmation panel, with a validated name and starter weapon preference. It records a real server-backed alias, not a Minecraft account rename or grant of items. Initial appearance and identity are separately saved. No mandatory reroll or new-world grant is implemented. Verify client preview, packet round trip, persistence and actual visual quality.


The opt-in Aincrad Adventure preset now offers the wardrobe and identity flow on first entry. Continue commits the geometry draft; confirmed identity enables Link Start and a real one-time starter kit only in the new preset, subject to the server's eligibility and inventory checks. The original Aincrad preset remains unchanged. The current Link Start is a brief skippable screen, not final cinematic polish. PNG operations remain separate local saves.


### HD detail and NPC resource-pack candidate

Close-up alpha relief now samples up to four cells per vanilla pixel. Sparse isolated alpha flecks remain in the original texture but are not extruded into disconnected walls; dense meshes fall back per part to the existing medium detail. No resizing of the PNG. The avatar preview reserves extra head/boot space at normal zoom and right-click resets angle/zoom. Resource pack creators may provide correctly UV-mapped **wide-arm** PNGs under assets/sao/textures/npc/<uuid>.png or assets/sao/textures/npc/pool/00.png through 31.png. The UUID override wins, otherwise a stable UUID slot is used; missing or invalid PNGs use the original NPC base skin. Only local licensed assets are intended; no downloads, arbitrary humanoid meshes or private player artwork. The catalog validates up to 64 matching assets on resource reload. HD NPC textures do not yet get the player-specific relief renderer. Visual acceptance and curated actual skin artwork are still required.


### Full-screen character studio

F8 and first entry now share a full-screen RPG editor with a large real player preview, direct selections, swatches, and full-body/face close-up. Drag to rotate, scroll to zoom, right-click to reset; select Full body or Face at any time. Drag a 64–1024 UV PNG onto the creator to preview it. PNG import/reset/model changes stay in memory until explicit Apply appearance / Confirm identity; closing without applying reloads the prior saved PNG. The PNG and geometry still persist independently. First entry has the name and starting weapon review inside the same screen, then server-acknowledged Link Start. The Face & skin category exposes the real texture and relief choices, not fabricated facial-morph sliders. New authored face masks, eye styles, makeup and genuinely new hairstyles require a later asset pass. No forced account skin changes.


### Current player import limit — 8K (supersedes previous 1024-only notes)

First-entry RPG creator begins with an explicit avatar PNG import step, with OS file picker and drag/drop. Choose a square standard Minecraft UV PNG at **any integer multiple of 64 from 64×64 to 8192×8192 inclusive** (128 supported square sizes). Classic/slim selectable; explicit account or previously imported skin fallback. No resampling or account upload. Original PNG bytes retained; maximum encoded input 272 MiB, decoded RGBA 256 MiB at 8K, device texture size checked before decoding. One active texture plus import candidate; classic/slim switching reuses active image instead of allocating another 8K image. Relief geometry uses exact integer-partition UV boundaries for all dimensions and existing bounded mesh LOD. NPC resource-pack skins remain separately capped at 1024 pixels/8 MiB to protect city performance. An arbitrary GLB/VRM/FBX mesh is not a UV skin and is not supported by this importer. 8K render/reopen acceptance is pending; expect significant memory use, especially with shaders.


Visual review of run 46223000342 confirmed the 8192 PNG import and its real character-studio rendering, using a deliberately plain fixture texture, not finished skin artwork. Creator footer status overlapped the buttons; the repair reserves two independent text rows above the footer. The onboarding test's NPC capture and final save/reopen had not completed; the new exact-identity render check fixes a test tracking ambiguity without relaxing actual geometry requirements.


### Phase 2 appearance priority (2026-11-29)

The owner explicitly asked when actual community Minecraft skin artwork will be used for NPCs. Prioritize a curated real-skin library immediately after the current party-bounty acceptance slice; do not defer it until the end of Phase 2. The existing local resource-pack renderer is already available, with stable UUID override and 32-slot fallback. Next: obtain appropriately licensed or owner-provided local PNG artwork with source/author/license credits, extend stable role/identity assignments without rerolling existing appearances, inspect actual male/female/classic/slim compatibility rather than guess UV layouts, and verify nearby citizens/adventurers/merchants in real screenshots. Avoid live external account/skin requests while playing, preserve fallback when content is absent, bound texture use independently of player 8192 support. No actual curated assets are claimed imported by this roadmap update.


### v0.2.84 — occupation skin slots (candidate)
Local wide-arm PNGs can be installed at assets/sao/textures/npc/roles/<occupation>/00.png through 15.png for resident, innkeeper, merchant, guild_clerk, blacksmith, healer, quest_clerk and adventurer. Exact UUID and existing generic pool assignments take priority to prevent changes to existing packs. Slot selection is stable by UUID. Reload inspects at most 192 candidates; per-image 1024/8 MiB limits remain. Invalid assets fall back. Actual third-party artwork, slim rigs, NPC relief and in-game acceptance are not included yet. Credit and permission records are required before bundling assets.


### v0.2.84 — explicit slim rig candidate
Slim UV textures use assets/sao/textures/npc/slim/ followed by the same UUID, pool or role path. Classic wins within the same priority tier; exact identity wins over generic, and generic over profession. The renderer switches between baked classic and slim geometry for each NPC and restores the previous model after rendering. No inference of model type from transparent pixels. Reload inspection limit 384, per-image bounds unchanged. Compile and alternating classic/slim visual tests remain required.


### Presentation variants
Optional assets use textures/npc/variants/<masculine|feminine>/<occupation>/<00-15>.png, with slim/ immediately after npc/ for narrow-arm UVs. Stable independent UUID bits choose presentation and preferred rig; these are cosmetic only, not identity or gameplay attributes. Existing exact, generic and occupation slots retain priority. A missing preferred rig tries the other rig in the same presentation and slot, then falls back to vanilla. Up to 896 matching entries are inspected at reload; image limits unchanged. No new artwork or runtime acceptance is implied.


### NPC relief and asset acceptance candidate
NPC relief uses a separate 12-entry LRU of bound meshes, one mask cell per vanilla pixel, at most 2048 triangles per part, a 12-block render distance, and a 100ms minimum interval between build attempts. Reload invalidates the cache. Armor-covered parts are suppressed. This does not bound Minecraft's GPU texture manager. Actual artwork must have explicit redistribution permission before bundling; for private local packs, obtain the artwork separately under its applicable terms. Candidate sources to review: Hybred's Medieval Skin Pack (https://www.curseforge.com/minecraft-bedrock/skins/hybreds-medieval-skin-pack) and Medieval Vibes (https://www.curseforge.com/minecraft-bedrock/skins/medieval-vibes; all rights reserved). Neither is bundled. Acceptance requires compilation, alternating classic/slim NPCs, actual alpha relief captures, reload and player isolation, and cache churn measurement. No runtime pass claimed.


NPC catalog now admits at most 128 MiB of aggregate decoded base-level RGBA texture data in deterministic resource order. Assets beyond the cap fall back; this is not a measurement of actual GPU allocation (mipmaps and driver overhead are additional). The branch-specific NPC Skin Library Verification workflow runs check and runGameTestServer. Graphical acceptance and actual licensed art are still outstanding.


### Shared personal appearances — supersedes profession slots
Install classic artwork under textures/npc/shared/0000.png through 2047.png and slim artwork under textures/npc/slim/shared/0000.png through 2047.png. UUID overrides win. Shared selection uses stable UUID slots and sparse wraparound; the first resolved automatic custom asset is recorded in the singleplayer world at sao-avatar/npc-skins.properties, saved every 100 client ticks or on world change. Missing saved assets temporarily use vanilla; restoring the same path restores the appearance. Keep file IDs and rig paths unchanged when expanding packs. This is local presentation persistence, not multiplayer authority; abrupt termination before flush may lose recent assignments. Equipment and occupation do not select skins. Legacy generic slots remain fallback; role slots are retired. No community artwork or client acceptance yet.
