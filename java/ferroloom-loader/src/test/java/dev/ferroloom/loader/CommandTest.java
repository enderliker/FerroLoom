package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class CommandTest {
    @Test
    void a_client_entrypoint_registers_a_brigadier_command_the_bridge_lists_and_runs() throws Exception {
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-command");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        TestMods.commandJar(mods);
        System.setProperty("ferro.modsDir", mods.toString());
        System.setProperty("ferro.cacheDir", Files.createDirectories(tmp.resolve("cache")).toString());
        System.setProperty("ferro.shimDir",
                TestMods.stageShim(Files.createDirectories(tmp.resolve("shims"))).toString());
        System.setProperty("ferro.gameDir", tmp.toString());
        System.setProperty("ferro.apiJar", apiJar.toString());
        System.clearProperty("test.command.ran");

        String report;
        try {
            report = FerroBootstrap.start();
        } finally {
            System.clearProperty("ferro.apiJar");
        }
        assertFalse(report.contains("FAILED"), report);

        assertTrue(FerroBootstrap.clientCommandUsages().contains("base test"),
                FerroBootstrap.clientCommandUsages());
        assertTrue(FerroBootstrap.onClientCommand("base test"));
        assertEquals("1", System.getProperty("test.command.ran"));
    }
}