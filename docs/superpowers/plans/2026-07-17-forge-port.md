# ReplyMod Fabric → Forge Multi-Version Port Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Forge client builds of ReplyMod on epoch branches (`forge-1.21.10` first as template, then remaining epochs) with feature parity to Fabric plus the empty-`lastMessenger` guard.

**Architecture:** Fabric stays on git base `main` (created from current `1.19` tip). Each `forge-*` branch is a standalone ForgeGradle project. Template is fully ported from Fabric; later epochs branch from the template and only retarget MDK/MC + fix API diffs. No NeoForge unless the user explicitly approves after a halt.

**Tech Stack:** Minecraft Forge (not NeoForge), ForgeGradle 7.x, official Mojang mappings, Sponge Mixin, Brigadier client commands (`RegisterClientCommandsEvent`), Java 21 for 1.21+/26.x and Java 17 for 1.20.x epochs.

**Spec:** `docs/superpowers/specs/2026-07-17-forge-port-design.md`

---

## File map (template branch `forge-1.21.10`)

| Path | Responsibility |
|------|----------------|
| `build.gradle` | ForgeGradle plugin, Minecraft/Forge deps, mixin AP, jar manifest `MixinConfigs`, run configs |
| `settings.gradle` | Root project name / plugin management for Forge |
| `gradle.properties` | `minecraft_version`, `forge_version`, `mod_id`, `mod_version`, JVM args |
| `src/main/java/io/github/maheevil/replymod/ReplyMod.java` | `@Mod` entry; holds `lastMessenger`; registers client commands |
| `src/main/java/io/github/maheevil/replymod/mixin/ChatListenerMixin.java` | Client mixin: update `lastMessenger` from player + system chat |
| `src/main/resources/META-INF/mods.toml` | Mod metadata, `clientSideOnly`, deps, MC range |
| `src/main/resources/replymod.mixins.json` | Client mixin list |
| `src/main/resources/assets/replymod/**` | Icon + lang (keep from Fabric) |
| `LICENSE` | MPL-2.0 (keep) |
| Delete on Forge branches | `fabric.mod.json`, Fabric Loom-only config |

Later epoch branches: same layout; only versions, Java toolchain, and small API diffs change.

---

### Task 1: Establish Fabric base branch `main`

**Files:**
- Git only (no source edits required)

- [ ] **Step 1: Confirm current branch and clean tree**

```powershell
git status
git branch -vv
git log --oneline -5
```

Expected: on `1.19` (or similar Fabric tip), working tree clean or only intentional uncommitted work stashed.

- [ ] **Step 2: Create `main` from Fabric tip if missing**

```powershell
git branch --list main
# If empty:
git branch main
git checkout main
git log --oneline -3
```

Expected: `main` points at the same commit as the Fabric tip that includes the design spec (or later Fabric-only tip).

- [ ] **Step 3: Commit nothing if no file changes; document ref**

If `main` was created with no file changes, no commit is needed. Record the Fabric base SHA for the plan log:

```powershell
git rev-parse main
```

- [ ] **Step 4: Optional README pointer (only if user wants it in this pass)**

If adding README now, keep it one short section: Fabric on `main`, Forge on `forge-*`. Otherwise skip until after template ships.

---

### Task 2: Pin Forge MDK for template (1.21.10 range)

**Files:**
- Reference only: https://files.minecraftforge.net/net/minecraftforge/forge/
- Write pins into `gradle.properties` in Task 3

- [ ] **Step 1: Look up Forge builds for MC 1.21.10 (or nearest 1.21.5–1.21.11)**

Open files.minecraftforge.net (or Maven):

- Prefer exact `1.21.10-<forge_version>` if listed.
- Else pick nearest MC in **1.21.5–1.21.11** that has a recommended Forge build.
- Download or note MDK zip coordinates, e.g.  
  `https://maven.minecraftforge.net/net/minecraftforge/forge/<mc>-<forge>/forge-<mc>-<forge>-mdk.zip`

- [ ] **Step 2: Record pins (fill at execute time — do not invent)**

Write these into the implementation notes / commit message when Task 3 lands:

