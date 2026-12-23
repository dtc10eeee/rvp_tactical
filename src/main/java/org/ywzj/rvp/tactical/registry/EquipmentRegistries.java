package org.ywzj.rvp.tactical.registry;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.ywzj.vehicle.all.AllItems;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.entity.PlacedDeviceEntity;
import org.ywzj.rvp.tactical.item.BfmcArmorItem;
import org.ywzj.rvp.tactical.item.BfmcArmorSet;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.tactical.item.RemoteDetonatorItem;
import org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog;

public final class EquipmentRegistries {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TacticalEquipmentMod.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TacticalEquipmentMod.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TacticalEquipmentMod.MOD_ID);

    /** 自管放置设备实体（哨戒机枪/运动传感器/放置型 APS/医疗包/反炮兵雷达站）。 */
    public static final RegistryObject<EntityType<PlacedDeviceEntity>> PLACED_DEVICE = ENTITY_TYPES.register(
            "placed_device", () -> EntityType.Builder.<PlacedDeviceEntity>of(PlacedDeviceEntity::new, MobCategory.MISC)
                    .sized(0.8F, 0.8F).clientTrackingRange(8).updateInterval(10)
                    .build(new ResourceLocation(TacticalEquipmentMod.MOD_ID, "placed_device").toString()));

    /** BFMC 整身护甲：单件胸甲/头盔通过 SBM 骨骼渲染全套护甲。 */
    public static final Map<BfmcArmorSet, RegistryObject<BfmcArmorItem>> BFMC_ARMORS = registerBfmcArmors();

    /** 通用道具物品：定义 ID 存在物品栈 NBT，物品不按配置逐个注册。 */
    public static final RegistryObject<Item> EQUIPMENT = ITEMS.register("equipment",
            () -> new EquipmentItem(new Item.Properties().stacksTo(1)));

    /** C4 遥控起爆器：右键引爆自己名下最早投放的有效 C4。 */
    public static final RegistryObject<Item> C4_REMOTE = ITEMS.register("c4_remote",
            () -> new RemoteDetonatorItem(new Item.Properties().stacksTo(1)));

    /** 发射器弹药（背包消耗品）：装填时按发射器配置的 ammo_item 扣除。 */
    public static final RegistryObject<Item> AMMO_FIM92 = ITEMS.register("ammo_fim92",
            () -> new Item(new Item.Properties().stacksTo(8)));
    public static final RegistryObject<Item> AMMO_JAVELIN = ITEMS.register("ammo_javelin",
            () -> new Item(new Item.Properties().stacksTo(8)));

    /** 新发射器的背包弹药，消耗关系由各自的 ammo_item 指定。 */
    public static final RegistryObject<Item> AMMO_HVM2 = ITEMS.register("ammo_hvm2",
            () -> new Item(new Item.Properties().stacksTo(8)));
    /** 铁拳弹药独立计数。 */
    public static final RegistryObject<Item> AMMO_PZF3 = ITEMS.register("ammo_pzf3",
            () -> new Item(new Item.Properties().stacksTo(8)));

    /** 单兵指令制导弹药。 */
    public static final RegistryObject<Item> AMMO_SRAW = ITEMS.register("ammo_sraw",
            () -> new Item(new Item.Properties().stacksTo(8)));
    /** 轻型火箭弹药。 */
    public static final RegistryObject<Item> AMMO_M72A1 = ITEMS.register("ammo_m72a1",
            () -> new Item(new Item.Properties().stacksTo(8)));

    /** 视频制导弹药。 */
    public static final RegistryObject<Item> AMMO_G84 = ITEMS.register("ammo_g84",
            () -> new Item(new Item.Properties().stacksTo(8)));

    /** “RVP 战术道具”创造栏：列出遥控器与当前目录全部道具的预览栈；使用本模组的新版页签图标。 */
    public static final RegistryObject<CreativeModeTab> TACTICAL_TAB = TABS.register("tactical",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("tab.rvp_gadget.tactical"))
                    .icon(() -> AllItems.PLAIN_TEXTURE_ITEM.get().createInstance(
                            new ResourceLocation("rvp_gadget", "textures/gui/tab.png")))
                    .displayItems((params, output) -> {
                        output.accept(C4_REMOTE.get());
                        // 目录由服务端发布并同步到客户端；联机时客户端本地目录为空，不能直接读服务端目录单例。
                        EquipmentCreativeCatalog.entries().forEach(id -> {
                            ItemStack stack = new ItemStack(EQUIPMENT.get());
                            EquipmentStackData.write(stack, EquipmentStackData.preview(id));
                            output.accept(stack);
                        });
                        output.accept(AMMO_FIM92.get());
                        output.accept(AMMO_JAVELIN.get());
                        output.accept(AMMO_HVM2.get());
                        output.accept(AMMO_PZF3.get());
                        output.accept(AMMO_SRAW.get());
                        output.accept(AMMO_M72A1.get());
                        output.accept(AMMO_G84.get());
                        BFMC_ARMORS.values().forEach(armor -> output.accept(armor.get()));
                    })
                    .build());

    private static Map<BfmcArmorSet, RegistryObject<BfmcArmorItem>> registerBfmcArmors() {
        EnumMap<BfmcArmorSet, RegistryObject<BfmcArmorItem>> map = new EnumMap<>(BfmcArmorSet.class);
        for (BfmcArmorSet set : BfmcArmorSet.values()) {
            map.put(set, ITEMS.register(set.itemId(), () -> new BfmcArmorItem(set, new Item.Properties())));
        }
        return Collections.unmodifiableMap(map);
    }

    private EquipmentRegistries() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        TABS.register(modBus);
        ENTITY_TYPES.register(modBus);
    }
}
