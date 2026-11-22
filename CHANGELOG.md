# Changelog

All notable changes to FerroLoom. The version is the native mod's version in
`horizon-mod.toml`; the game version it targets is Minecraft 26.3.

## [Unreleased]

### Added

- FerroFabric-API's `fabric-message-api-v1`: `ClientSendMessageEvents` and
  `ClientReceiveMessageEvents` through the engine's `client_chat` and `client_chat_received`
  hooks. The shim models `Component`/`MutableComponent`, a minimal `PlayerChatMessage` and
  `ChatType.Bound`, and its own minimal `GameProfile` (no authlib dependency).
- FerroFabric-API's `fabric-command-api-v2`: client commands over Brigadier 1.3.11. The
  `register_client_commands` hook lists the dispatcher's usages to the engine, and the `command`
  hook runs them before the dev listeners and the server.
- FerroFabric-API's `fabric-rendering-v1` HUD part: `HudElement`, `HudElementRegistry` and
  `VanillaHudElements`, drawn in the `ferroloom:hud` layer through a modelled
  `GuiGraphicsExtractor` (text, fills, gradients). Java returns the draw ops as lines and Rust
  drains them into the engine's draw context.
- FerroFabric-API's `fabric-events-interaction-v0`: `UseBlockCallback`, `UseItemCallback` and
  `UseEntityCallback` over `right_click_block`, `right_click_item` and `entity_interact` on the
  client half; a non-PASS result cancels the click. The shim models `InteractionResult`, the hit
  results, a minimal entity and item stack, and the generator can initialise static fields from
  an impl table (`InteractionResult`'s constants, `ItemStack.EMPTY`).
- The per-module builtin list now includes `fabric-key-binding-api-v1`,
  `fabric-message-api-v1`, `fabric-command-api-v2`, `fabric-events-interaction-v0` and
  `fabric-rendering-v1`, so a mod can depend on any of those module ids directly.
- The 26.3 Log4j 2.26.0 jars are fetched and staged with Brigadier, because real mods call the
  Log4j API directly (AppleSkin does).
- An entrypoint failure now logs the whole exception trace, one line per stack frame, so the
  cause (a gated class, a missing shim member) is readable in `ferroloom.log`.

## [0.1.0] — 2026-11-20

The first working host: an embedded JVM, the real Fabric Loader, the generated shim and a real
third-party Fabric mod, through Plans 1–3 of the design.

### Added

- **Plan 1 — the JVM host.** JDK discovery, `libjvm` loading, one JVM per game process, a bridge
  thread for all JNI, the handle arena, the read window and the write queue, with actionable
  errors for a missing JDK, a missing `libjvm` and a failed VM creation.
- **Plan 2 — Fabric Loader and the shim.** Fabric Loader 0.20.1 embedded with a `horizon`
  `GameProvider`; jars discovered in `ferroloom-mods/`, namespace-verified and cached; a
  `net.minecraft.*` shim generated with ASM from the official 26.3 jar's metadata (11,383
  classes); ticks, keys, client commands and a HUD layer reaching a mod; the
  `compute_fov_modifier` call site synthesising `Camera.tickFov/getFov`; an example mod and an
  in-game smoke test.
- **Plan 3 — a third-party zoom mod.** Client entrypoints run during Registration so their keys
  reach the `Registrar`; the shim models `KeyMapping`, `Options.sensitivity`/`OptionInstance`,
  `Gui.screen` and `Mth.clamp`; `Camera.tickFov` calls `Camera.calculateFov`, so a zoom mixin at
  its `RETURN` is on the live FOV path; a minimal FerroFabric-API builtin (`fabric-api`
  `26.3-ferro.1`) with `Event`, `KeyMappingHelper` and `ClientTickEvents`; ZoomX 26.3 runs from its
  untouched jar and its key changes `fov_modifier` from `1.0` to `0.3333` in game.
- Tests: 29 Rust, 45 Java, 4 for the sibling FerroFabric-API; `cargo horizon-mod check` green.
- Documentation: the design and the three plans, `docs/smoke.md`, `docs/ferrofabric-deviations.md`,
  MIT licence and NOTICE.

### Changed

- `client` entrypoints moved from `client_setup` to Registration (see
  `docs/ferrofabric-deviations.md`); `client_setup` records readiness only.
- `KeyMapping` construction registers the key with the engine; `KeyMappingHelper` is idempotent.

### Known limitations

- Client only; dedicated servers and worker hooks are not dispatched.
- The shim is a model, not the game: members outside the implemented surface throw
  `FerroUnimplementedException` naming the member.
- FerroFabric-API is partial (three modules); the full fork is Plan 4.
- No Java rendering: screens, world render events and most HUD APIs are absent.
- ZoomX's `MouseHandler.onScroll` and `ItemInHandRenderer.submitHandsWithItems` mixins target
  methods the engine never calls, so scroll zoom and hiding the hands are inert; the key/FOV
  path works (`docs/ferrofabric-deviations.md`).