```
TEMPLATE_MC=<e.g. 1.21.10>
TEMPLATE_FORGE=<e.g. 60.0.x>
TEMPLATE_MDK_URL=<full mdk zip url>
JAVA_TOOLCHAIN=21
```

If **no** Forge exists in 1.21.5–1.21.11: **HALT** and report to user. Do not switch to NeoForge.

- [ ] **Step 3: Extract MDK to a temp folder for copy reference**

```powershell
# Example after download
Expand-Archive -Path "$env:TEMP\forge-mdk.zip" -DestinationPath "$env:TEMP\forge-mdk" -Force
Get-ChildItem "$env:TEMP\forge-mdk"
```

Expected: MDK `build.gradle`, `gradle.properties`, `settings.gradle`, wrapper, sample `mods.toml`.

---

### Task 3: Create `forge-1.21.10` and replace build scaffolding

**Files:**
- Create/overwrite: `build.gradle`, `settings.gradle`, `gradle.properties`, gradle wrapper files from MDK as needed
- Delete: Fabric-only plugin bits in existing Gradle files

- [ ] **Step 1: Branch from Fabric base**

```powershell
git checkout main
git checkout -b forge-1.21.10
```

- [ ] **Step 2: Replace Gradle project with Forge MDK layout**

Copy MDK Gradle files into the repo root, then set project identity:

`gradle.properties` (values = pins from Task 2):

```properties
org.gradle.jvmargs=-Xmx3G
org.gradle.daemon=false

minecraft_version=TEMPLATE_MC
forge_version=TEMPLATE_FORGE
mapping_channel=official
mapping_version=TEMPLATE_MC

mod_id=replymod
mod_name=ReplyMod
mod_license=MPL-2.0
mod_version=1.4+TEMPLATE_MC-forge
mod_group_id=io.github.maheevil
mod_authors=Adelina
mod_description=Adds a Reply Command that sends message to the last person who messaged you
archives_base_name=reply-mod
```

`build.gradle` must include at minimum (adapt to MDK’s exact FG7 syntax from the extracted MDK — prefer MDK file as source of truth, then add):

1. `net.minecraftforge.gradle` plugin  
2. `minecraft { mappings channel: 'official', version: minecraft_version }`  
3. `implementation` Forge dependency for `${minecraft_version}-${forge_version}`  
4. Java toolchain 21  
5. Mixin annotation processor if MDK/examples require it  
6. Jar manifest attribute: `MixinConfigs` = `replymod.mixins.json`  
7. Client run config with mixin arg if required: `--mixin.config=replymod.mixins.json`

Remove Fabric Loom plugin and `fabric-api` / `fabric-loader` dependencies entirely.

- [ ] **Step 3: `settings.gradle` plugin management for Forge**

Use MDK `settings.gradle` (Forge maven + gradlePluginPortal). Root project name may be `replymod` or `ReplyMod`.

- [ ] **Step 4: Verify Gradle resolves (no full game run yet)**

```powershell
.\gradlew.bat --version
.\gradlew.bat tasks --all
```

Expected: Gradle runs; Forge tasks such as `runClient` / `build` appear. Dependency download may take several minutes.

- [ ] **Step 5: Commit scaffolding**

```powershell
git add build.gradle settings.gradle gradle.properties gradlew gradlew.bat gradle
git add -u
git status
git commit -m "build(forge): scaffold ForgeGradle for 1.21.10 template"
```

---

### Task 4: Forge mod metadata and resources

**Files:**
- Create: `src/main/resources/META-INF/mods.toml`
- Keep: `src/main/resources/replymod.mixins.json` (edit), `assets/replymod/**`, `LICENSE`
- Delete: `src/main/resources/fabric.mod.json`

- [ ] **Step 1: Write `mods.toml`**

```toml
modLoader="javafml"
loaderVersion="[52,)"
license="MPL-2.0"
clientSideOnly=true

[[mods]]
modId="replymod"
version="${file.jarVersion}"
displayName="ReplyMod"
authors="Adelina"
description='''Adds a Reply Command that sends message to the last person who messaged you'''
displayURL="https://github.com/AdelinaM17n/ReplyMod"
logoFile="assets/replymod/icon.png"
displayTest="IGNORE_ALL_VERSION"

[[dependencies.replymod]]
modId="forge"
mandatory=true
versionRange="[52,)"
ordering="NONE"
side="CLIENT"

[[dependencies.replymod]]
modId="minecraft"
mandatory=true
versionRange="[1.21.5,1.22)"
ordering="NONE"
side="CLIENT"
```

