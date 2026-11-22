# FerroFabric-API deviations (Plan 3)

FerroFabric-API is FerroLoom's counterpart of Sinytra Connector's Forgified Fabric API: the API a
Fabric mod links against, implemented over the FerroLoom shim and the engine bridge. It lives
beside the repository (`../FerroFabric-API`) and is built into
`ferrofabric-api-26.3-ferro.1.jar`, which `tools/stage.sh` copies to
`~/.local/share/horizon/ferroloom-lib/ferrofabric-api.jar`.

This file records what differs from upstream Fabric API in the modules present. Modules are added
as a target mod needs them and must compile against the shim (design §6.1 and §6.8).

## Modules present

- **`fabric-api-base`** (`net.fabricmc.fabric.api.event.Event`, `EventFactory`): the upstream
  shape — `register(T)`, `invoker()`, phases and `addPhaseOrdering` — adapted from Fabric API
  (Apache-2.0). A failing listener is logged and the others still run, so one broken mod cannot
  stop the rest.
- **`fabric-key-binding-api-v1`** (`KeyMappingHelper.registerKeyMapping`): registers the mapping
  with the engine's `Registrar`. Upstream keeps it in a static list; here the mapping's
  translation key (`key.<mod>.<key>`) names the mod and key, and the 26.3 key code becomes a
  Horizon key name. 26.3 uses SDL/HID scancodes, so `6` is `key.keyboard.c` and `25` is
  `key.keyboard.v` (not GLFW's 67/86). The key appears in Options > Controls and can be rebound;
  the engine polls the player's binding.
- **`fabric-lifecycle-events-v1`**: `ClientTickEvents` (START/END client tick and level tick),
  `ClientLifecycleEvents` (CLIENT_STARTED/CLIENT_STOPPING) and `ClientLevelEvents`
  (AFTER_CLIENT_LEVEL_CHANGE, fired at `client_level_load`). The level object is a hollow model:
  the dimension arrives in the hook, not through `ClientLevel` yet. Entity/chunk/block-entity
  events and the server side are not present.
- **`fabric-message-api-v1`**: `ClientSendMessageEvents` and `ClientReceiveMessageEvents`, fired
  from the engine's `client_chat` and `client_chat_received` hooks. The send side sees the raw
  line; a leading `/` routes it to the command events in the bridge, but the engine raises
  `client_chat` only for chat typed in the chat screen, never for a `/` line or mod-sent chat, so
  the command-send events (`ALLOW_COMMAND`, `MODIFY_COMMAND`, `COMMAND`, `COMMAND_CANCELED`) do
  not fire in game. They stay present for source compatibility and are documented as inert. The receive side sees the flattened
  text, a null sender and a minimal `PlayerChatMessage`/`ChatType.Bound`; a modified line is
  plain text, so it loses the original styles. There is no server side and no title/subtitle
  event.
- **`fabric-command-api-v2`**: `ClientCommandRegistrationCallback`, `ClientCommands` and
  `FabricClientCommandSource` over Brigadier 1.3.11. FerroLoom builds the client dispatcher after
  the entrypoints, gives its usages to the engine's `register_client_commands` hook, and runs a
  typed line through it in the `command` hook before the dev command listeners and the server.
  The `CommandBuildContext` is null until a registry bridge exists, and feedback/errors go to
  chat.
- **`fabric-events-interaction-v0`**: `UseBlockCallback`, `UseItemCallback` and
  `UseEntityCallback`, fired from `right_click_block`, `right_click_item` and `entity_interact`
  on the client half. A non-PASS `InteractionResult` cancels the click with that result; PASS
  leaves the engine's own handling. The attack callbacks need server-side hooks and are not
  provided. The shim models `InteractionResult`'s constants (initialised from an impl table, since
  the original static initialiser is not copied), a minimal `BlockHitResult`/`EntityHitResult`,
  an `Entity` carrying only its id and an `ItemStack` carrying only its count.
- **`fabric-rendering-v1` (HUD part)**: `HudElement`, `HudElementRegistry` and
  `VanillaHudElements`. Every element draws in FerroLoom's `ferroloom:hud` layer through a modelled
  `GuiGraphicsExtractor` (text, fills, gradients); the vanilla ids are positions only, because the
  engine's HUD has no Java layers to attach to. `Font.width` is approximated, and sprites, items,
  clipping and poses are not modelled.

## Deviations that affect mods

1. **Client entrypoints run during Registration, not at `client_setup`.** Horizon accepts key and
   capability declarations only through `&mut dyn Registrar` in the Registration phase, so a mod
   that registers its key in `onInitializeClient` — the normal Fabric pattern — needs its client
   entrypoint to run there. `FerroBootstrap.start` invokes `main` and then `client` entrypoints
   before returning the registration report; `client_setup` only records that the client half is
   ready.
2. **Key registration is explicit and single.** Constructing a `KeyMapping` only models it;
   `KeyMappingHelper.registerKeyMapping` registers it with the Registrar and throws
   `IllegalArgumentException` on a duplicate (mod, key), as upstream. `getBoundKeyOf` returns the
   key the player's Controls binding names: the engine pushes `ClientHost::mod_key` every tick.
