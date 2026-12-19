package org.ywzj.rvp.tactical.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LauncherTooltipsTest {

    @Test
    void launcherDescriptionsExist() throws IOException {
        String zh = Files.readString(Path.of("rvp_gadget/assets/rvp_gadget/lang/zh_cn.json"));
        String en = Files.readString(Path.of("rvp_gadget/assets/rvp_gadget/lang/en_us.json"));
        for (String id : new String[]{"fim92", "javelin", "pzf3", "m72a1", "sraw", "g84", "hvm2"}) {
            String key = "\"tooltip.rvp_gadget." + id + ".desc\"";
            assertTrue(zh.contains(key), "zh_cn missing " + key);
            assertTrue(en.contains(key), "en_us missing " + key);
        }
        assertTrue(zh.contains("\"tooltip.rvp_gadget.label.gravity\""));
        assertTrue(zh.contains("\"tooltip.rvp_gadget.label.stage2_decay\""));
    }

    @Test
    void srawGuidanceAngle() throws IOException {
        String json = Files.readString(Path.of("rvp_gadget/data/rvp_gadget/weapons/sraw_round.json"));
        assertTrue(json.contains("\"max_guidance_angle\": 80"));
    }
}
