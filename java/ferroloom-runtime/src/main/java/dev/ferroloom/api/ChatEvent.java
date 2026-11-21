package dev.ferroloom.api;

/**
 * One message the engine received, in the plain form the message events bridge passes across the
 * class-loader split. The engine's hook carries a sender UUID, not a profile, so a listener gets a
 * null sender today; these fields are values because this class is loaded by the parent class
 * loader, before the shim exists.
 */
public final class ChatEvent {
    /** A system message (action bar when {@link #overlay}); otherwise player chat. */
    public final boolean system;
    public final boolean overlay;
    /** The chat type's registry name, or null for a system message or an inline type. */
    public final String chatType;
    /** The line as it will be shown, plain text. */
    public final String message;
    /** Whether the engine sent the signed player message beside the line. */
    public final boolean hasPlayerMessage;
    /** The plain text the player typed, when {@link #hasPlayerMessage}. */
    public final String playerBody;
    public final boolean signed;
    public final long timestampMillis;
    /** Set by a listener: the line is not shown. */
    public boolean cancel;
    /** Set by a listener: the line shown instead; null keeps {@link #message}. */
    public String modified;

    public ChatEvent(boolean system, boolean overlay, String chatType, String message,
            boolean hasPlayerMessage, String playerBody, boolean signed, long timestampMillis) {
        this.system = system;
        this.overlay = overlay;
        this.chatType = chatType;
        this.message = message == null ? "" : message;
        this.hasPlayerMessage = hasPlayerMessage;
        this.playerBody = playerBody == null ? "" : playerBody;
        this.signed = signed;
        this.timestampMillis = timestampMillis;
    }
}