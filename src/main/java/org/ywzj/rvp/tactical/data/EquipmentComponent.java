package org.ywzj.rvp.tactical.data;

/** 自管设备组件（仅用于后续自管设备夹具，首期不承载 C4 与反坦克地雷）。 */
public sealed interface EquipmentComponent
        permits EquipmentComponent.Pulse, EquipmentComponent.Recover, EquipmentComponent.RespawnPoint {

    String id();

    String type();

    /** 周期灯光：每 periodTicks 亮 onTicks。 */
    record Pulse(String id, int periodTicks, int onTicks) implements EquipmentComponent {
        @Override
        public String type() {
            return "pulse";
        }
    }

    /** 所有者回收。 */
    record Recover(String id, Access access) implements EquipmentComponent {
        @Override
        public String type() {
            return "recover";
        }

        public enum Access {
            OWNER("owner");

            private final String jsonName;

            Access(String jsonName) {
                this.jsonName = jsonName;
            }

            public String jsonName() {
                return jsonName;
            }

            public static Access fromJson(String raw) {
                for (Access value : values()) {
                    if (value.jsonName.equals(raw)) {
                        return value;
                    }
                }
                return null;
            }
        }
    }

    /** 后续重生信标候选点（BFMC 受管对局才可用，结构有效不代表上游支持）。 */
    record RespawnPoint(String id, Audience audience, int uses, boolean surviveOwnerDeath) implements EquipmentComponent {
        @Override
        public String type() {
            return "respawn_point";
        }

        public enum Audience {
            OWNER("owner"),
            OWNER_OR_SQUAD("owner_or_squad");

            private final String jsonName;

            Audience(String jsonName) {
                this.jsonName = jsonName;
            }

            public String jsonName() {
                return jsonName;
            }

            public static Audience fromJson(String raw) {
                for (Audience value : values()) {
                    if (value.jsonName.equals(raw)) {
                        return value;
                    }
                }
                return null;
            }
        }
    }
}
