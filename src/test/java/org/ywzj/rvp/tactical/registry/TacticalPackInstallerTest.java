package org.ywzj.rvp.tactical.registry;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TacticalPackInstallerTest {
    @Test
    void upgradeAddsFilesWithoutReplacingLocalWork(@TempDir Path root) throws Exception {
        Properties defaults = new Properties();
        String config = "display/equipment/example.json";
        String image = "textures/example.png";
        String old = "old\n";
        defaults.setProperty(config, "0".repeat(64) + "," + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(old.getBytes(StandardCharsets.UTF_8))));
        install(root, config, "old\r\n", defaults);
        install(root, config, "new", defaults);
        assertEquals("new", Files.readString(root.resolve(config)));
        Files.writeString(root.resolve(config), "custom");
        install(root, config, "new", defaults);
        assertEquals("custom", Files.readString(root.resolve(config)));
        install(root, image, "original", defaults);
        install(root, image, "update", defaults);
        assertEquals("original", Files.readString(root.resolve(image)));
        assertThrows(IOException.class, () -> install(root, "../outside", "data", defaults));
    }

    private static void install(Path root, String key, String text, Properties defaults) throws IOException {
        TacticalPackInstaller.installFile(root, key,
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), defaults);
    }
}