Adjust `loaderVersion` / Forge `versionRange` / MC `versionRange` to match the **pinned** template Forge generation from Task 2 (1.21.5–1.21.11 intent). If MDK uses a different property expansion for version, follow MDK (`${mod_version}` etc.).

- [ ] **Step 2: Update mixin JSON for Java 21**

`src/main/resources/replymod.mixins.json`:

```json
{
  "required": true,
  "minVersion": "0.8",
  "package": "io.github.maheevil.replymod.mixin",
  "compatibilityLevel": "JAVA_21",
  "mixins": [],
  "client": [
    "ChatListenerMixin"
  ],
  "injectors": {
    "defaultRequire": 1
  }
}
```

- [ ] **Step 3: Delete Fabric metadata**

```powershell
Remove-Item -LiteralPath "src\main\resources\fabric.mod.json"
```

- [ ] **Step 4: Commit resources**

```powershell
git add src/main/resources
git commit -m "build(forge): add mods.toml and mixin config for template"
```

---

### Task 5: Port `ReplyMod` entrypoint and client commands

**Files:**
- Modify: `src/main/java/io/github/maheevil/replymod/ReplyMod.java`

- [ ] **Step 1: Replace Fabric entry with Forge `@Mod` + client commands**

Use this structure (adjust imports if the pinned Forge generation renames packages — fix compile errors only as needed):

```java
package io.github.maheevil.replymod;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod(ReplyMod.MOD_ID)
@Mod.EventBusSubscriber(modid = ReplyMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class ReplyMod {
    public static final String MOD_ID = "replymod";
    public static String lastMessenger;

    public ReplyMod() {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        var dispatcher = event.getDispatcher();

        dispatcher.register(
                Commands.literal("r")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ReplyMod::commandLogic))
        );
        dispatcher.register(
                Commands.literal("reply")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ReplyMod::commandLogic))
        );
    }

    private static int commandLogic(CommandContext<CommandSourceStack> context) {
        if (lastMessenger == null || lastMessenger.isBlank()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("No one to reply to"), false);
            }
            return 0;
        }

        String message = StringArgumentType.getString(context, "message");
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }

        mc.player.connection.sendCommand("msg " + lastMessenger + " " + message);
        return 1;
    }
}
```

**Argument type policy (spec §5.2):** Prefer `MessageArgument.message()` if it compiles against this epoch’s **client** command source. If it does not, keep `StringArgumentType.greedyString` as above and note `arg=greedyString` in the commit message.

- [ ] **Step 2: Compile Java sources**

```powershell
.\gradlew.bat compileJava
```

Expected: SUCCESS, or only errors in the mixin file (next task). Fix `ReplyMod` compile errors before proceeding.

- [ ] **Step 3: Commit entrypoint**

```powershell
git add src/main/java/io/github/maheevil/replymod/ReplyMod.java
git commit -m "feat(forge): client /r and /reply with empty lastMessenger guard"
```

---

### Task 6: Port `ChatListenerMixin` (null-safe, no debug print)

**Files:**
- Modify: `src/main/java/io/github/maheevil/replymod/mixin/ChatListenerMixin.java`

- [ ] **Step 1: Port mixin logic from Fabric with guards**

Start from Fabric behavior; remove `System.out.println`; replace `assert` with safe checks:

