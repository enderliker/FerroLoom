package dev.ferroloom.shim;

// The generated shim does not carry InnerClasses attributes, so nested game types are named by
// their binary names here.
import com.mojang.blaze3d.platform.InputConstants$Key;
import com.mojang.blaze3d.platform.InputConstants$Type;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping$Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.ChatType$Bound;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Hand-written bodies the generated shim classes call; never Mojang code. */
public final class ShimImpl {
    private static OptionInstance sensitivity;
    private static final java.util.Map<String, KeyMapping$Category> CATEGORIES = new java.util.HashMap<>();
    /**
     * The text a component carries. The generated shim has no component tree; a chat message only
     * needs its plain text, so the side map keeps it without modelling {@code ComponentContents}.
     */
    private static final Map<Object, String> COMPONENT_TEXT = new IdentityHashMap<>();
    /** The body of a synthetic {@link PlayerChatMessage}; the engine sends us plain text only. */
    private static final Map<Object, String> PLAYER_MESSAGE_TEXT = new IdentityHashMap<>();

    private ShimImpl() {}

    public static Minecraft getInstance() {
        return (Minecraft) ShimRuntime.client();
    }

    public static void tickFov(Camera self) {
        // calculateFov is the method zoom mods mix into; the engine's FOV call site must go
        // through it, not assign the fields directly.
        self.fov = self.calculateFov(ShimRuntime.fovBase());
        self.hudFov = self.fov;
    }

    public static float calculateFov(Camera self, float fov) {
        return fov;
    }

    public static float fov(Camera self) {
        return self.fov;
    }

    public static double posX(Entity self) {
        ShimRuntime.requireCallback();
        return ShimRuntime.playerX();
    }

    public static double posY(Entity self) {
        ShimRuntime.requireCallback();
        return ShimRuntime.playerY();
    }

    public static double posZ(Entity self) {
        ShimRuntime.requireCallback();
        return ShimRuntime.playerZ();
    }

    public static void keyMappingInit(KeyMapping self, String name, InputConstants$Type type,
            int keyCode, KeyMapping$Category category) {
        self.name = name;
        self.defaultKey = typeGetOrCreate(type, keyCode);
        self.key = self.defaultKey;
        self.category = category;
    }

    public static boolean keyMappingDown(KeyMapping self) {
        return ShimRuntime.keyDown(self.name);
    }

    /** Called by KeyMappingHelper: registers once, as upstream, and refuses a duplicate. */
    public static KeyMapping ensureRegistered(KeyMapping self) {
        String name = self.name == null ? "key.mod.key" : self.name;
        String modId = ShimRuntime.keyModId(name);
        String keyId = ShimRuntime.keyId(name);
        if (dev.ferroloom.api.FerroRegistrations.hasKey(modId, keyId)) {
            throw new IllegalArgumentException("Key mapping " + name + " is already registered");
        }
        String defaultKey = self.defaultKey == null ? "key.keyboard.unknown" : self.defaultKey.getName();
        dev.ferroloom.api.FerroRegistrations.key(modId, keyId, defaultKey);
        return self;
    }

    /** The key the player's binding names, pushed by the engine, or the declared default. */
    public static InputConstants$Key boundKey(KeyMapping self) {
        String name = ShimRuntime.boundKey(self.name);
        if (name == null) {
            name = self.defaultKey == null ? "key.keyboard.unknown" : self.defaultKey.getName();
        }
        InputConstants$Type type = self.defaultKey == null
                ? InputConstants$Type.KEYBOARD
                : self.defaultKey.getType();
        int value = self.defaultKey == null ? 0 : self.defaultKey.getValue();
        return inputKey(name, type, value);
    }

    public static InputConstants$Key inputKey(String name, InputConstants$Type type, int value) {
        InputConstants$Key key = new InputConstants$Key();
        key.name = name;
        key.type = type;
        key.value = value;
        return key;
    }

    public static String inputKeyName(InputConstants$Key self) {
        return self.name;
    }

    public static InputConstants$Type inputKeyType(InputConstants$Key self) {
        return self.type;
    }

    public static int inputKeyValue(InputConstants$Key self) {
        return self.value;
    }

