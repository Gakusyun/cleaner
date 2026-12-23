# CODEBUDDY.md

This file provides guidance to CodeBuddy Code when working with code in this repository.

## Project

Fabric mod `cleaner` for Minecraft Java **26.4.1**, Java **25**, package `com.chikika`, main entrypoint `com.chikika.Cleaner`. It is a **server-only** feature: periodic pickup of loaded `ItemEntity` drops into a shared per-server "public trash" that players can only take from via `/trash`; original (unmodded) clients must work.

The repository currently contains the Fabric example-mod template plus `SPEC.md`, which is the authoritative requirements and implementation spec (read it before implementing). Versions are pinned in `gradle.properties`: `minecraft_version=26.4.1`, `loader_version=0.20.1`, `loom_version=1.20-SNAPSHOT`, `fabric_api_version=0.170.1+26.4.1`, `version=1.0.0`, `group=com.chikika`.

## Commands

- Build (compile + jar + sourcesJar, deployable jar is `build/libs/cleaner-1.0.0.jar`): `./gradlew build`
- Clean build: `./gradlew clean build`
- Generate/decompile Minecraft sources to check 26.4.1 API signatures: `./gradlew genSources`
- Run a dev server: `./gradlew runServer`
- CI (`.github/workflows/build.yml`) runs `./gradlew build` on JDK 25.

There is **no automated test framework or test task** configured in `build.gradle`. Verification is done by building and running the manual acceptance checklist in `SPEC.md` §5 on the live server (drop enchanted/renamed items, `/cleaner now`, `/trash` take/pagination/sync/anti-insert checks, warning message, restart persistence).

## Architecture

- `build.gradle`: Fabric Loom with `splitEnvironmentSourceSets()`, so `src/main` (common) and `src/client` (client-only) are separate source sets; both are registered under mod `cleaner`. `JavaCompile` and `java` target release 25. `processResources` expands `${version}` into `fabric.mod.json`. No third-party dependencies beyond Minecraft, Fabric Loader, and Fabric API.
- `src/main/resources/fabric.mod.json`: mod metadata (currently placeholder name/description/authors), `main` entrypoint `com.chikika.Cleaner`, `client` entrypoint `com.chikika.client.CleanerClient`, mixin configs `cleaner.mixins.json` and client-only `cleaner.client.mixins.json`, depends on `minecraft: "~26.4.1"`, `java: ">=25"`.
- `src/main/java/com/chikika/Cleaner.java`: `ModInitializer` with `MOD_ID`, `LOGGER`, `id(String)` returning `net.minecraft.resources.Identifier` (not `ResourceLocation`).
- `src/main/java/com/chikika/mixin/ExampleMixin.java`, `src/client/java/com/chikika/client/`: template example code, to be replaced/removed along with the client entrypoint and `cleaner.client.mixins.json` entry for a server-only mod.

Key design constraints from `SPEC.md` (must hold for any implementation):
- Timing/warning/cleanup on `ServerTickEvents.END_SERVER_TICK` (main thread), default `interval_seconds=300`, `warning_seconds=10` (message 10s before cleanup in Chinese); config at server `config/cleaner.json` with `enabled`, `interval_seconds`, `warning_seconds` (optional `skip_named_items`).
- Cleanup order: clear previous trash completely → iterate `server.getAllLevels()` and only **already loaded** `ItemEntity` (never force chunk loads) → copy `ItemStack` (keep data components/NBT), `discard()` entity → merge into new trash list only when item + components match, respecting max stack size.
- Trash UI: `/trash [page]` (permission level 0), 6-row `ChestMenu` / `MenuType.GENERIC_9x6`, 54 slots per page, title contains "公共垃圾桶" and page number, out-of-range page clamped; shared visible state across all players (sync within next tick), close open trash menus when cleanup resets.
- Take-only enforcement (e.g. via custom `ChestMenu`/`Container` or Mixin on `AbstractContainerMenu`): allow empty-cursor left/right click, Shift+left click, player-inventory organization; cancel cursor-item click on trash slots, Shift+left on inventory into trash, number-key swap, drag, pickup_all, middle-click clone, Q-throw from trash. Persist immediately on valid take.
- Persistence: `SavedData` in world save (e.g. `world/data/cleaner.dat`), serialize with `ItemStack.CODEC` + `NbtOps`/`RegistryOps` (26.4.1 data components, not hand-built legacy NBT); mark dirty on every change; countdown need not persist.
- Admin commands `/cleaner now` and `/cleaner reload` at permission level ≥ 2 (console allowed); `/trash` open to everyone.

## Deployment (SPEC.md §5)

Server directory is `/home/Gakusyun/skyblock` (not a git repo), running in tmux session `skyblock`. Before deploying: back up `world/`, stop the server via `stop` in the console and wait for save, then copy `build/libs/cleaner-1.0.0.jar` into `/home/Gakusyun/skyblock/mods/`. Do not touch existing mods (especially jars with spaces/Chinese parentheses), and never copy `management-server-secret` from `server.properties` into docs, logs, or commits. Start with the Java 25 command in the server directory's `CLAUDE.md` or `start.sh`; confirm before restarting if players are online.
