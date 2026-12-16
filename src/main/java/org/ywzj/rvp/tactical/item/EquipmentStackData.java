package org.ywzj.rvp.tactical.item;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 物品栈上的道具实例标识，保存在物品栈 NBT 的 {@code rvp_tactical} 子项下。
 *
 * <p>字段：{@code format} 格式号（当前 1）、{@code definition} 定义完整 ID、
 * {@code instance} 服务端发放时分配的实例 UUID、{@code revision} 实例修订号。
 * 预览模板只有 {@code definition}，{@code instance} 缺失时表示尚未转成实物。</p>
 */
public record EquipmentStackData(ResourceLocation definition, @Nullable UUID instance, int revision) {

    public static final int FORMAT = 1;
    public static final String ROOT_TAG = "rvp_tactical";
    private static final String KEY_FORMAT = "format";
    private static final String KEY_DEFINITION = "definition";
    private static final String KEY_INSTANCE = "instance";
    private static final String KEY_REVISION = "revision";

    public EquipmentStackData {
        if (definition == null) {
            throw new IllegalArgumentException("definition 不能为空");
        }
        if (instance == null && revision != 0) {
            throw new IllegalArgumentException("预览模板的 revision 必须为 0");
        }
        if (instance != null && revision < 1) {
            throw new IllegalArgumentException("实物实例的 revision 必须 >= 1");
        }
    }

    /** 仅带定义 ID 的陈列预览；实例 UUID 必须由服务端分配。 */
    public static EquipmentStackData preview(ResourceLocation definition) {
        return new EquipmentStackData(definition, null, 0);
    }

    public boolean isPreview() {
        return instance == null;
    }

    public CompoundTag write() {
        CompoundTag root = new CompoundTag();
        root.putInt(KEY_FORMAT, FORMAT);
        root.putString(KEY_DEFINITION, definition.toString());
        if (instance != null) {
            root.putUUID(KEY_INSTANCE, instance);
        }
        root.putInt(KEY_REVISION, revision);
        return root;
    }

    /** 读取物品栈上的道具实例标识；格式号不符或字段缺失时返回空。 */
    public static Optional<EquipmentStackData> read(ItemStack stack) {
        CompoundTag stackTag = stack.getTag();
        if (stackTag == null || !stackTag.contains(ROOT_TAG, 10)) {
            return Optional.empty();
        }
        return read(stackTag.getCompound(ROOT_TAG));
    }

    public static Optional<EquipmentStackData> read(CompoundTag root) {
        if (root.getInt(KEY_FORMAT) != FORMAT || !root.contains(KEY_DEFINITION, 8)) {
            return Optional.empty();
        }
        ResourceLocation definition = ResourceLocation.tryParse(root.getString(KEY_DEFINITION));
        if (definition == null) {
            return Optional.empty();
        }
        UUID instance = root.hasUUID(KEY_INSTANCE) ? root.getUUID(KEY_INSTANCE) : null;
        int revision = root.getInt(KEY_REVISION);
        if (instance == null && revision != 0 || instance != null && revision < 1) {
            return Optional.empty();
        }
        return Optional.of(new EquipmentStackData(definition, instance, revision));
    }

    public static Optional<ResourceLocation> readDefinitionId(ItemStack stack) {
        return read(stack).map(EquipmentStackData::definition);
    }

    /** 覆盖写入物品栈的 {@code rvp_tactical} 子项。 */
    public static void write(ItemStack stack, EquipmentStackData data) {
        stack.getOrCreateTag().put(ROOT_TAG, data.write());
    }
}
