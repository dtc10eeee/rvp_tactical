package org.ywzj.rvp.tactical.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.ywzj.rvp.tactical.data.LauncherSpec;

/** 发射器物品栈 NBT：装填状态与当前发射模式（服务端权威，客户端通过 S2CLauncherState 同步）。 */
public final class LauncherStackData {

    private static final String ROOT = "rvp_gadget_launcher";
    private static final String KEY_LOADED = "loaded";
    private static final String KEY_MODE = "mode";

    private LauncherStackData() {}

    public static boolean isLoaded(ItemStack stack) {
        CompoundTag tag = stack.getTagElement(ROOT);
        return tag == null || !tag.contains(KEY_LOADED) || tag.getBoolean(KEY_LOADED);
    }

    public static void setLoaded(ItemStack stack, boolean loaded) {
        stack.getOrCreateTagElement(ROOT).putBoolean(KEY_LOADED, loaded);
    }

    public static String getMode(ItemStack stack, LauncherSpec spec) {
        CompoundTag tag = stack.getTagElement(ROOT);
        String mode = tag == null ? null : tag.getString(KEY_MODE);
        if (mode != null && spec.mode(mode) != null) {
            return mode;
        }
        return spec.defaultMode();
    }

    public static void setMode(ItemStack stack, String mode) {
        stack.getOrCreateTagElement(ROOT).putString(KEY_MODE, mode);
    }
}
