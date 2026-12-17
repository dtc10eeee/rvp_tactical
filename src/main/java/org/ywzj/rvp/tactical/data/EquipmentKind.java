package org.ywzj.rvp.tactical.data;

/** 道具交互入口类型。 */
public enum EquipmentKind {
    THROWABLE("throwable"),
    PLACEABLE("placeable"),
    LAUNCHER("launcher");

    private final String jsonName;

    EquipmentKind(String jsonName) {
        this.jsonName = jsonName;
    }

    public String jsonName() {
        return jsonName;
    }

    /** 按 JSON 名称解析；未知名称返回 null。 */
    public static EquipmentKind fromJson(String raw) {
        for (EquipmentKind kind : values()) {
            if (kind.jsonName.equals(raw)) {
                return kind;
            }
        }
        return null;
    }
}
