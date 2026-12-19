package org.ywzj.rvp.tactical.server;

import net.minecraftforge.common.ForgeConfigSpec;

/** 服务端玩法规格（config/rvp_gadget-common.toml）；仅在服务端读取，客户端不施加限制。 */
public final class TacticalConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.IntValue MAX_C4_PER_PLAYER;
    public static final ForgeConfigSpec.IntValue MAX_MINES_PER_PLAYER;
    public static final ForgeConfigSpec.BooleanValue C4_EXPLODE_ON_OWNER_DEATH;
    public static final ForgeConfigSpec.BooleanValue MINE_EXPLODE_ON_OWNER_DEATH;

    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.comment("单兵爆炸物放置上限与释放者死亡行为（仅服务端生效）").push("placement");
        MAX_C4_PER_PLAYER = BUILDER
                .comment("每名玩家同时存在的 C4 上限，0 表示不限制；超出时最早放置的 C4 直接消失。地雷与 C4 分开计数。")
                .defineInRange("max_c4_per_player", 3, 0, 64);
        MAX_MINES_PER_PLAYER = BUILDER
                .comment("每名玩家同时存在的地雷上限，0 表示不限制；超出时最早放置的地雷直接消失。地雷与 C4 分开计数。")
                .defineInRange("max_mines_per_player", 3, 0, 64);
        C4_EXPLODE_ON_OWNER_DEATH = BUILDER
                .comment("C4 放置者死亡时：true 引爆，false 直接消失。")
                .define("c4_explode_on_owner_death", false);
        MINE_EXPLODE_ON_OWNER_DEATH = BUILDER
                .comment("地雷放置者死亡时：true 引爆，false 直接消失。")
                .define("mine_explode_on_owner_death", false);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    private TacticalConfig() {}

    public static int maxC4PerPlayer() {
        return MAX_C4_PER_PLAYER.get();
    }

    public static int maxMinesPerPlayer() {
        return MAX_MINES_PER_PLAYER.get();
    }

    public static boolean c4ExplodeOnOwnerDeath() {
        return C4_EXPLODE_ON_OWNER_DEATH.get();
    }

    public static boolean mineExplodeOnOwnerDeath() {
        return MINE_EXPLODE_ON_OWNER_DEATH.get();
    }
}
