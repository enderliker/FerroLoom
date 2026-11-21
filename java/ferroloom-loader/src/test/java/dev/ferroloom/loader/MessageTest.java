package dev.ferroloom.loader;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class MessageTest {
    @Test
    void a_client_entrypoint_registers_message_listeners_the_bridge_calls() throws Exception {
        Path apiJar = Path.of(System.getProperty("ferro.testApiJar", ""));
        Assumptions.assumeTrue(Files.isRegularFile(apiJar), "build ../FerroFabric-API first");

        Path tmp = Files.createTempDirectory("fl-message");
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        TestMods.clientMessageJar(mods);
        System.setProperty("ferro.modsDir", mods.toString());
        System.setProperty("ferro.cacheDir", Files.createDirectories(tmp.resolve("cache")).toString());
        System.setProperty("ferro.shimDir",
                TestMods.stageShim(Files.createDirectories(tmp.resolve("shims"))).toString());
        System.setProperty("ferro.gameDir", tmp.toString());
        System.setProperty("ferro.apiJar", apiJar.toString());
        System.clearProperty("test.msg.seen");

        String report;
        try {
            report = FerroBootstrap.start();
        } finally {
            System.clearProperty("ferro.apiJar");
        }
        assertFalse(report.contains("FAILED"), report);

        assertEquals("C", FerroBootstrap.onChatSend("blocked"), report);
        assertEquals("Mfree", FerroBootstrap.onChatSend("free"), report);
        assertEquals("K", FerroBootstrap.onChatReceived(true, false, null, "hello", false, "", false, 0L));
        assertEquals("hello:false", System.getProperty("test.msg.seen"));
    }
}