3. **The builtin mods are `fabric-api` and one per module, all version `26.3-ferro.1`.** The
   provider adds the jar to Knot once and to the mod list as one `BuiltinMod` per id: `fabric-api`
   plus every module named in the jar's `META-INF/ferrofabric/modules.json`, so a mod's
   `depends: fabric-api` or `depends: fabric-lifecycle-events-v1` resolves without the jar being
   copied into the mods folder. They are separate builtins rather than one `provides` list because
   Fabric Loader groups a builtin under every provided id and preselects it once per id, which the
   resolver reports as a duplicate mod.
4. **No classpath mod discovery is relied on.** The API jar is not in the mods folder; it is
   compiled and staged separately, which keeps Fabric Loader's mod list deterministic.
5. **A chat line crosses the bridge as plain text.** The engine's `Text` is flattened for the
   Java events (literal content and children; an unresolved translation keeps its key or its
   fallback) and a listener's replacement is rebuilt as a literal `Text`, so the original styles
   are lost. The sender UUID becomes a null `GameProfile`: the engine hook has no profile.
6. **An interaction callback runs on the client half only.** The engine's `right_click_block`,
   `right_click_item` and `entity_interact` hooks fire on both logical sides; FerroLoom dispatches
   them on the client host only, because the host has no server half to answer with. The callback
   objects are minimal: the player and level come from the synthetic client, an entity carries its
   id, a stack its count, and the hit location is the block centre.
7. **The HUD is one FerroLoom layer, and its draw ops cross as text.** Horizon exposes one GUI
   layer to Java, so every HUD element draws there; a `GuiGraphicsExtractor` call appends a
   `TEXT`/`FILL`/`GRADIENT` line that Rust applies to the engine's draw context after the call.
   `Font.width` is an approximation (six GUI pixels per character), and the vanilla layer ids are
   positions only.
8. **Nested game types are named by their binary name in FerroFabric-API's source**
   (`ChatType$Bound`). The generated shim omits the `InnerClasses` attribute, so Java cannot
   write `ChatType.Bound`; the descriptor is the same and mods see upstream's type.

## Known inert mixins

A mixin only runs when the engine calls the method it targets. ZoomX 26.3's
`MouseHandler.onScroll(JDD)V` and `ItemInHandRenderer.submitHandsWithItems` mixins apply to shim
methods the engine never calls, so scroll-to-zoom and hiding the hands do nothing; the key zoom
and the `Camera.calculateFov` mixin work. The general `FerroUninvokedMixinWarning` of design §6.5
and §8.1.6 is not implemented yet; until it is, this file names the known cases.

## The FOV upcall is a callback window

`GameBridge.computeFovModifier` enters the same read window as a tick, so a `calculateFov` mixin
may read the position pushed before the tick. Outside the hook (and outside a tick), engine reads
still fail with `FerroNotInCallbackException`.

## Support matrix

| Module | Tier | Notes |
|---|---|---|
| `fabric-api-base` | base | The event system. |
| `fabric-key-binding-api-v1` | base | Register a key; read the player's binding. |
| `fabric-lifecycle-events-v1` (client) | base | Client tick, lifecycle and level change. |
| `fabric-message-api-v1` (client) | base | Chat send/receive, plain text. |
| `fabric-command-api-v2` (client) | base | Brigadier commands and the engine's command list. |
| `fabric-events-interaction-v0` (use) | base | Block/item/entity use on the client half. |
| `fabric-rendering-v1` (HUD) | base | HUD elements: text, fills, gradients. |
| `fabric-screen-api-v1` | gated | Horizon's screens are Rust; needs a Java screen/widget route. |
| `fabric-networking-api-v1` | gated | No mod channels; needs engine networking and a payload bridge. |
| `fabric-resource-loader-v1` | gated | Java packs are not registered; needs a pack bridge. |
| `fabric-item-api-v1`, `object-builder`, `registry-sync`, `transfer`, `lookup` | gated | Content registration; needs a Java content bridge. |
| `fabric-lifecycle-events-v1` (server) | gated | Client only; v0.2 server hooks. |
| `fabric-rendering-v1` (world/entity/model) | gated | No Java world render; needs a Java render route. |
| `fabric-events-interaction-v0` (attack) | gated | Server-side hooks; v0.2. |

A gated module id is not provided, so a mod's `depends` fails resolution by name instead of
failing later with `NoClassDefFoundError`. `docs/superpowers/specs/2026-11-19-ferroloom-design.md`
§6.1/§6.8 lists the order; the full fork is Plan 4.

## Real-mod checks

- **ZoomX 26.3** (MIT): loads unmodified, its key registers and its `Camera.calculateFov` mixin
  changes the FOV in game.
- **AppleSkin 3.0.10+mc26.3** (Unlicense): the jar is discovered and its mixins apply, but both
  entrypoints call `net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry` (gated networking,
  and its netty types) and its food overlay is a `Gui.extractFood`/`extractHearts` mixin, which
  has no live Java call site in a Rust-rendered HUD. It is refused with the class name in
  `ferroloom.log`, not silently. Its `LogManager` use exposed a missing runtime library: the 26.3
  Log4j 2.26.0 jars are now staged with Brigadier.
