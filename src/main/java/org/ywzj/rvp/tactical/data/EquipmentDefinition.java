package org.ywzj.rvp.tactical.data;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 一份道具定义（服务端按定义代次只读共享，不保存当前持有者、计时器或动作）。
 *
 * <p>原生分支（{@code rvpWeapon != null}）把实体交给 RVP；自管分支（{@code components} 非空）
 * 由附属自己管理部署实体。二者互斥。发射器属于原生分支，额外携带 {@code launcher} 配置。</p>
 */
public record EquipmentDefinition(
        ResourceLocation id,
        EquipmentKind kind,
        int cooldownTicks,
        @Nullable ThrowSpec throwSpec,
        @Nullable ResourceLocation rvpWeapon,
        @Nullable Integer lifetimeTicks,
        List<EquipmentComponent> components,
        @Nullable ResourceLocation structureModel,
        @Nullable LauncherSpec launcher,
        boolean hidden) {

    public static final int SCHEMA_VERSION = 1;

    public EquipmentDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        components = components == null ? List.of() : List.copyOf(components);
        boolean nativeRef = rvpWeapon != null;
        boolean selfManagedKind = kind == EquipmentKind.DEVICE || kind == EquipmentKind.CONSUMABLE;
        if (nativeRef != components.isEmpty()) {
            throw new IllegalArgumentException("原生引用与自管组件必须二选一");
        }
        if (selfManagedKind && nativeRef) {
            throw new IllegalArgumentException("自管设备/消耗品不得引用 RVP 武器");
        }
        if (nativeRef && lifetimeTicks != null) {
            throw new IllegalArgumentException("原生引用不得携带 lifetime_ticks");
        }
        if (!nativeRef && lifetimeTicks == null && kind != EquipmentKind.CONSUMABLE) {
            throw new IllegalArgumentException("自管设备必须携带 lifetime_ticks");
        }
        if (kind == EquipmentKind.THROWABLE && throwSpec == null) {
            throw new IllegalArgumentException("投掷式必须携带 throw");
        }
        if ((kind == EquipmentKind.PLACEABLE || kind == EquipmentKind.LAUNCHER || selfManagedKind)
                && throwSpec != null) {
            throw new IllegalArgumentException("该入口类型禁止 throw");
        }
        if (kind == EquipmentKind.DEVICE && components.stream().noneMatch(EquipmentComponent::isBehavior)) {
            throw new IllegalArgumentException("放置设备必须至少包含一个行为组件");
        }
        if (kind == EquipmentKind.CONSUMABLE && components.stream()
                .noneMatch(component -> component instanceof EquipmentComponent.Medical)) {
            throw new IllegalArgumentException("直接使用型消耗品必须包含 medical 组件");
        }
        if (kind == EquipmentKind.LAUNCHER) {
            if (!nativeRef || launcher == null) {
                throw new IllegalArgumentException("发射器必须是携带 launcher 配置的原生定义");
            }
            if (throwSpec != null) {
                throw new IllegalArgumentException("发射器禁止 throw");
            }
        } else if (launcher != null) {
            throw new IllegalArgumentException("非发射器禁止携带 launcher");
        }
    }

    /** 旧构造兼容：不带 launcher，默认不在创造栏隐藏。 */
    public EquipmentDefinition(ResourceLocation id, EquipmentKind kind, int cooldownTicks,
                               @Nullable ThrowSpec throwSpec, @Nullable ResourceLocation rvpWeapon,
                               @Nullable Integer lifetimeTicks, List<EquipmentComponent> components,
                               @Nullable ResourceLocation structureModel) {
        this(id, kind, cooldownTicks, throwSpec, rvpWeapon, lifetimeTicks, components, structureModel, null, false);
    }

    /** 旧构造兼容：不带 hidden 字段。 */
    public EquipmentDefinition(ResourceLocation id, EquipmentKind kind, int cooldownTicks,
                               @Nullable ThrowSpec throwSpec, @Nullable ResourceLocation rvpWeapon,
                               @Nullable Integer lifetimeTicks, List<EquipmentComponent> components,
                               @Nullable ResourceLocation structureModel, @Nullable LauncherSpec launcher) {
        this(id, kind, cooldownTicks, throwSpec, rvpWeapon, lifetimeTicks, components, structureModel, launcher, false);
    }

    public boolean isNative() {
        return rvpWeapon != null;
    }

    public boolean isLauncher() {
        return kind == EquipmentKind.LAUNCHER;
    }
}
