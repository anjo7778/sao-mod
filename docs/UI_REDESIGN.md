# Native interface redesign — v0.2.88

The active SAO interfaces share a charcoal/slate surface palette, ivory text,
warm amber focus and primary actions, mint positive states, and red low-health
or unavailable feedback. Native text stays at normal GUI size. Panels gain
space and hierarchy rather than scaling a small fixed menu across the screen.

## Screens and controls

| Interface | Presentation and behavior |
| --- | --- |
| M: main menu | Responsive navigation for Character, Equipment, Tech tree, Professions, Social, World, Controls, Camera and Guide. Compact icon rail retains full tooltips and narration. Real overflow scrolls with wheel, Page Up/Down, Home/End and visible buttons. |
| Character | Actual level, XP, health, available attribute points and seven attributes. Allocation remains server-validated, with pending/acknowledgement feedback. Appearance opens the existing staged creator. |
| Equipment and inventory | Equipped item icons and real item tooltips. Manage inventory opens the real `InventoryMenu`; vanilla owns crafting, moving, splitting, quick-move, equipment and carried stacks. The larger frame counts as inside the container, so clicking its decorative area cannot drop a carried stack. |
| B: Sword tech tree | Readable prerequisite graph, distinct locked/available/learned states, rank pips, mastery/XP/point summary and selected-node requirements. Compact layout retains all five nodes, purchase and Back controls. |
| F8: character creator | Numbered categories, grouped controls, live model stage, styled color and weapon choices, name field, and clear primary/cancel actions. All appearance edits remain drafts until applied. Skin import remains 64–8192 square pixels with Classic/Slim layout selection. |
| Identity | Centered form with name, weapon preference, confirmation status and server acknowledgement. No starter items are granted by opening or previewing this screen. |
| Camera | Grouped settings, native focusable controls, descriptive values and distinct Reset/Cancel/Apply actions. |
| Link Start | Restrained animated connection dial and visible phases; existing timing, skip and reduced-motion behavior remain. |
| HUD, targets and guide | One readable health-card design across Compact/Standard/Classic sizes, quiet live status rows, consistent hotbar and shared target/guide docking. The guide yields space when a small viewport cannot fit it safely. Focused chat hides the custom HUD so both messages and the typing field remain clear. Hide GUI and relevant preferences are honored. |
| Resident conversations | An empty-hand interaction opens a real NPC portrait and the server-authored greeting. Crouch-interact opens level/XP/mastery inspection. Long profiles support scrolling and narration. The panel does not pause the world and closes if the NPC/player is unavailable or too far away. |
| NPC menu projections | Independent fixed compact cards for actual synchronized NPC reviews, with name, role, level, health and review detail. Nearby/line-of-sight/lifetime/count limits remain; overlapping cards prioritize the nearest one. |

Social and World pages state which services are unavailable. They do not create
parties, guilds, friends, messages, player quests, a map or market transactions.
System notifications and vanilla or third-party screens remain under their
existing owners. Epic Fight still owns all weapon attacks and animations; this
change adds no custom attack clips or activated skill wheel.

## State and implementation boundaries

`AincradUi` contains shared drawing and native Button primitives only. The player
menu and inventory read actual profile/item state. Purchases, attributes,
identity and starter grants keep their existing server validation.

`NpcDialogueNetwork` carries only bounded, server-authored presentation data.
It has no client-to-server action or transaction payload. The recipient UUID
and the NPC entity ID plus UUID are checked before opening a screen. A changed
connection/world discards the inbox, and ordinary container screens are never
replaced by a late dialogue reply. Greeting memories/trust and actual forge
transactions keep their previous server behavior. The line bound accommodates
every supported mastery plus summary rows.

## Required acceptance

Compilation, simulation checks, packaged JAR audits and dedicated-server
GameTests are required. Existing native player/NPC combat, onboarding/skin,
mastery purchase/save/reopen and world-travel gates remain required.

The added `scripts/ui-gallery-probe.sh` launches a real pinned Epic Fight client
in a fresh disposable world and captures every active screen at **640×360** and
**320×240** logical GUI dimensions (1280×720 and 640×480 framebuffers). It uses
production menu buttons, creator controls, live entities, the actual player
container and the normal NPC interaction packet. Native widget bounds and
overlap are checked. Carried-stack safety, splitting, quick-move and exact item
conservation are confirmed against the server inventory. Long NPC inspection
exercises more than 32 real mastery rows. HUD bounds, aiming clearance, actual health-color pixels and NPC dialogue
foreground pixels are checked, including low-health, focused-chat and hidden-GUI views. The fixture
identifies artificial XP/inventory/position grants as setup.

Screenshots are captured after real rendered frames and indexed in `frames.tsv`.
Fixture-generated recipe/advancement toasts are cleared before capture so they
cannot cover the controls being reviewed.
The client completes normal Save and Quit and reaches the title screen before
printing its final pass marker. All `UiGallery*.class` files and nested helpers
are excluded from the release JAR; the package audit enforces that exclusion.
The workflow uploads evidence even on failure and publishes the mod only after
all required gates pass. A green structural test does not replace manual image
review of text, contrast, spacing and live character models.
