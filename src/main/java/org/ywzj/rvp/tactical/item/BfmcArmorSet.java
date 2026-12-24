package org.ywzj.rvp.tactical.item;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/** BFMC 护甲套装的资源与槽位定义；模型均按 SBM 的 armor* 骨骼命名烘焙。 */
public enum BfmcArmorSet {
    CN_ASSAULT("cn_assault", ArmorItem.Type.CHESTPLATE),
    CN_ASSAULT_NAVAL("cn_assault_naval", ArmorItem.Type.CHESTPLATE),
    CN_ASSAULT_URBAN_AIRBONE("cn_assault_urban_airbone", ArmorItem.Type.CHESTPLATE),
    CN_ENGINEER("cn_engineer", ArmorItem.Type.CHESTPLATE),
    CN_RECON("cn_recon", ArmorItem.Type.CHESTPLATE),
    CN_RECON_HEAD("cn_recon_head", ArmorItem.Type.HELMET),
    CN_RECON_NAVAL("cn_recon_naval", ArmorItem.Type.CHESTPLATE),
    CN_SUPPORT("cn_support", ArmorItem.Type.CHESTPLATE),
    US_ASSAULT("us_assault", ArmorItem.Type.CHESTPLATE),
    US_ENGINEER("us_engineer", ArmorItem.Type.CHESTPLATE),
    US_RECON("us_recon", ArmorItem.Type.CHESTPLATE),
    US_SUPPORT("us_support", ArmorItem.Type.CHESTPLATE),
    /** RGF 突击兵军服复用 US_Assault 模型，仅替换贴图。 */
    RU_ASSAULT("ru_assault", "us_assault", ArmorItem.Type.CHESTPLATE);

    private final String textureName;
    private final String modelName;
    private final ArmorItem.Type armorType;
    private final ResourceLocation modelId;
    private final ResourceLocation texture;
    private final String itemId;

    BfmcArmorSet(String textureName, ArmorItem.Type armorType) {
        this(textureName, textureName, armorType);
    }

    BfmcArmorSet(String textureName, String modelName, ArmorItem.Type armorType) {
        this.textureName = textureName;
        this.modelName = modelName;
        this.armorType = armorType;
        this.modelId = new ResourceLocation(TacticalEquipmentMod.MOD_ID, "armor/" + modelName);
        this.texture = new ResourceLocation(TacticalEquipmentMod.MOD_ID, "textures/bedrock/armor/" + textureName + ".png");
        this.itemId = "armor_" + textureName;
    }

    public String modelName() {
        return modelName;
    }

    public ArmorItem.Type armorType() {
        return armorType;
    }

    public ResourceLocation modelId() {
        return modelId;
    }

    public ResourceLocation texture() {
        return texture;
    }

    public String itemId() {
        return itemId;
    }
}
