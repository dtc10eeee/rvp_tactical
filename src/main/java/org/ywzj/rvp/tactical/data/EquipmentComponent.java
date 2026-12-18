package org.ywzj.rvp.tactical.data;

/** 自管设备组件（放置型设备与直接使用型消耗品共用；C4 与反坦克地雷仍为 RVP 原生弹体）。 */
public sealed interface EquipmentComponent
        permits EquipmentComponent.Pulse, EquipmentComponent.Recover, EquipmentComponent.RespawnPoint,
        EquipmentComponent.SentryGun, EquipmentComponent.MotionSensor, EquipmentComponent.PlacedAps,
        EquipmentComponent.Medical, EquipmentComponent.CounterBatteryRadar {

    String id();

    String type();

    /** 是否为设备行为组件（非灯光/回收/重生点等辅助组件）。 */
    default boolean isBehavior() {
        return this instanceof SentryGun || this instanceof MotionSensor || this instanceof PlacedAps
                || this instanceof Medical || this instanceof CounterBatteryRadar;
    }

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

    /**
     * 哨戒机枪：自动索敌非友方目标并射击（LOS 可选）。
     * {@code range} 索敌/射程上限（格），{@code minRange} 最小交战距离，{@code fireIntervalTicks} 射击间隔，
     * {@code damage} 单发伤害；目前为命中即伤基底，后续可切换为 RVP 武器弹体。
     */
    record SentryGun(String id, double range, int fireIntervalTicks, double damage, double minRange,
                     boolean targetLiving, boolean targetVehicles, boolean requireLineOfSight) implements EquipmentComponent {
        @Override
        public String type() {
            return "sentry_gun";
        }
    }

    /**
     * 运动传感器：周期扫描范围内移动中的生物/载具，触发时提醒放置者同阵营在线玩家。
     * {@code minSpeed} 单位 格/刻；{@code hostileOnly} 为 true 时忽略同阵营目标。
     */
    record MotionSensor(String id, double range, int scanIntervalTicks, double minSpeed,
                        boolean detectLiving, boolean detectVehicles, boolean hostileOnly,
                        int alertCooldownTicks) implements EquipmentComponent {
        @Override
        public String type() {
            return "motion_sensor";
        }
    }

    /**
     * 放置型主动防护系统（复用 RVP APS 的来袭角/探测/拦截语义）：
     * {@code detectRadius} 探测半径，{@code interceptRadius} 拦截半径，{@code ammoMax} 备弹，
     * {@code reloadTicks} 单发补弹刻数，{@code cooldownTicks} 拦截后冷却，{@code approachAngleDeg} 来袭角上限。
     */
    record PlacedAps(String id, double detectRadius, double interceptRadius, int cooldownTicks,
                     int ammoMax, int reloadTicks, double approachAngleDeg) implements EquipmentComponent {
        @Override
        public String type() {
            return "placed_aps";
        }
    }

    /**
     * 医疗包：{@code healAmount} 单次治疗量（生命值），{@code uses} 放置型剩余使用次数（直接使用型忽略），
     * {@code reuseCooldownTicks} 同一放置型医疗包的再次使用冷却。
     */
    record Medical(String id, double healAmount, int uses, int reuseCooldownTicks) implements EquipmentComponent {
        @Override
        public String type() {
            return "medical";
        }
    }

    /**
     * 反炮兵雷达站：监视范围内离地不低于 {@code minAltitude} 格的非同阵营载具，
     * 当其以 ≥{@code minCaliber} 毫米机枪射击或发射火箭/导弹时，为放置者同阵营玩家标记
     * {@code markDurationTicks} 刻的固定危险点，触发后冷却 {@code cooldownTicks} 刻。
     */
    record CounterBatteryRadar(String id, double range, double minAltitude, double minCaliber,
                               int markDurationTicks, int cooldownTicks) implements EquipmentComponent {
        @Override
        public String type() {
            return "counter_battery_radar";
        }
    }
}
