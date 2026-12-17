package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** 发射器专用按键：Z 切倍率、X 切模式、N 热成像开关、R 装填（右键瞄准、左键发射沿用原版）。 */
public final class LauncherKeyMappings {

    public static final String CATEGORY = "key.categories.rvp_gadget";
    public static final KeyMapping ZOOM = new KeyMapping("key.rvp_gadget.zoom",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);
    public static final KeyMapping MODE = new KeyMapping("key.rvp_gadget.mode",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);
    public static final KeyMapping THERMAL = new KeyMapping("key.rvp_gadget.thermal",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY);
    public static final KeyMapping RELOAD = new KeyMapping("key.rvp_gadget.reload",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    private LauncherKeyMappings() {}

    static void discardClicks() {
        while (ZOOM.consumeClick()) {}
        while (MODE.consumeClick()) {}
        while (THERMAL.consumeClick()) {}
        while (RELOAD.consumeClick()) {}
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(ZOOM);
        event.register(MODE);
        event.register(THERMAL);
        event.register(RELOAD);
    }
}
