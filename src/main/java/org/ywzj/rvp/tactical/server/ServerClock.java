package org.ywzj.rvp.tactical.server;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** 服务端统一时钟：跨维度共享的冷却与限时校验一律取主世界游戏刻。 */
final class ServerClock {

    private ServerClock() {}

    static long now(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return server == null ? level.getGameTime() : server.overworld().getGameTime();
    }
}
