package org.ywzj.rvp.tactical.registry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.resource.PathPackResources;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/**
 * 外部内容包发现：游戏目录下的 {@code rvp_tactical/} 文件夹（含 {@code data/}、{@code assets/}、{@code pack.mcmeta}）
 * 会作为普通资源包/数据包以最高优先级加载，与 ywzj 载具包同样是数据驱动的可编辑目录；
 * 但与载具包不同，它走原版资源栈（不经 {@code limitless_vehicle} 的载具包扫描），
 * 可覆盖模组内置的默认内容或追加新的 equipment / weapons / display / 模型与贴图。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EquipmentPackFinder {

    /** 游戏目录下的外部内容包文件夹名。 */
    public static final String EXTERNAL_PACK_DIR = "rvp_tactical";

    private EquipmentPackFinder() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        Path root = FMLPaths.GAMEDIR.get().resolve(EXTERNAL_PACK_DIR);
        if (!Files.isDirectory(root.resolve("data")) && !Files.isDirectory(root.resolve("assets"))) {
            return;
        }
        String packId = "rvp_tactical_pack_" + event.getPackType().name().toLowerCase(Locale.ROOT);
        event.addRepositorySource(consumer -> consumer.accept(Pack.readMetaAndCreate(
                packId,
                Component.literal("RVP Tactical Equipment Pack"),
                true,
                id -> new PathPackResources(id, false, root),
                event.getPackType(),
                Pack.Position.TOP,
                PackSource.BUILT_IN)));
    }
}