    public static InputConstants$Key typeGetOrCreate(InputConstants$Type self, int code) {
        String name = self == null || self == InputConstants$Type.KEYBOARD
                ? ShimRuntime.keyName(code)
                : "key.mouse." + code;
        return inputKey(name, self, code);
    }

    public static KeyMapping$Category categoryRegister(Identifier id) {
        String key = id == null ? "minecraft:unknown" : id.toString();
        return CATEGORIES.computeIfAbsent(key, unused -> {
            KeyMapping$Category category = new KeyMapping$Category();
            category.id = id;
            return category;
        });
    }

    public static OptionInstance sensitivity(Options self) {
        if (sensitivity == null) {
            sensitivity = new OptionInstance();
            sensitivity.value = Double.valueOf(0.5);
        }
        return sensitivity;
    }

    public static Object optionGet(OptionInstance self) {
        return self.value;
    }

    public static void optionSet(OptionInstance self, Object value) {
        self.value = value;
    }

    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static Screen screen(Gui self) {
        return null;
    }

    /** A level object for the lifecycle events; the dimension is carried by the event, not read. */
    public static ClientLevel clientLevel(String dimension) {
        return new ClientLevel();
    }

    public static Identifier identifierFrom(String namespace, String path) {
        Identifier identifier = new Identifier();
        identifier.namespace = namespace == null || namespace.isEmpty() ? "minecraft" : namespace;
        identifier.path = path == null ? "" : path;
        return identifier;
    }

    public static Identifier identifierParse(String value) {
        int colon = value.indexOf(':');
        return colon < 0
                ? identifierFrom("minecraft", value)
                : identifierFrom(value.substring(0, colon), value.substring(colon + 1));
    }

    public static String identifierNamespace(Identifier self) {
        return self.namespace;
    }

    public static String identifierPath(Identifier self) {
        return self.path;
    }

    public static String identifierToString(Identifier self) {
        return self.namespace + ":" + self.path;
    }

    public static boolean identifierEquals(Identifier self, Object other) {
        return other instanceof Identifier identifier
                && self.namespace.equals(identifier.namespace)
                && self.path.equals(identifier.path);
    }

    public static int identifierHash(Identifier self) {
        return 31 * self.namespace.hashCode() + self.path.hashCode();
    }

    /** Identifier's natural order, namespace then path, as 26.3 compares them. */
    public static int identifierCompareTo(Identifier self, Identifier other) {
        int namespace = self.namespace.compareTo(other.namespace);
        return namespace != 0 ? namespace : self.path.compareTo(other.path);
    }

    public static MutableComponent componentLiteral(String text) {
        MutableComponent component = new MutableComponent();
        COMPONENT_TEXT.put(component, text == null ? "" : text);
        return component;
    }

    public static MutableComponent componentEmpty() {
        return componentLiteral("");
    }

    public static String componentString(Component self) {
        return self == null ? "" : COMPONENT_TEXT.getOrDefault(self, "");
    }

    public static MutableComponent componentCopy(Component self) {
        return componentLiteral(componentString(self));
    }

    public static MutableComponent componentAppendString(MutableComponent self, String text) {
        String current = COMPONENT_TEXT.getOrDefault(self, "");
        COMPONENT_TEXT.put(self, current + (text == null ? "" : text));
        return self;
    }

    public static MutableComponent componentAppend(MutableComponent self, Component other) {
        return componentAppendString(self, componentString(other));
    }

    /** A player message carrying only what the engine hook reports: its body and signature flag. */
    public static PlayerChatMessage playerMessageUnsigned(UUID sender, String content) {
        PlayerChatMessage message = new PlayerChatMessage();
        PLAYER_MESSAGE_TEXT.put(message, content == null ? "" : content);
        return message;
    }

    public static String playerMessageSignedContent(PlayerChatMessage self) {
        return self == null ? "" : PLAYER_MESSAGE_TEXT.getOrDefault(self, "");
    }

