# Minecraft Test Studio v0.4.0 — build-owned dependency lock

The Windows Studio can now download pinned external mods into its cache, verify publisher checksums, and install them in the existing approved MTS- instance together with a reviewed SAO JAR. This is deliberately separate from the current native animation implementation. Do not ship a dependency lock until the Epic Fight adapter disables conflicting native combat/locomotion/camera hooks and the integrated versions are actually tested together.

`docs/mts-animation-dependencies.candidate.json` is a **candidate**, not a packaged runtime requirement. It pins the documented Minecraft 1.21.1 NeoForge releases:
- Epic Fight 21.17.3.1 (Modrinth project vu3NZ5Ma, version 8HHhJt6i)
- GeckoLib 4.8.2 (8BmcQJ2H, RVIo5f6E)
- Mod Menu (NeoForge Edition) 1.0.2 (31TqAmXC, NTKPm1J1)
- Epic Fight Through Your Eyes 1.2.1 (CurseForge project 1695227, file 8945437), requiring NeoForge 21.1.235+ and Mod Menu.

Reference pages:
https://modrinth.com/mod/epic-fight/version/8HHhJt6i
https://modrinth.com/mod/geckolib/version/RVIo5f6E
https://modrinth.com/mod/mod-menu-neoforge-edition/version/NTKPm1J1
https://www.curseforge.com/minecraft/mc-mods/epic-fight-through-your-eyes/files/8945437

## Activation contract

Only an integration-ready SAO build should package `META-INF/sao-mts-dependencies.json` inside its single release JAR (source location `src/main/resources/META-INF/sao-mts-dependencies.json`). Schema 1: exact keys schema (1), minecraft ("1.21.1"), loader ("neoforge"), minimum_neoforge ("21.1.x" with numeric patch), mods (list of pinned provider/project/version triples, with IDs as strings). Include only required and jointly accepted mods; the camera can be deferred independently. Use the actual tested NeoForge minimum (including the SAO mod's own requirement). Studio reads and validates the lock at approval/installation, never guesses dependency versions from a branch name. The supported external projects are allowlisted in Studio. New projects need a corresponding reviewed Studio update.

Modrinth downloads use exact version API metadata and its SHA-512. Required transitive versions must be pinned, not resolved as "latest". For CurseForge, authorized API access can supply file metadata (locally configured MTS_CURSEFORGE_API_KEY, never in the repo or Studio ZIP). Alternatively the integration maintainer may include optional fields sha256, size (bytes), filename_hint and approved_url on that file pin, using an actual publisher-authorized official URL and verified bytes. The URL must be HTTPS on the official Forge CDN; do not guess URLs or circumvent author restrictions. If no URL is allowed, a SHA-256, size and filename_hint allow Studio to verify a copy obtained through Prism without adopting/deleting the unmanaged JAR. Do not invent a digest. Do not add a mandatory camera pin without a practical authorized acquisition route. A lock with a missing required download blocks install/launch, retaining the existing build.

Studio verifies hashes and conflicts before committing updates, records dependency provenance in the test session, and only changes its own managed files. Existing native builds remain usable without the external mods. The default integration selection should use Epic Fight for character animation and combat execution, GeckoLib for suitable custom monsters, and the camera add-on only after actual compatibility and visual tests. Avoid multiple independent damage resolvers.

This documentation change is not the Epic Fight adapter or proof of game compatibility. Studio 0.4.0 has simulated provider and installation tests; real publisher downloads and Windows Prism launch still require local verification.
