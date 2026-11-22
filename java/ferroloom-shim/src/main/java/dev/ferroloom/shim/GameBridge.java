package dev.ferroloom.shim;

import dev.ferroloom.api.ChatEvent;
import dev.ferroloom.api.FerroApi;
import dev.ferroloom.api.FerroEvents;
import dev.ferroloom.api.FerroRegistrations;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;

/**
 * The half of the bootstrap that lives inside Knot's class loader, so the shim classes it touches
 * are the ones Mixin transforms. FerroBootstrap (the system loader's copy) forwards here.
 */
public final class GameBridge {
    private static final List<String> FAILED = new ArrayList<>();

    private GameBridge() {}

    public static void main(String[] args) {
        throw new UnsupportedOperationException("FerroLoom never launches a game");
    }

    public static void onTick(long tick, double x, double y, double z) {
        ShimRuntime.updatePlayer(x, y, z);
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.TickListener listener : List.copyOf(FerroEvents.TICKS)) {
                try {
                    listener.onTick(tick, x, y, z);
                } catch (Throwable failure) {
                    FAILED.add("tick: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.TICKS.remove(listener);
                }
            }
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    public static float computeFovModifier(float base, float tickDelta, boolean changingFov) {
        installClient();
        ShimRuntime.setFovBase(base);
        // The FOV hook is an engine upcall: a mod's calculateFov mixin may read the pushed
        // position there, so it runs inside the same callback window as a tick.
        ShimRuntime.enterCallback();
        try {
            Camera camera = ShimRuntime.camera();
            camera.tickFov();
            return camera.getFov();
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    public static void setKeyBinding(String modId, String keyId, String name) {
        ShimRuntime.setBoundKey(modId, keyId, name);
    }

    public static void onKey(String modId, String keyId, boolean down) {
        ShimRuntime.setKey(modId, keyId, down);
        for (FerroEvents.KeyListener listener : List.copyOf(FerroEvents.KEYS)) {
            try {
                listener.onKey(modId, keyId, down);
            } catch (Throwable failure) {
                FAILED.add("key: " + failure);
                FerroApi.log("listener failed: " + failure);
                FerroEvents.KEYS.remove(listener);
            }
        }
    }

    public static boolean onCommand(String command) {
        String trimmed = command.trim();
        if (trimmed.startsWith("/")) trimmed = trimmed.substring(1);
        if (trimmed.isEmpty()) return false;
        int space = trimmed.indexOf(' ');
        String name = space < 0 ? trimmed : trimmed.substring(0, space);
        String[] args = space < 0 ? new String[0] : trimmed.substring(space + 1).trim().split("\\s+");
        String owner = dev.ferroloom.api.FerroRegistrations.commandOwner(name);
        for (FerroEvents.CommandListener listener : List.copyOf(FerroEvents.COMMANDS)) {
            try {
                if (listener.onCommand(owner, name, args)) return true;
            } catch (Throwable failure) {
                FAILED.add("command: " + failure);
                FerroApi.log("listener failed: " + failure);
                FerroEvents.COMMANDS.remove(listener);
            }
        }
        return false;
    }

    public static String hudLine() {
        return FerroRegistrations.hudLine();
    }

    /**
     * Runs the send listeners for the engine's {@code client_chat} hook: {@code "C"} cancels the
     * send, {@code "M<text>"} sends the modified text. The engine may not get a send hook at all;
     * the caller treats every other answer as "send unchanged".
     */
    public static String onChatSend(String message) {
        ShimRuntime.enterCallback();
        try {
            String current = message == null ? "" : message;
            for (FerroEvents.ChatSendListener listener : List.copyOf(FerroEvents.CHAT_SEND)) {
                try {
                    String result = listener.onChatSend(current);
                    if (result == null) return "C";
                    current = result;
                } catch (Throwable failure) {
                    FAILED.add("chat-send: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.CHAT_SEND.remove(listener);
                }
            }
            return "M" + current;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /**
     * Runs the receive listeners for {@code client_chat_received}: {@code "C"} hides the line,
     * {@code "M<text>"} shows that text instead, {@code "K"} keeps the engine's line.
     */
    public static String onChatReceived(boolean system, boolean overlay, String chatType,
            String message, boolean hasPlayerMessage, String playerBody, boolean signed,
            long timestampMillis) {
        ShimRuntime.enterCallback();
        try {
            ChatEvent event = new ChatEvent(system, overlay, chatType, message,
                    hasPlayerMessage, playerBody, signed, timestampMillis);
            for (FerroEvents.ChatReceiveListener listener : List.copyOf(FerroEvents.CHAT_RECEIVED)) {
                try {
                    listener.onChatReceived(event);
                } catch (Throwable failure) {
                    FAILED.add("chat-received: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.CHAT_RECEIVED.remove(listener);
                }
            }
            if (event.cancel) return "C";
            return event.modified == null ? "K" : "M" + event.modified;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /** The usages the client command listeners registered, one per line, for the engine's list. */
    public static String registerClientCommands() {
        ShimRuntime.enterCallback();
        try {
            StringBuilder usages = new StringBuilder();
            for (FerroEvents.CommandRegistrationListener listener
                    : List.copyOf(FerroEvents.COMMAND_REGISTRATION)) {
                try {
                    for (String usage : listener.onRegisterCommands()) {
                        if (usage != null && !usage.isBlank()) {
                            usages.append(usage.strip()).append('\n');
                        }
                    }
                } catch (Throwable failure) {
                    FAILED.add("command-registration: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.COMMAND_REGISTRATION.remove(listener);
                }
            }
            return usages.toString();
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /** True when a client command listener ran the line; false lets the engine send it on. */
    public static boolean runClientCommand(String command) {
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.ClientCommandListener listener
                    : List.copyOf(FerroEvents.CLIENT_COMMANDS)) {
                try {
                    if (listener.runCommand(command)) {
                        return true;
                    }
                } catch (Throwable failure) {
                    FAILED.add("client-command: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.CLIENT_COMMANDS.remove(listener);
                }
            }
            return false;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /**
     * Runs the use-block listeners for {@code right_click_block}. The first non-zero code wins;
     * zero (pass) leaves the engine's own block and item use in place.
     */
    public static int onUseBlock(int hand, int x, int y, int z, int faceX, int faceY, int faceZ,
            int count) {
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.UseBlockListener listener : List.copyOf(FerroEvents.USE_BLOCK)) {
                try {
                    int result = listener.onUseBlock(hand, x, y, z, faceX, faceY, faceZ, count);
                    if (result != 0) {
                        return result;
                    }
                } catch (Throwable failure) {
                    FAILED.add("use-block: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.USE_BLOCK.remove(listener);
                }
            }
            return 0;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /** Runs the use-item listeners for {@code right_click_item}; see {@link #onUseBlock}. */
    public static int onUseItem(int hand, int count) {
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.UseItemListener listener : List.copyOf(FerroEvents.USE_ITEM)) {
                try {
                    int result = listener.onUseItem(hand, count);
                    if (result != 0) {
                        return result;
                    }
                } catch (Throwable failure) {
                    FAILED.add("use-item: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.USE_ITEM.remove(listener);
                }
            }
            return 0;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /** Runs the use-entity listeners for {@code entity_interact}; see {@link #onUseBlock}. */
    public static int onUseEntity(int hand, int entityId, int count) {
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.UseEntityListener listener : List.copyOf(FerroEvents.USE_ENTITY)) {
                try {
                    int result = listener.onUseEntity(hand, entityId, count);
                    if (result != 0) {
                        return result;
                    }
                } catch (Throwable failure) {
                    FAILED.add("use-entity: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.USE_ENTITY.remove(listener);
                }
            }
            return 0;
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    /** True when a HUD listener has an element to draw, so the layer should be registered. */
    public static boolean hasHudElements() {
        for (FerroEvents.HudPresentListener listener
                : List.copyOf(FerroEvents.HUD_PRESENT)) {
            try {
                if (listener.hasHudElements()) {
                    return true;
                }
            } catch (Throwable failure) {
                FAILED.add("hud-present: " + failure);
                FerroApi.log("listener failed: " + failure);
                FerroEvents.HUD_PRESENT.remove(listener);
            }
        }
        return false;
    }

    /**
     * Draws every HUD element and returns the ops they queued, one per line (`TEXT`, `FILL`,
     * `GRADIENT`). Rust applies them to the engine's draw context after the call.
     */
    public static String drawHud(String layer, int width, int height) {
        ShimRuntime.beginHud(width, height);
        ShimRuntime.enterCallback();
        try {
            for (FerroEvents.HudDrawListener listener : List.copyOf(FerroEvents.HUD_DRAW)) {
                try {
                    listener.drawHud(width, height);
                } catch (Throwable failure) {
                    FAILED.add("hud: " + failure);
                    FerroApi.log("listener failed: " + failure);
                    FerroEvents.HUD_DRAW.remove(listener);
                }
            }
            return ShimRuntime.endHud();
        } finally {
            ShimRuntime.exitCallback();
        }
    }

    public static void onClientSetup() {
        installClient();
        // The client entrypoints already ran during registration, where their keys could reach
        // the Registrar. This hook only records that the client half is ready.
        FerroApi.log("client setup: entrypoints ran at registration");
    }

    public static void onClientLevelLoad(String dimension) {
        installClient();
        ClientLevel level = ShimImpl.clientLevel(dimension);
        ShimRuntime.installLevel(level);
        ((Minecraft) ShimRuntime.client()).level = level;
    }

    public static void onClientLevelUnload(String dimension) {
        ShimRuntime.clearLevel();
        Minecraft minecraft = (Minecraft) ShimRuntime.client();
        if (minecraft != null) minecraft.level = null;
    }

    public static List<String> failedListeners() {
        return FAILED;
    }

    /** Installs the synthetic client early, before client entrypoints can ask for it. */
    public static void installClientNow() {
        installClient();
    }

    private static void installClient() {
        if (ShimRuntime.client() != null) return;
        Minecraft minecraft = new Minecraft();
        minecraft.gameRenderer = new GameRenderer();
        minecraft.player = new LocalPlayer();
        minecraft.gui = new Gui();
        minecraft.options = new Options();
        ShimRuntime.installClient(minecraft);
    }
}
