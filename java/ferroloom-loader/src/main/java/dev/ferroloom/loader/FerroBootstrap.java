package dev.ferroloom.loader;

import dev.ferroloom.loader.remap.RemapCache;
import dev.ferroloom.loader.remap.RemapError;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.launch.knot.Knot;

/**
 * Starts Fabric Loader inside the JVM FerroLoom owns, then forwards the engine's calls to
 * {@link dev.ferroloom.shim.GameBridge}, which Knot's class loader must own so Mixin can see the shim classes.
 */
public final class FerroBootstrap {
    private static volatile ClassLoader gameLoader;

    private FerroBootstrap() {}

    public static Path gameDir() {
        return Path.of(property("ferro.gameDir", "."));
    }

    public static Path modsDir() {
        return Path.of(property("ferro.modsDir", gameDir().resolve("mods").toString()));
    }

    public static Path cacheDir() {
        return Path.of(property("ferro.cacheDir", gameDir().resolve("ferroloom-cache").toString()));
    }

    public static List<Path> shimJars() {
        Path shims = Path.of(property("ferro.shimDir", gameDir().toString()));
        if (!Files.isDirectory(shims)) return List.of();
        try (var stream = Files.list(shims)) {
            // Only the jar holding net.minecraft is game code; the loader and its libraries must
            // stay with the parent class loader.
            return stream.filter(p -> p.getFileName().toString().endsWith(".jar"))
                    .filter(FerroBootstrap::holdsGameClasses)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean holdsGameClasses(Path jar) {
        try (var zip = new java.util.zip.ZipFile(jar.toFile())) {
            return zip.getEntry("net/minecraft/client/Minecraft.class") != null;
        } catch (IOException notAJar) {
            return false;
        }
    }

    public static String start() {
        setDefault("fabric.side", "client");
        setDefault("fabric.skipMcProvider", "true");
        setDefault("fabric.gameVersion", "26.3");
        setDefault("fabric.runtimeMappingNamespace", "named");
        setDefault("fabric.gameMappingNamespace", "named");
        setDefault("fabric.defaultModDistributionNamespace", "named");
        setDefault("fabric.noGui", "true");

        List<Path> shims = shimJars();
        if (!shims.isEmpty()) System.setProperty("fabric.gameJarPath.client", shims.get(0).toString());

        try {
            RemapCache.CacheResult result = RemapCache.ensureNamed(modsDir(), cacheDir());
            for (RemapError refusal : result.refused()) {
                dev.ferroloom.api.FerroApi.log("mods: skipping " + refusal.jar() + ": " + refusal.reason());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty("fabric.modsFolder", cacheDir().toString());

        ClassLoader loader = new Knot(EnvType.CLIENT)
                .init(new String[] {"--gameDir", gameDir().toString()});
        gameLoader = loader;
        installClient();
        initFabricApi();
        // Client entrypoints run here, while the Registrar still exists: the engine only accepts
        // key declarations during Registration, and a mod normally registers its key in
        // onInitializeClient. client_setup therefore has nothing left to invoke.
        StringBuilder failures = new StringBuilder();
        invokePhase("main", ModInitializer.class, ModInitializer::onInitialize, failures);
        invokePhase("client", ClientModInitializer.class, ClientModInitializer::onInitializeClient, failures);
        return dev.ferroloom.api.FerroRegistrations.report() + failures;
    }

    private static <T> void invokePhase(String phase, Class<T> type, Consumer<? super T> invoker,
            StringBuilder failures) {
        try {
            FabricLoaderImpl.INSTANCE.invokeEntrypoints(phase, type, invoker);
        } catch (Throwable failure) {
            // Fabric runs every entrypoint and then throws the aggregate: the other mods'
            // registrations are still in the report, and the failing mod is named in the message.
            String trace = dev.ferroloom.api.Errors.describe(failure);
            String description = trace.lines().findFirst()
                    .orElse(phase + " entrypoint failure").replace('\t', ' ');
            // The first line names the stage; the causes follow as their own log lines, so a
            // missing shim member or an engine read is actionable from ferroloom.log alone.
            for (String line : trace.split("\n")) {
                dev.ferroloom.api.FerroApi.log(phase + " entrypoint: " + line.replace('\t', ' '));
            }
            failures.append("FAILED\t").append(description).append('\n');
        }
    }

    private static void installClient() {
        try {
            invoke(gameMethod("installClientNow"), new Object[0]);
        } catch (RuntimeException absent) {
            // An older shim installs the client lazily on its first need.
        }
    }

    /** Connects FerroFabric-API's events to the engine tick; only when a jar was configured. */
    private static void initFabricApi() {
        String configured = System.getProperty("ferro.apiJar");
        if (configured == null || configured.isBlank()) return;
        // A normal Plan 2 launch has no API jar; do not call that a misconfiguration.
        if (!Files.isRegularFile(Path.of(configured))) return;
        try {
            Class<?> api = Class.forName("dev.ferroloom.fabric.impl.FerroFabricApi", true, gameLoader());
            api.getMethod("init").invoke(null);
            dev.ferroloom.api.FerroApi.log(
                    "fabric-api: " + HorizonGameProvider.FABRIC_API_VERSION + " initialized");
        } catch (ClassNotFoundException absent) {
            dev.ferroloom.api.FerroApi.log(
                    "fabric-api: configured but missing from Knot: " + configured);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            dev.ferroloom.api.FerroApi.log("fabric-api: init failed: " + failure);
        }
    }

    public static void onTick(long tickNumber, double x, double y, double z) {
        invoke(gameMethod("onTick", long.class, double.class, double.class, double.class),
                tickNumber, x, y, z);
    }

    public static float computeFovModifier(float base, float tickDelta, boolean changingFov) {
        Object value = invoke(gameMethod("computeFovModifier", float.class, float.class, boolean.class),
                base, tickDelta, changingFov);
        return value instanceof Float f ? f : base;
    }

    public static void onKey(String modId, String keyId, boolean down) {
        invoke(gameMethod("onKey", String.class, String.class, boolean.class), modId, keyId, down);
    }

    public static void setKeyBinding(String modId, String keyId, String name) {
        invoke(gameMethod("setKeyBinding", String.class, String.class, String.class),
                modId, keyId, name);
    }

    public static boolean onCommand(String command) {
        Object handled = invoke(gameMethod("onCommand", String.class), command);
        return handled instanceof Boolean value && value;
    }

    /** The usages FerroFabric-API's command listeners registered, one per line. */
    public static String clientCommandUsages() {
        Object result = invoke(gameMethod("registerClientCommands"), new Object[0]);
        return result instanceof String text ? text : "";
    }

    /** True when a client command ran; false lets the engine's own command path try. */
    public static boolean onClientCommand(String command) {
        Object result = invoke(gameMethod("runClientCommand", String.class), command);
        return result instanceof Boolean handled && handled;
    }

    public static int onUseBlock(int hand, int x, int y, int z, int faceX, int faceY, int faceZ,
            int count) {
        Object result = invoke(gameMethod("onUseBlock", int.class, int.class, int.class, int.class,
                int.class, int.class, int.class, int.class),
                hand, x, y, z, faceX, faceY, faceZ, count);
        return result instanceof Integer code ? code : 0;
    }

    public static int onUseItem(int hand, int count) {
        Object result = invoke(gameMethod("onUseItem", int.class, int.class), hand, count);
        return result instanceof Integer code ? code : 0;
    }

    public static int onUseEntity(int hand, int entityId, int count) {
        Object result = invoke(gameMethod("onUseEntity", int.class, int.class, int.class),
                hand, entityId, count);
        return result instanceof Integer code ? code : 0;
    }

    public static boolean hasHudElements() {
        Object result = invoke(gameMethod("hasHudElements"), new Object[0]);
        return result instanceof Boolean present && present;
    }

    /** The HUD ops the elements queued, one per line; empty when nothing drew. */
    public static String drawHud(String layer, int width, int height) {
        Object result = invoke(gameMethod("drawHud", String.class, int.class, int.class),
                layer, width, height);
        return result instanceof String ops ? ops : "";
    }

    public static String hudLine() {
        Object line = invoke(gameMethod("hudLine"), new Object[0]);
        return line instanceof String text ? text : "";
    }

    /** {@code "C"} cancels, {@code "M<text>"} sends the new text; anything else sends unchanged. */
    public static String onChatSend(String message) {
        Object result = invoke(gameMethod("onChatSend", String.class), message);
        return result instanceof String text ? text : "K";
    }

    /** {@code "C"} hides the line, {@code "M<text>"} shows new text, {@code "K"} keeps it. */
    public static String onChatReceived(boolean system, boolean overlay, String chatType,
            String message, boolean hasPlayerMessage, String playerBody, boolean signed,
            long timestampMillis) {
        Object result = invoke(gameMethod("onChatReceived", boolean.class, boolean.class,
                String.class, String.class, boolean.class, String.class, boolean.class, long.class),
                system, overlay, chatType, message, hasPlayerMessage, playerBody, signed,
                timestampMillis);
        return result instanceof String text ? text : "K";
    }

    public static void onClientSetup() {
        invoke(gameMethod("onClientSetup"), new Object[0]);
        forwardFabricApi("onClientSetup");
    }

    public static void onClientStopping() {
        forwardFabricApi("onClientStopping");
    }

    public static void onClientLevelLoad(String dimension) {
        invoke(gameMethod("onClientLevelLoad", String.class), dimension);
        forwardFabricApi("onClientLevelLoad");
    }

    public static void onClientLevelUnload(String dimension) {
        invoke(gameMethod("onClientLevelUnload", String.class), dimension);
        forwardFabricApi("onClientLevelUnload");
    }

    /** Forwards a lifecycle hook to FerroFabric-API when a jar was configured. */
    private static void forwardFabricApi(String method) {
        String configured = System.getProperty("ferro.apiJar");
        if (configured == null || !Files.isRegularFile(Path.of(configured))) return;
        try {
            Class<?> api = Class.forName("dev.ferroloom.fabric.impl.FerroFabricApi", true, gameLoader());
            api.getMethod(method).invoke(null);
        } catch (ClassNotFoundException absent) {
            // No API jar: nothing to forward.
        } catch (ReflectiveOperationException | RuntimeException failure) {
            dev.ferroloom.api.FerroApi.log("fabric-api: " + method + " failed: " + failure);
        }
    }

    private static Method gameMethod(String name, Class<?>... parameters) {
        try {
            return Class.forName("dev.ferroloom.shim.GameBridge", true, gameLoader())
                    .getMethod(name, parameters);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("FerroLoom: GameBridge#" + name + " is missing", e);
        }
    }

    private static ClassLoader gameLoader() {
        ClassLoader loader = gameLoader;
        return loader != null ? loader : FerroBootstrap.class.getClassLoader();
    }

    private static Object invoke(Method method, Object... args) {
        try {
            return method.invoke(null, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String property(String key, String fallback) {
        String value = System.getProperty(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static void setDefault(String key, String value) {
        if (System.getProperty(key) == null) System.setProperty(key, value);
    }
}
