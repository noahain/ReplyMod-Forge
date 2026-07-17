# ReplyMod: Fabric → Forge Multi-Version Port

**Date:** 2026-07-17  
**Status:** Approved design (vibe-test fixes applied)  
**Source:** Fabric ReplyMod at git branch `1.19` (Minecraft 1.21.10; historical branch name — not MC 1.19)  
**Goal:** Port the same client-only `/r` and `/reply` behavior to Forge across API-epoch branches covering 1.20 through 1.21.11 and 26.1 / 26.1.1.

## 1. Context

ReplyMod is a small client mod:

- Registers client commands `/r` and `/reply` with a message argument.
- Tracks `lastMessenger` when the player receives a whisper (player chat type + system “whisper” lines).
- Sends `msg <lastMessenger> <message>` via the client connection.

Current stack on the Fabric source branch: Fabric Loom, Fabric API client commands, Mixin into `ChatListener`.

This is **not** a NeoForge project today. The port source is **Fabric → Forge**.

### 1.1 Git base ref (authoritative)

There is **no `main` branch** in this repo today. `origin/HEAD` points at `1.19`, which holds the Fabric 1.21.10 codebase and this design doc.

**Before any `forge-*` work:**

1. Create `main` from the approved Fabric tip on `1.19` (the commit that includes this design, or a later Fabric-only tip if more Fabric work lands first).
2. Treat `main` as the Fabric source of truth thereafter.
3. All docs and scripts that previously said “Fabric on `main`” mean that branch after step 1.

If creating `main` is deferred, every `forge-*` branch **must** be cut from the explicit Fabric ref `1.19` (or a pinned SHA), never from a fictional `main`. Prefer creating `main` so later docs stay simple.

## 2. Goals and non-goals

### Goals

- Leave Fabric on the Fabric base branch (`main` after §1.1) unchanged except an optional README pointer to Forge branches.
- Provide Forge builds on separate git branches, one per API epoch.
- Preserve feature parity with Fabric for `/r`, `/reply`, and last-messenger tracking (player + system whisper paths), **except** empty-`lastMessenger` handling (see §5.4 — intentional product delta).
- Client-only mod; no server dependency.

### Non-goals

- NeoForge ports (unless a future decision revisits this). Do **not** silently switch to NeoForge if a Forge MDK is missing — stop and report.
- Architectury / multi-loader single codebase.
- New features beyond current Fabric behavior (other than §5.4 empty-messenger guard).
- GitHub Actions multi-version CI in the first pass.
- One branch per Minecraft patch (too many; use epochs).

## 3. Branch strategy

| Branch | Primary target | Intended `mods.toml` range | Notes |
|--------|----------------|----------------------------|--------|
| `forge-1.20.1` | 1.20.1 | 1.20–1.20.1 | Java 17 era |
| `forge-1.20.4` | 1.20.4 | 1.20.2–1.20.4 | Mid-1.20 chat/network shifts |
| `forge-1.20.6` | 1.20.6 | 1.20.5–1.20.6 | 1.20.5+ era; still relevant for client chat APIs |
| `forge-1.21.1` | 1.21.1 | 1.21–1.21.1 | Java 21 |
| `forge-1.21.4` | 1.21.4 | 1.21.2–1.21.4 | Mid-1.21 |
| `forge-1.21.10` | 1.21.10 | 1.21.5–1.21.11 | Closest to current Fabric code; **template branch first**. If Forge has no 1.21.10 build at implement time, pin the nearest available 1.21.5–1.21.11 Forge and keep the branch name. |
| `forge-26.1` | 26.1.1 | 26.1–26.1.1 | New version schema; pin concrete Forge MDK at implement time |

Epoch boundaries exist because chat command APIs, `ChatListener` signatures, Java version, and loader metadata change across these cuts—not because every patch needs its own branch.

Exact Forge loader versions are **pinned at implementation time** from official Forge MDK / files.minecraftforge.net for each primary MC version. Do not hardcode loader versions in this spec.

### 3.1 Epoch collapse / split rule

- If two adjacent epochs compile and pass §8 against one MDK/mixin set, they **may** be merged with a widened `mods.toml` range (fewer branches is fine).
- If a primary range fails mid-span, **split** the epoch.
- Goal is correct compatible ranges, not a fixed count of seven.

## 4. Approach

**Epoch branches, copy-and-adapt** (approved):

1. Establish Fabric base ref per §1.1.
2. Create `forge-1.21.10` from that Fabric base; fully port to Forge (template).
3. For each remaining epoch, create `forge-<epoch>` from **`forge-1.21.10`** (not from Fabric), swap MDK/MC range, and fix compile/mixin diffs.
4. Accept small duplication across branches. Shared multi-module abstraction is overkill for ~100 lines of logic.

