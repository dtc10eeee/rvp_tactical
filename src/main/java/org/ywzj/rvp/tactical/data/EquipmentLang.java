package org.ywzj.rvp.tactical.data;

import net.minecraft.resources.ResourceLocation;

/** 道具名称的语言键：{@code equipment.<namespace>.<path>}，路径斜杠映射为点。 */
public final class EquipmentLang {

    private EquipmentLang() {}

    public static String key(ResourceLocation definitionId) {
        return "equipment." + definitionId.getNamespace() + "." + definitionId.getPath().replace('/', '.');
    }
}
