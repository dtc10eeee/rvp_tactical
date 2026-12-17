package org.ywzj.rvp.tactical.data;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 一份道具定义（服务端按定义代次只读共享，不保存当前持有者、计时器或动作）。
 *
 * <p>原生分支（{@code rvpWeapon != null}）把实体交给 RVP；自管分支（{@code components} 非空）
 * 由附属自己管理部署实体。二者互斥。</p>
 */
public record EquipmentDefinition(
        ResourceLocation id,
        EquipmentKind kind,
        int cooldownTicks,
        @Nullable ThrowSpec throwSpec,
        @Nullable ResourceLocation rvpWeapon,
        @Nullable Integer lifetimeTicks,
        List<EquipmentComponent> components,
        @Nullable ResourceLocation structureModel) {

    public static final int SCHEMA_VERSION = 1;

    public EquipmentDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        components = components == null ? List.of() : List.copyOf(components);
        boolean nativeRef = rvpWeapon != null;
        if (nativeRef != components.isEmpty()) {
            throw new IllegalArgumentException("原生引用与自管组件必须二选一");
        }
        if (nativeRef && lifetimeTicks != null) {
            throw new IllegalArgumentException("原生引用不得携带 lifetime_ticks");
        }
        if (!nativeRef && lifetimeTicks == null) {
            throw new IllegalArgumentException("自管设备必须携带 lifetime_ticks");
        }
        if (kind == EquipmentKind.THROWABLE && throwSpec == null) {
            throw new IllegalArgumentException("投掷式必须携带 throw");
        }
        if (kind == EquipmentKind.PLACEABLE && throwSpec != null) {
            throw new IllegalArgumentException("放置式禁止 throw");
        }
    }

    public boolean isNative() {
        return rvpWeapon != null;
    }
}
