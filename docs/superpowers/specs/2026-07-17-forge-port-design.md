# ReplyMod: Fabric → Forge Multi-Version Port

**Date:** 2026-07-17  
**Status:** Approved design  
**Source:** Fabric ReplyMod on `main` (Minecraft 1.21.10)  
**Goal:** Port the same client-only `/r` and `/reply` behavior to Forge across API-epoch branches covering 1.20 through 1.21.11 and 26.1 / 26.1.1.

## 1. Context

ReplyMod is a small client mod:

- Registers client commands `/r` and `/reply` with a message argument.
- Tracks `lastMessenger` when the player receives a whisper (player chat type + system “whisper” lines).
- Sends `msg <lastMessenger> <message>` via the client connection.

Current stack on `main`: Fabric Loom, Fabric API client commands, Mixin into `ChatListener`.

This is **not** a NeoForge project today. The port source is **Fabric → Forge**.

## 2. Goals and non-goals

### Goals

- Leave Fabric on `main` unchanged except an optional README pointer to Forge branches.
- Provide Forge builds on separate git branches, one per API epoch.
- Preserve feature parity: `/r`, `/reply`, last-messenger tracking (player + system whisper paths).
- Client-only mod; no server dependency.

### Non-goals

- NeoForge ports (unless a future decision revisits this).
- Architectury / multi-loader single codebase.
- New features beyond current Fabric behavior.
- GitHub Actions multi-version CI in the first pass.
- One branch per Minecraft patch (too many; use epochs).

## 3. Branch strategy

| Branch | Primary target | Intended `mods.toml` range | Notes |
|--------|----------------|----------------------------|--------|
| `forge-1.20.1` | 1.20.1 | 1.20–1.20.1 | Java 17 era |
| `forge-1.20.4` | 1.20.4 | 1.20.2–1.20.4 | Mid-1.20 chat/network shifts |
| `forge-1.20.6` | 1.20.6 | 1.20.5–1.20.6 | 1.20.5+ item/data component era; still relevant for client chat APIs |
| `forge-1.21.1` | 1.21.1 | 1.21–1.21.1 | Java 21 |
| `forge-1.21.4` | 1.21.4 | 1.21.2–1.21.4 | Mid-1.21 |
| `forge-1.21.10` | 1.21.10 | 1.21.5–1.21.11 | Closest to current Fabric code; **template branch first**. If Forge has no 1.21.10 build at implement time, pin the nearest available 1.21.5–1.21.11 Forge and keep the branch name. |
| `forge-26.1` | 26.1.1 | 26.1–26.1.1 | New version schema; pin concrete Forge MDK at implement time |

Epoch boundaries exist because chat command APIs, `ChatListener` signatures, Java version, and loader metadata change across these cuts—not because every patch needs its own branch.

Exact Forge loader versions are **pinned at implementation time** from official Forge MDK / files.minecraftforge.net for each primary MC version. Do not hardcode loader versions in this spec.

## 4. Approach

**Epoch branches, copy-and-adapt** (approved):

1. Create each `forge-*` branch from `main`.
2. Replace Fabric Loom / Fabric API scaffolding with the ForgeGradle MDK for that epoch’s primary Minecraft version.
3. Port the two Java types and resources; fix compile/mixin breakage per epoch.
4. Accept small duplication across branches. Shared multi-module abstraction is overkill for ~100 lines of logic.

Rejected alternatives:

- Shared common module + adapters — more Gradle complexity than the code size justifies.
- Architectury multi-loader — large restructure; user wants Forge branches, not multi-loader.

## 5. Per-branch architecture

Each branch is a **standalone Forge project** (single module).

### 5.1 Build

- ForgeGradle plugin and MDK layout appropriate to the epoch.
- Official Mojang mappings (consistent with current Fabric use of official mappings).
- Client-only configuration (`clientSideOnly` / dist markers as supported by that Forge generation).
- No `fabric-loader` or `fabric-api` dependencies.

### 5.2 Code

