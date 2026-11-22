package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * One Knot per JVM, so a resolution failure needs its own test class: Gradle forks per class and
 * another {@code FerroBootstrap.start} in the same JVM would fail with "Duplicate setLauncher".
 */
class GatedModuleTest {
    @Test
    void a_gated_module_fails_resolution_by_name() throws Exception {
        String source = """
                package needsscreen;
                public final class Entry implements net.fabricmc.api.ClientModInitializer {
                    @Override public void onInitializeClient() {
                    }
                }
                """;
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-gated");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        TestMods.jar(mods, "needsscreen", "needsscreen.Entry", source,
                Map.of("client", "needsscreen.Entry"), null, "\"fabric-screen-api-v1\":\"*\"");
        System.setProperty("ferro.modsDir", mods.toString());
        System.setProperty("ferro.cacheDir", Files.createDirectories(tmp.resolve("cache")).toString());
        System.setProperty("ferro.shimDir",
                TestMods.stageShim(Files.createDirectories(tmp.resolve("shims"))).toString());
        System.setProperty("ferro.gameDir", tmp.toString());
        System.setProperty("ferro.apiJar", apiJar.toString());

        try {
            RuntimeException failure = assertThrows(RuntimeException.class, FerroBootstrap::start);
            String text = describe(failure);
            assertTrue(text.contains("fabric-screen-api-v1"),
                    "the failure must name the gated module: " + text);
        } finally {
            System.clearProperty("ferro.apiJar");
        }
    }

    private static String describe(Throwable failure) {
        StringBuilder text = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            text.append(cause.getMessage()).append('\n');
        }
        return text.toString();
    }
}