```java
package io.github.maheevil.replymod.mixin;

import com.mojang.authlib.GameProfile;
import io.github.maheevil.replymod.ReplyMod;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ChatTypeDecoration;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatListener.class)
public class ChatListenerMixin {
    @Inject(method = "handlePlayerChatMessage", at = @At("HEAD"))
    private void replymod$handlePlayerChatMessage(
            PlayerChatMessage chatMessage,
            GameProfile gameProfile,
            ChatType.Bound boundChatType,
            CallbackInfo ci
    ) {
        ChatTypeDecoration chat = boundChatType.chatType().value().chat();
        if (chat.parameters().isEmpty()) {
            return;
        }
        String name = chat.parameters().getFirst().getSerializedName();

        if (!chat.style().isEmpty()) {
            if (name.equalsIgnoreCase("sender")) {
                ReplyMod.lastMessenger = gameProfile.name();
            } else if (boundChatType.targetName().isPresent()) {
                ReplyMod.lastMessenger = boundChatType.targetName().get().getString();
            }
        }
    }

    @Inject(method = "handleSystemMessage", at = @At("HEAD"))
    private void replymod$handleSystemMessage(Component message, boolean isOverlay, CallbackInfo ci) {
        String string = message.getString();
        if (!string.contains("whisper")) {
            return;
        }
        String[] messageParts = string.split(" ");
        if (messageParts.length < 4) {
            return;
        }
        if (messageParts[1].equalsIgnoreCase("whisper")) {
            ReplyMod.lastMessenger = messageParts[3].replace(":", "");
        } else if (messageParts[1].equalsIgnoreCase("whispers")) {
            ReplyMod.lastMessenger = messageParts[0];
        }
    }
}
```

If method signatures differ on the pinned MC version, fix **only** the method name/descriptor to match decompiled `ChatListener` from the Forge run / sources jar. Do not invent a new whisper heuristic without approval.

- [ ] **Step 2: Compile again**

```powershell
.\gradlew.bat compileJava
```

Expected: SUCCESS.

- [ ] **Step 3: Commit mixin**

```powershell
git add src/main/java/io/github/maheevil/replymod/mixin/ChatListenerMixin.java
git commit -m "feat(forge): port ChatListenerMixin with null-safe whisper tracking"
```

---

### Task 7: Full build and smoke verification (template)

**Files:**
- None required if build passes; fix only failures found

- [ ] **Step 1: Full build**

```powershell
.\gradlew.bat build
```

Expected: `BUILD SUCCESSFUL`; jar under `build/libs/reply-mod-*.jar` (or MDK archive name).

- [ ] **Step 2: Launch client**

```powershell
.\gradlew.bat runClient
```

Expected: game loads with ReplyMod; no mixin apply errors in log (`replymod.mixins.json` loaded).

- [ ] **Step 3: Empty-path check**

In-game (singleplayer fine): run `/r test` without having received a whisper.

Expected: chat shows `No one to reply to`; no `msg` command sent.

- [ ] **Step 4: Player whisper path**

Requires two players (LAN/local server + second client, or two accounts):

1. Player A: `/msg <B> hello`  
2. Player B: `/r hi`  
3. Confirm A receives whisper `hi` (or server log shows `msg <A> hi` from B).

Expected: works for both `/r` and `/reply`.

- [ ] **Step 5: System path**

If this MC/server still emits plain system lines with `whisper`/`whispers` in the Fabric shapes, confirm `lastMessenger` updates. Else note in commit: `system path N/A on template`.

- [ ] **Step 6: Commit verification notes if any doc/fixups**

```powershell
git status
# if fixes:
git add -u
git commit -m "fix(forge): template smoke-test fixes"
```

Template branch is **done** only when Steps 1–4 pass (Step 5 documented).

---

### Task 8: Epoch `forge-1.21.4`

**Files:** same layout as template; change versions + API fixes only

- [ ] **Step 1: Branch from template**

```powershell
git checkout forge-1.21.10
git checkout -b forge-1.21.4
```

- [ ] **Step 2: Pin Forge for 1.21.4**

From files.minecraftforge.net, set:

```properties
minecraft_version=1.21.4
forge_version=<pinned>
mapping_version=1.21.4
mod_version=1.4+1.21.4-forge
```

Update `mods.toml` MC range to `[1.21.2,1.21.5)`.

- [ ] **Step 3: Build and fix compile/mixin signature errors only**

```powershell
.\gradlew.bat build
```

- [ ] **Step 4: Run applicable §8 checks** (empty path + build minimum; player whisper if environment available)

- [ ] **Step 5: Commit**

```powershell
git commit -am "build(forge): retarget epoch 1.21.4"
```

---

### Task 9: Epoch `forge-1.21.1`

Same procedure as Task 8:

