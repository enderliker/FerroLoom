package dev.ferroloom.api;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The dev-time events a Fabric mod can listen to before FerroFabric-API exists (Plan 4). */
public final class FerroEvents {
    @FunctionalInterface
    public interface TickListener {
        void onTick(long tick, double x, double y, double z);
    }

    @FunctionalInterface
    public interface KeyListener {
        void onKey(String modId, String keyId, boolean down);
    }

    @FunctionalInterface
    public interface CommandListener {
        /** Returns true when this mod ran the command. */
        boolean onCommand(String modId, String name, String[] args);
    }

    @FunctionalInterface
    public interface ChatSendListener {
        /** Returns null to cancel the send, or the message to send. */
        String onChatSend(String message);
    }

    @FunctionalInterface
    public interface ChatReceiveListener {
        /** Reads and may cancel or replace the line; see {@link ChatEvent}. */
        void onChatReceived(ChatEvent event);
    }

    @FunctionalInterface
    public interface CommandRegistrationListener {
        /** Returns the engine usages the listener's commands add, one per line. */
        List<String> onRegisterCommands();
    }

    @FunctionalInterface
    public interface ClientCommandListener {
        /** Returns true when the listener's dispatcher ran the line. */
        boolean runCommand(String command);
    }

    @FunctionalInterface
    public interface UseBlockListener {
        /** Returns the result code for the click: 0 pass, 1 success, 2 success-server,
         *  3 consume, 4 fail, 5 try-with-empty-hand. */
        int onUseBlock(int hand, int x, int y, int z, int faceX, int faceY, int faceZ, int count);
    }

    @FunctionalInterface
    public interface UseItemListener {
        /** Returns the result code for the click, as {@link UseBlockListener}. */
        int onUseItem(int hand, int count);
    }

    @FunctionalInterface
    public interface UseEntityListener {
        /** Returns the result code for the click, as {@link UseBlockListener}. */
        int onUseEntity(int hand, int entityId, int count);
    }

    @FunctionalInterface
    public interface HudDrawListener {
        /** Draws through the graphics the shim installed for this call. */
        void drawHud(int width, int height);
    }

    @FunctionalInterface
    public interface HudPresentListener {
        /** True when the caller has at least one HUD element to draw. */
        boolean hasHudElements();
    }

    public static final List<TickListener> TICKS = new CopyOnWriteArrayList<>();
    public static final List<KeyListener> KEYS = new CopyOnWriteArrayList<>();
    public static final List<CommandListener> COMMANDS = new CopyOnWriteArrayList<>();
    public static final List<ChatSendListener> CHAT_SEND = new CopyOnWriteArrayList<>();
    public static final List<ChatReceiveListener> CHAT_RECEIVED = new CopyOnWriteArrayList<>();
    public static final List<CommandRegistrationListener> COMMAND_REGISTRATION =
            new CopyOnWriteArrayList<>();
    public static final List<ClientCommandListener> CLIENT_COMMANDS = new CopyOnWriteArrayList<>();
    public static final List<UseBlockListener> USE_BLOCK = new CopyOnWriteArrayList<>();
    public static final List<UseItemListener> USE_ITEM = new CopyOnWriteArrayList<>();
    public static final List<UseEntityListener> USE_ENTITY = new CopyOnWriteArrayList<>();
    public static final List<HudDrawListener> HUD_DRAW = new CopyOnWriteArrayList<>();
    public static final List<HudPresentListener> HUD_PRESENT = new CopyOnWriteArrayList<>();

    private FerroEvents() {}

    public static void onClientTick(TickListener listener) {
        TICKS.add(listener);
    }

    public static void onKey(KeyListener listener) {
        KEYS.add(listener);
    }

    public static void onCommand(CommandListener listener) {
        COMMANDS.add(listener);
    }

    public static void onChatSend(ChatSendListener listener) {
        CHAT_SEND.add(listener);
    }

    public static void onChatReceived(ChatReceiveListener listener) {
        CHAT_RECEIVED.add(listener);
    }

    public static void onRegisterCommands(CommandRegistrationListener listener) {
        COMMAND_REGISTRATION.add(listener);
    }

    public static void onClientCommand(ClientCommandListener listener) {
        CLIENT_COMMANDS.add(listener);
    }

    public static void onUseBlock(UseBlockListener listener) {
        USE_BLOCK.add(listener);
    }

    public static void onUseItem(UseItemListener listener) {
        USE_ITEM.add(listener);
    }

    public static void onUseEntity(UseEntityListener listener) {
        USE_ENTITY.add(listener);
    }

    public static void onHudDraw(HudDrawListener listener) {
        HUD_DRAW.add(listener);
    }

    public static void onHudPresent(HudPresentListener listener) {
        HUD_PRESENT.add(listener);
    }

    /** Test and reload hook: stops every listener. */
    public static void clear() {
        TICKS.clear();
        KEYS.clear();
        COMMANDS.clear();
        CHAT_SEND.clear();
        CHAT_RECEIVED.clear();
        COMMAND_REGISTRATION.clear();
        CLIENT_COMMANDS.clear();
        USE_BLOCK.clear();
        USE_ITEM.clear();
        USE_ENTITY.clear();
        HUD_DRAW.clear();
        HUD_PRESENT.clear();
    }
}