    /**
     * A chat type bound to its line. The engine reports the registry name, not a resolved
     * {@code ChatType}, so {@code chatType()} is null; the name is what a listener decorates with.
     */
    public static ChatType$Bound chatTypeBound(String chatTypeName) {
        ChatType$Bound bound = new ChatType$Bound();
        bound.chatType = null;
        bound.name = componentLiteral(chatTypeName);
        bound.targetName = Optional.empty();
        return bound;
    }

    public static Component boundName(ChatType$Bound self) {
        return self.name;
    }

    @SuppressWarnings("rawtypes") // the shim carries no generic signatures
    public static Holder boundChatType(ChatType$Bound self) {
        return self.chatType;
    }

    @SuppressWarnings("rawtypes")
    public static Optional boundTargetName(ChatType$Bound self) {
        return self.targetName;
    }

    // The message bus and the interaction bridge use these codes; both ends live in FerroLoom.
    public static final int RESULT_PASS = 0;
    public static final int RESULT_SUCCESS = 1;
    public static final int RESULT_SUCCESS_SERVER = 2;
    public static final int RESULT_CONSUME = 3;
    public static final int RESULT_FAIL = 4;
    public static final int RESULT_TRY_EMPTY_HAND = 5;

    public static net.minecraft.world.InteractionResult$Success successResult() {
        return new net.minecraft.world.InteractionResult$Success(null, null);
    }

    public static net.minecraft.world.InteractionResult$Success successServerResult() {
        return new net.minecraft.world.InteractionResult$Success(null, null);
    }

    public static net.minecraft.world.InteractionResult$Success consumeResult() {
        return new net.minecraft.world.InteractionResult$Success(null, null);
    }

    public static net.minecraft.world.InteractionResult$Fail failResult() {
        return new net.minecraft.world.InteractionResult$Fail();
    }

    public static net.minecraft.world.InteractionResult$Pass passResult() {
        return new net.minecraft.world.InteractionResult$Pass();
    }

    public static net.minecraft.world.InteractionResult$TryEmptyHandInteraction tryEmptyHandResult() {
        return new net.minecraft.world.InteractionResult$TryEmptyHandInteraction();
    }

    /** The record's canonical constructor; the shim keeps no swing source or item context. */
    public static void successInit(net.minecraft.world.InteractionResult$Success self,
            net.minecraft.world.InteractionResult$SwingSource swingSource,
            net.minecraft.world.InteractionResult$ItemContext itemContext) {}

    public static boolean resultConsumesAction(InteractionResult self) {
        return self == InteractionResult.SUCCESS
                || self == InteractionResult.SUCCESS_SERVER
                || self == InteractionResult.CONSUME;
    }

    /** The code a {@code FerroEvents} interaction listener returns for a mod's result. */
    public static int resultCode(InteractionResult result) {
        if (result == InteractionResult.SUCCESS) return RESULT_SUCCESS;
        if (result == InteractionResult.SUCCESS_SERVER) return RESULT_SUCCESS_SERVER;
        if (result == InteractionResult.CONSUME) return RESULT_CONSUME;
        if (result == InteractionResult.FAIL) return RESULT_FAIL;
        if (result == InteractionResult.TRY_WITH_EMPTY_HAND) return RESULT_TRY_EMPTY_HAND;
        return RESULT_PASS;
    }

