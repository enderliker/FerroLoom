package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class InteractionTest {
    @Test
    void a_client_entrypoint_registers_the_interaction_callbacks() throws Exception {
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-interact");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        TestMods.interactionJar(mods);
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
        assertFalse(report.contains("FAILED"), report);

        assertEquals(1, FerroBootstrap.onUseBlock(0, 3, 64, 0, 1, 0, 0, 1));
        assertEquals(0, FerroBootstrap.onUseBlock(0, 4, 64, 0, 1, 0, 0, 1));
        assertEquals(2, FerroBootstrap.onUseItem(0, 1));
        assertEquals(3, FerroBootstrap.onUseEntity(0, 7, 65));
    }
}