- Branch from `forge-1.21.10` (or from `forge-1.21.4` if closer — prefer **template** per spec unless merge is cleaner)
- Pin MC `1.21.1` + Forge; range `[1.21,1.21.2)`
- `mod_version=1.4+1.21.1-forge`
- `build` + empty-path smoke + commit `build(forge): retarget epoch 1.21.1`

---

### Task 10: Epoch `forge-1.20.6`

- Branch from `forge-1.21.10`
- Pin MC `1.20.6` + Forge
- Java toolchain **17** if required by that Forge generation
- `compatibilityLevel` in mixins JSON: `JAVA_17` if on Java 17
- MC range `[1.20.5,1.21)`
- `mod_version=1.4+1.20.6-forge`
- Fix `ChatListener` / command API diffs
- `build` + smoke + commit

---

### Task 11: Epoch `forge-1.20.4`

- Branch from `forge-1.21.10` (or from `forge-1.20.6` if fewer diffs — allowed)
- Pin `1.20.4`; range `[1.20.2,1.20.5)`
- Java 17 as required
- `mod_version=1.4+1.20.4-forge`
- `build` + smoke + commit

---

### Task 12: Epoch `forge-1.20.1`

- Pin `1.20.1`; range `[1.20,1.20.2)`
- Java 17
- `mod_version=1.4+1.20.1-forge`
- Expect more mixin/command API drift; fix signatures only
- `build` + smoke + commit

---

### Task 13: Epoch `forge-26.1`

- Branch from `forge-1.21.10`
- Look up Forge for `26.1` / `26.1.1` on files.minecraftforge.net
- If **no Forge**: **HALT**, report to user, do not use NeoForge
- If Forge exists: pin primary `26.1.1` (or available), range `[26.1,26.2)`, Java 21 unless MDK says otherwise
- `mod_version=1.4+26.1.1-forge` (match primary)
- `build` + smoke + commit `build(forge): retarget epoch 26.1`

---

### Task 14: Fabric base README pointer (optional wrap-up)

**Files:**
- Modify on `main`: `README.md`

- [ ] **Step 1: Checkout Fabric base and add short section**

```markdown
## Loaders

- **Fabric:** this branch (`main`), Minecraft 1.21.10
- **Forge:** see branches `forge-1.20.1`, `forge-1.20.4`, `forge-1.20.6`, `forge-1.21.1`, `forge-1.21.4`, `forge-1.21.10`, `forge-26.1`
```

- [ ] **Step 2: Commit on `main` only**

```powershell
git checkout main
git add README.md
git commit -m "docs: list Forge epoch branches"
```

---

## Plan self-review (vs spec)

| Spec requirement | Task(s) |
|------------------|---------|
| §1.1 Create / use real Fabric base (`main` from `1.19`) | Task 1 |
| §3 Epoch table (7 branches) | Tasks 3, 8–13 |
| §3.1 Collapse/split allowed | Tasks 8–13 (document if merged) |
| §4 Template first, later from template | Tasks 3–7 then 8–13 |
| §5.2 Argument type policy | Task 5 |
| §5.2 sendCommand not public chat | Task 5 |
| §5.2 null-safe mixin, no println | Task 6 |
| §5.3 mods.toml + mixin checklist | Tasks 4, 7 |
| §5.4 Empty messenger message + return 0 | Task 5, verified Task 7 |
| §7 Delivery order | Task order 3→13 |
| §8 Verification | Task 7 (+ per-epoch smoke) |
| §10 No silent NeoForge | Tasks 2, 13 halt rules |
| §9 README | Task 14 |

**Placeholder scan:** MDK version numbers intentionally filled at Task 2 execute time from files.minecraftforge.net (not invented here). All behavioral code is fully specified.

**Type consistency:** `ReplyMod.MOD_ID`, `ReplyMod.lastMessenger`, command method `commandLogic`, mixin package `io.github.maheevil.replymod.mixin` used consistently.

---

## Execution handoff

Plan complete and saved to `docs/superpowers/plans/2026-07-17-forge-port.md`.

**Two execution options:**

1. **Subagent-Driven (recommended)** — fresh subagent per task, review between tasks  
2. **Inline Execution** — execute tasks in this session with checkpoints  

Which approach?