    public static InteractionHand hand(int index) {
        return index == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    public static BlockPos blockPos(int x, int y, int z) {
        BlockPos pos = new BlockPos();
        pos.x = x;
        pos.y = y;
        pos.z = z;
        return pos;
    }

    public static Vec3 vec3(double x, double y, double z) {
        Vec3 vec = new Vec3();
        vec.x = x;
        vec.y = y;
        vec.z = z;
        return vec;
    }

    public static Direction direction(int x, int y, int z) {
        if (x > 0) return Direction.EAST;
        if (x < 0) return Direction.WEST;
        if (y > 0) return Direction.UP;
        if (y < 0) return Direction.DOWN;
        if (z > 0) return Direction.SOUTH;
        return Direction.NORTH;
    }

    public static BlockHitResult blockHit(int x, int y, int z, int faceX, int faceY, int faceZ,
            double hitX, double hitY, double hitZ) {
        BlockHitResult hit = new BlockHitResult();
        hit.blockPos = blockPos(x, y, z);
        hit.direction = direction(faceX, faceY, faceZ);
        hit.location = vec3(hitX, hitY, hitZ);
        return hit;
    }

    public static int vecX(Vec3i self) {
        return self.x;
    }

    public static int vecY(Vec3i self) {
        return self.y;
    }

    public static int vecZ(Vec3i self) {
        return self.z;
    }

    public static BlockPos hitBlockPos(BlockHitResult self) {
        return self.blockPos;
    }

    public static Direction hitDirection(BlockHitResult self) {
        return self.direction;
    }

    public static Vec3 hitLocation(HitResult self) {
        return self.location;
    }

    /** The stack carries its count only; its item identity is not modelled yet. */
    public static ItemStack itemStack(int count) {
        ItemStack stack = new ItemStack();
        stack.count = Math.max(count, 0);
        return stack;
    }

    public static ItemStack emptyStack() {
        return itemStack(0);
    }

    public static int stackCount(ItemStack self) {
        return self == null ? 0 : self.count;
    }

    public static boolean stackEmpty(ItemStack self) {
        return self == null || self.count <= 0;
    }

    /** A target entity carrying only the engine id the hook reported. */
    public static Entity entity(int id) {
        LocalPlayer entity = new LocalPlayer();
        entity.id = id;
        return entity;
    }

    public static EntityHitResult entityHit(Entity entity) {
        EntityHitResult hit = new EntityHitResult();
        hit.entity = entity;
        hit.location = vec3(0.0, 0.0, 0.0);
        return hit;
    }

    public static Entity hitEntity(EntityHitResult self) {
        return self.entity;
    }

    public static int entityId(Entity self) {
        return self.id;
    }

    private static final DeltaTracker DELTA_TRACKER = new DeltaTracker() {
        @Override
        public float getGameTimeDeltaTicks() {
            return 1.0f;
        }

        @Override
        public float getGameTimeDeltaPartialTick(boolean realtime) {
            return 1.0f;
        }

        @Override
        public float getRealtimeDeltaTicks() {
            return 1.0f;
        }
    };

    public static DeltaTracker deltaTracker() {
        return DELTA_TRACKER;
    }

    public static int guiWidth(GuiGraphicsExtractor self) {
        return ShimRuntime.hudWidth();
    }

    public static int guiHeight(GuiGraphicsExtractor self) {
        return ShimRuntime.hudHeight();
    }

    public static void guiFill(GuiGraphicsExtractor self, int x0, int y0, int x1, int y1,
            int argb) {
        ShimRuntime.hudOp("FILL\t" + x0 + "\t" + y0 + "\t" + (x1 - x0) + "\t" + (y1 - y0)
                + "\t" + Integer.toUnsignedString(argb));
    }

    public static void guiFillGradient(GuiGraphicsExtractor self, int x0, int y0, int x1, int y1,
            int top, int bottom) {
        ShimRuntime.hudOp("GRADIENT\t" + x0 + "\t" + y0 + "\t" + (x1 - x0) + "\t" + (y1 - y0)
                + "\t" + Integer.toUnsignedString(top) + "\t"
                + Integer.toUnsignedString(bottom));
    }

    public static void guiText(GuiGraphicsExtractor self, Font font, String text, int x, int y,
            int argb) {
        guiText(self, font, text, x, y, argb, true);
    }

    public static void guiText(GuiGraphicsExtractor self, Font font, String text, int x, int y,
            int argb, boolean shadow) {
        ShimRuntime.hudOp("TEXT\t" + x + "\t" + y + "\t" + Integer.toUnsignedString(argb) + "\t"
                + shadow + "\t" + (text == null ? "" : text.replace('\n', ' ').replace('\t', ' ')));
    }

    public static void guiCenteredText(GuiGraphicsExtractor self, Font font, String text,
            int centerX, int y, int argb) {
        guiText(self, font, text, centerX - fontWidth(font, text) / 2, y, argb, true);
    }

    /** An approximation: the shim has no font metrics until a text-width upcall exists. */
    public static int fontWidth(Font self, String text) {
        return text == null ? 0 : text.length() * 6;
    }
}