Rejected alternatives:

- Shared common module + adapters — more Gradle complexity than the code size justifies.
- Architectury multi-loader — large restructure; user wants Forge branches, not multi-loader.
- Creating every `forge-*` from Fabric and re-doing the full Loom→MDK swap seven times — more work, no benefit once the template exists.

## 5. Per-branch architecture

Each branch is a **standalone Forge project** (single module).

### 5.1 Build

- ForgeGradle plugin and MDK layout appropriate to the epoch.
- Official Mojang mappings (consistent with current Fabric use of official mappings).
- Client-only configuration: set `clientSideOnly=true` in `mods.toml` when that field is supported; always scope client handlers with `Dist.CLIENT` / equivalent. Document the exact mechanism used on the template branch; later epochs copy or adapt.
- No `fabric-loader` or `fabric-api` dependencies.

### 5.2 Code

| Piece | Role |
|-------|------|
| `ReplyMod` | `@Mod` entrypoint; on client, register `/r` and `/reply` |
| Command handler | Read message argument; apply §5.4 empty check; if set, send whisper via client **command** API |
| `ChatListenerMixin` | Inject at HEAD of player-chat and system-message handlers; update `lastMessenger` with the same logic as Fabric |
| `lastMessenger` | Static `String` (null or empty when unknown) |

Package remains `io.github.maheevil.replymod` unless an epoch MDK forces a different convention (prefer keep).

**Message argument policy:**

- One required argument that consumes the rest of the line as the message body (same intent as Fabric).
- **Prefer** `MessageArgument.message()` (Fabric parity) when it compiles and works on that epoch’s **client** command dispatcher/source.
- **Fallback:** `StringArgumentType.greedyString("message")`.
- Do not require player-name suggestions for `/r` (Fabric does not).
- Record which option was used in the branch commit message (one line).

**Client send policy:**

- Prefer `Minecraft.getInstance().player.connection.sendCommand("msg " + lastMessenger + " " + message)` or the epoch-equivalent **command** send.
- Never send the whisper as raw public chat.

**Mixin port rules:**

- Port logic faithfully, including English system-string heuristics (`whisper` / `whispers`) — known Fabric limitation, accepted for v1.
- Replace Fabric `assert` calls with null-safe guards so production clients never depend on `-ea`.
- Do not carry `System.out.println` debug from the Fabric mixin.
- If player-chat private detection cannot be expressed with epoch APIs, **stop and record a design exception** rather than inventing a new heuristic without approval.

### 5.3 Resources

- `META-INF/mods.toml` (Forge) with mod id `replymod`, MPL-2.0, client-only, Minecraft version range for the epoch.
- Authors/contact: carry over Fabric metadata where fields exist (`Adelina`, GitHub homepage/sources).
- Mixin config: client mixin `ChatListenerMixin`.
- **Template mixin wiring checklist** (document on `forge-1.21.10`, copy later):
  1. `src/main/resources/replymod.mixins.json` with client mixin entry.
  2. Jar manifest `MixinConfigs` (and/or MDK-required equivalent).
  3. Run config: `--mixin.config=replymod.mixins.json` (or MDK default that loads the same file).
  4. Annotation processor for Mixin if required by that MDK generation.
  5. Proof mixins load: empty→whisper→`lastMessenger` path in §8, not compile-only.
- Keep `assets/replymod/icon.png`, lang files, LICENSE.
- Remove `fabric.mod.json` on Forge branches.
- Version: `mod_version = 1.4+<primaryMc>-forge` (example `1.4+1.21.10-forge`). Jar base name may remain `reply-mod` for continuity with Fabric artifacts; mod id stays `replymod`.

### 5.4 Behavioral rules (parity + intentional delta)

- Commands: `/r <message>` and `/reply <message>`.
- On success: client sends a whisper **command** to `lastMessenger`.
- **Empty `lastMessenger` (intentional delta from Fabric):** If `lastMessenger` is null or blank, display client-only error text **`No one to reply to`** (hardcoded English acceptable for v1), do **not** call send/command, return Brigadier result `0`. Same on every Forge branch. Current Fabric does not guard and can send a broken `msg` command — Forge ports fix that.
- Player-chat path: when bound chat type indicates a private message involving sender/target, set `lastMessenger` as in current mixin (with null-safe guards).
- System-message path: parse strings containing `whisper` / `whispers` as in current mixin.
- Bare `/r` without args: Brigadier rejects (same as Fabric; no extra handling).

