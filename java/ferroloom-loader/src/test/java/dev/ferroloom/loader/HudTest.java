package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class HudTest {
    @Test
    void a_client_entrypoint_registers_a_hud_element_the_bridge_draws() throws Exception {
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-hud");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        TestMods.hudElementJar(mods);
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

        assertTrue(FerroBootstrap.hasHudElements());
        String ops = FerroBootstrap.drawHud("ferroloom:hud", 320, 240);
        assertTrue(ops.contains("FILL\t1\t2\t10\t5\t"), ops);
        assertTrue(ops.contains("TEXT\t3\t3\t4294967295\ttrue\thud"), ops);
    }
}