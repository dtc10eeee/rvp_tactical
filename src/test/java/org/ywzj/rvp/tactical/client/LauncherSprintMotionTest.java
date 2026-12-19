package org.ywzj.rvp.tactical.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.ywzj.rvp.tactical.data.DisplayCodec;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;

import static org.junit.jupiter.api.Assertions.*;

class LauncherSprintMotionTest {
    private static EquipmentDisplay display(String id) throws Exception {
        return DisplayCodec.decode(id, Files.readString(Path.of(
                "rvp_gadget/assets/rvp_gadget/display/equipment", id + ".json")));
    }

    @Test
    void launchersHaveDistinctRoundTrippableMotion() throws Exception {
        var poses = new HashSet<LauncherSprintMotion.Offset>();
        for (String id : new String[]{"javelin", "fim92", "hvm2", "m72a1", "sraw", "pzf3", "g84"}) {
            var d = display(id);
            assertEquals(d, DisplayCodec.decode(id, DisplayCodec.encode(d).toString()));
            var motion = new LauncherSprintMotion();
            for (int i = 0; i < 5; i++) motion.tick(true, true, .28);
            var pose = motion.sample(d, 1);
            assertTrue(pose.y() < 0 && pose.pitch() < 0, id);
            assertTrue(poses.add(pose), id);
            assertNotEquals(pose, motion.sample(d, .5F));
            // 循环过零时，下一刻首帧必须与上一刻末帧连续。
            for (int i = 0; i < 100; i++) {
                motion.tick(true, true, .28);
                assertEquals(pose.x(), motion.sample(d, 0).x(), 1e-9);
                assertEquals(pose.yaw(), motion.sample(d, 0).yaw(), 1e-9);
                pose = motion.sample(d, 1);
            }
        }
    }

    @Test
    void sprintRequiresTravelAndYieldsToOtherActions() throws Exception {
        var motion = new LauncherSprintMotion();
        var d = display("m72a1");
        motion.tick(true, true, 0);
        motion.tick(false, true, .28);
        assertEquals(LauncherSprintMotion.REST, motion.sample(d, 1));
        for (int i = 0; i < 5; i++) motion.tick(true, true, .28);
        var full = motion.sample(d, 1);
        motion.tick(true, false, .28);
        assertEquals(full.yaw() * .5, motion.sample(d, 1).yaw(), 1e-9);
        motion.tick(true, false, .28);
        assertEquals(0, motion.sample(d, 1).yaw(), 1e-9);
        for (int i = 0; i < 5; i++) motion.tick(true, true, .28);
        for (int i = 0; i < 4; i++) motion.tick(false, true, 0);
        assertEquals(0, motion.sample(d, 1).pitch(), 1e-9);
        motion.tick(true, true, .28);
        assertEquals(LauncherSprintMotion.REST, motion.sample(display("c4"), 1));
        motion.reset();
        assertEquals(LauncherSprintMotion.REST, motion.sample(d, .5F));
    }

    @Test
    void phaseFollowsTravelInsteadOfFrameRate() throws Exception {
        var d = display("javelin");
        var a = new LauncherSprintMotion();
        var b = new LauncherSprintMotion();
        for (int i = 0; i < 10; i++) {
            a.tick(true, true, .3);
            for (int frame = 0; frame < 12; ++frame) a.sample(d, frame / 12F);
            b.tick(true, true, .15);
            b.tick(true, true, .15);
        }
        assertEquals(a.sample(d, 1).x(), b.sample(d, 1).x(), 1e-9);
        assertEquals(a.sample(d, 1).pitch(), b.sample(d, 1).pitch(), 1e-9);
    }
}