| Piece | Role |
|-------|------|
| `ReplyMod` | `@Mod` entrypoint; on client, register `/r` and `/reply` |
| Command handler | Read message argument; if `lastMessenger` is set, send `msg <name> <message>` (or epoch-equivalent client command send) |
| `ChatListenerMixin` | Inject at HEAD of player-chat and system-message handlers; update `lastMessenger` with the same logic as Fabric |
| `lastMessenger` | Static `String` (nullable/empty when unknown) |

Package remains `io.github.maheevil.replymod` unless an epoch MDK forces a different convention (prefer keep).

### 5.3 Resources

- `META-INF/mods.toml` (Forge) with mod id `replymod`, MPL-2.0, client-only, Minecraft version range for the epoch.
- Mixin config: client mixin `ChatListenerMixin`; wire via Forge’s mixin integration for that epoch.
- Keep `assets/replymod/icon.png`, lang files, LICENSE.
- Remove `fabric.mod.json` on Forge branches.

### 5.4 Behavioral parity rules

- Commands: `/r <message>` and `/reply <message>`.
- On success: client sends a whisper command to `lastMessenger`.
- If `lastMessenger` is null/empty: show a client-only chat error (e.g. “No one to reply to”) and return without sending a command. Same behavior on every Forge branch.
- Player-chat path: when bound chat type indicates a private message involving sender/target, set `lastMessenger` as in current mixin.
- System-message path: parse strings containing `whisper` / `whispers` as in current mixin.
- Debug `System.out.println` in the current mixin should **not** be carried into Forge ports.

## 6. Port workflow (each epoch)

1. `git checkout main && git checkout -b forge-<epoch>`.
2. Replace Gradle files / wrapper config with Forge MDK for primary MC version.
3. Replace entrypoint: Fabric `ClientModInitializer` → Forge `@Mod` + client command registration event for that API generation.
4. Port mixin; adjust method names/signatures and `compatibilityLevel` (Java 17 vs 21) as required.
5. Write `mods.toml` and mixin wiring.
6. `./gradlew build` then `./gradlew runClient` smoke test.
7. Tag or version string: `1.4+<mc>-forge` (or bump if feature changes later).

## 7. Delivery order

1. **`forge-1.21.10`** — template; closest to current Fabric 1.21.10 sources.
2. `forge-1.21.4`, then `forge-1.21.1`.
3. `forge-1.20.6`, `forge-1.20.4`, `forge-1.20.1`.
4. **`forge-26.1`** last — newest versioning / MDK least stable.

After the template is solid, later epochs are “MDK swap + fix compile/mixin diffs,” not redesigns.

## 8. Verification

Per branch:

- `./gradlew build` succeeds.
- In `runClient` (or a multiplayer client against a local server): receive a whisper → `/r test` issues `msg <player> test`.
- `/reply` behaves identically.
- System-message whisper path still updates `lastMessenger` when that message form appears.
- No dedicated server jar requirement for the mod to load on the client.

## 9. Documentation on `main`

Optional small README addition only:

- State that official Fabric build is on `main`.
- List `forge-*` branches and their primary Minecraft targets.

No CHANGELOG rewrite required beyond normal release notes when publishing jars.

## 10. Risks

| Risk | Mitigation |
|------|------------|
| Client command API differs across Forge versions | Use epoch-specific registration; verify against that MDK’s docs at implement time |
| `ChatListener` / chat type APIs change | Adjust mixin targets per epoch; re-run smoke test |
| 26.1.x Forge MDK incomplete or renamed | Pin whatever official Forge artifact exists; if Forge is unavailable for 26.1, stop and report (do not silently switch to NeoForge without approval) |
| Mixin not enabled on Forge | Follow epoch MDK mixin setup (`mods.toml` mixin config / annotation processor) |
| Empty `lastMessenger` | Explicit no-op or client message; no NPE |

## 11. Success criteria

- Seven `forge-*` branches exist as listed in §3.
- Each implements feature parity with Fabric ReplyMod for that MC range.
- Each builds successfully against its pinned Forge version.
- `main` remains the Fabric project (aside from optional README pointer).

## 12. Implementation next step

After user approval of this written spec, produce an implementation plan (writing-plans) starting with the `forge-1.21.10` template branch, then clone the pattern across remaining epochs.
