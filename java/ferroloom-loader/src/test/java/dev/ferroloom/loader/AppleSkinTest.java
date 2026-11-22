package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * The Task 9 real-mod smoke, kept as a test: it runs the unmodified AppleSkin jar through the
 * loader when {@code -Dferro.appleSkinJar=<path>} names it.
 *
 * <p>AppleSkin is <b>not</b> a base-tier mod: both entrypoints call
 * {@code fabric-networking-api-v1} (its sync handler registers a payload type), and its HUD is
 * drawn by mixins into {@code Gui.extractFood}/{@code extractHearts}, which no Java HUD call site
 * runs in a Rust-rendered HUD. The test therefore pins the gate: the jar is discovered and its
 * refusal names the missing networking class, rather than failing silently.
 */
class AppleSkinTest {
    @Test
    void the_unmodified_appleskin_jar_is_discovered_and_refused_by_the_networking_gate()
            throws Exception {
        Path jar = Path.of(System.getProperty("ferro.appleSkinJar",
                System.getenv().getOrDefault("FERRO_APPLESKIN_JAR", "")));
        Assumptions.assumeTrue(Files.isRegularFile(jar), "set -Dferro.appleSkinJar to the jar");
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-appleskin");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        Files.copy(jar, mods.resolve("appleskin.jar"), StandardCopyOption.REPLACE_EXISTING);
        System.setProperty("ferro.modsDir", mods.toString());
        System.setProperty("ferro.cacheDir", Files.createDirectories(tmp.resolve("cache")).toString());
        System.setProperty("ferro.shimDir",
                TestMods.stageShim(Files.createDirectories(tmp.resolve("shims"))).toString());
        System.setProperty("ferro.gameDir", tmp.toString());
        System.setProperty("ferro.apiJar", apiJar.toString());

        String report;
        try {
            report = FerroBootstrap.start();
        } finally {
            System.clearProperty("ferro.apiJar");
        }

        assertTrue(report.contains("appleskin"), report);
        assertTrue(report.contains("networking/v1/PayloadTypeRegistry")
                || report.contains("fabric-networking-api-v1"),
                "the refusal must name the gated surface: " + report);
    }
}