## 6. Port workflow

### 6.1 Template (`forge-1.21.10`)

1. Ensure Fabric base ref per §1.1 (`main` from `1.19` tip preferred).
2. `git checkout <fabric-base> && git checkout -b forge-1.21.10`.
3. Replace Gradle files / wrapper with Forge MDK for primary 1.21.10 (or nearest in 1.21.5–1.21.11).
4. Replace entrypoint: Fabric `ClientModInitializer` → Forge `@Mod` + `RegisterClientCommandsEvent` (or epoch equivalent) on the Forge event bus, `Dist.CLIENT`.
5. Port mixin; set `compatibilityLevel` for Java 21; apply §5.2 mixin rules.
6. Write `mods.toml` and complete §5.3 mixin wiring checklist.
7. Set version `1.4+1.21.10-forge` (adjust MC segment if primary pin differs).
8. Run §8 verification fully; document mixin wiring and argument type used in the commit message.

### 6.2 Later epochs (from template)

1. `git checkout forge-1.21.10 && git checkout -b forge-<epoch>`.
2. Swap MDK / `minecraft_version` / `forge_version` / `mods.toml` range for that epoch’s primary.
3. Fix compile errors, command registration API diffs, mixin signature diffs, Java toolchain (17 vs 21).
4. Re-run §8; note argument type if fallback changed.
5. Version `1.4+<primaryMc>-forge`.

## 7. Delivery order

1. **`forge-1.21.10`** — template; closest to current Fabric 1.21.10 sources.
2. `forge-1.21.4`, then `forge-1.21.1`.
3. `forge-1.20.6`, `forge-1.20.4`, `forge-1.20.1`.
4. **`forge-26.1`** last — newest versioning / MDK least stable.

## 8. Verification

Per branch, all of the following:

1. **`./gradlew build` succeeds.**
2. **Client commands load:** In `runClient`, `/r` and `/reply` appear in **client** command completion (not server-only).
3. **Empty path:** With never-set / cleared `lastMessenger`, `/r test` shows `No one to reply to` and does **not** send `msg`.
4. **Player whisper path:** With two clients (or client + second player on a local server), A whispers B → on B, `/r hi` sends `msg <A> hi` (confirm via server log or recipient chat).
5. **System path:** If the epoch still emits plain system lines matching Fabric’s `whisper` / `whispers` parse shapes, confirm `lastMessenger` updates. If the epoch no longer emits those forms, document **“system path N/A / untestable on this epoch”** in the branch notes — do not claim a false pass.
6. **`/reply`** behaves identically to `/r`.
7. **Client distribution:** No dedicated server jar requirement for the mod to load on the client.

Compile-only is **not** done.

## 9. Documentation on Fabric base

Optional small README addition on the Fabric base branch only:

- State that official Fabric build is on `main` (after §1.1) / current Fabric tip.
- List `forge-*` branches and their primary Minecraft targets.

No CHANGELOG rewrite required beyond normal release notes when publishing jars.

## 10. Risks

| Risk | Mitigation |
|------|------------|
| Client command API differs across Forge versions | Use epoch-specific registration; verify against that MDK’s docs at implement time |
| `ChatListener` / chat type APIs change | Adjust mixin targets per epoch; re-run §8; if private detection is impossible, stop and record exception |
| 26.1.x Forge MDK incomplete or renamed | Pin whatever official Forge artifact exists; if Forge is unavailable for 26.1, stop and report (do not silently switch to NeoForge) |
| Mixin not enabled on Forge | Complete §5.3 checklist; prove via §8 whisper path, not compile-only |
| Empty `lastMessenger` | Client message `No one to reply to`; no send; return `0`; no NPE |
| Community docs push NeoForge for 1.21+ | Prefer files.minecraftforge.net / official Forge MDK only |
| System whisper lines rare on modern servers | Document N/A per §8 item 5 |

## 11. Success criteria

- Fabric base ref established per §1.1.
- Seven `forge-*` branches exist as listed in §3, unless fewer remain after legitimate §3.1 merges (then document the merge).
- Each implements the behavioral rules in §5.4 for that MC range.
- Each builds successfully against its pinned Forge version and passes applicable §8 checks.
- Fabric base remains the Fabric project (aside from optional README pointer).

## 12. Implementation next step

Produce an implementation plan (writing-plans) that:

1. Creates `main` from current Fabric tip if missing.
2. Implements `forge-1.21.10` as the full template (pin concrete Forge MDK coords at plan/execute time).
3. Clones the pattern across remaining epochs from the template.

Do not invent NeoForge. Do not start coding until the plan pins the template MDK version.
