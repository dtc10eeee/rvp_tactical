package org.ywzj.rvp.tactical.data;

/** 道具交互入口类型。 */
public enum EquipmentKind {
    THROWABLE("throwable"),
    PLACEABLE("placeable"),
    LAUNCHER("launcher"),
    /** 自管放置设备：不生成 RVP 弹药实体，由本模组放置实体承载行为（哨戒机枪、运动传感器、放置型 APS、医疗包、反炮兵雷达）。 */
    DEVICE("device"),
    /** 直接使用型消耗品（直接使用型医疗包）。 */
    CONSUMABLE("consumable");

    private final String jsonName;

    EquipmentKind(String jsonName) {
        this.jsonName = jsonName;
    }

    public String jsonName() {
        return jsonName;
    }

    public boolean isDevice() {
        return this == DEVICE;
    }

    public boolean isConsumable() {
        return this == CONSUMABLE;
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
