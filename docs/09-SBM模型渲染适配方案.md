# 09　SBM 模型渲染适配方案

[返回总览](README.md) · [内容包规范](07-内容包规范与JSON设计.md) · [测试与验收](11-测试与验收方案.md)

**首期交接点。** C4 和反坦克地雷在手中、物品栏和掉落物形态下由附属绘制。交接后原生实体全部由 RVP 绘制，附属不叠加同一物体的模型。下文自管部署实体与测试夹具只验证后续扩展。

**对附属自行绘制的对象建议共用一条绘制链。** 手持物、物品栏、掉落物和部署实体用同一份 RVP 烘焙定义，各自使用独立的 SBM 姿态。首版无需修改本体或 RVP，无需新增 Mixin、GeckoLib、网格解析器或 GPU 缓存。RVP 的共享静态网格加速有明确适用条件，不能把手持与 GUI 的帧率收益当成既有保证。

以下是静态核查与设计。文中带 `Equipment` 的四个渲染类均为拟新增，尚未启动客户端、专用服或测量帧时间。

## 1. 证据基线

- 下文 `V/` 指 `ywzj_vehicle/src/main/java/org/ywzj/vehicle/`，`R/` 指 `ywzj_rvp/src/main/java/org/ywzj/rvp/`。SBM 包前缀为 `com.github.mcmodderanchor.simplebedrockmodel.`。Java 引用按源码行，SBM 字节码按类、方法和方法内偏移。两侧 `gradle.properties` 分别见本体 20、38 行和 RVP 19、57 行，均为 Forge 47.4.13，本体 0.6.3，RVP 0.1.3_0.6.3。
- `ywzj_vehicle/build.gradle:139–146` 和 `ywzj_rvp/build.gradle:201–205` 均引入 `com.github.mcmodderanchor:simplebedrockmodel:2.6.0-forge-mc1.20.1`，也均声明 `compileOnly` 的 MAE 1.1.2。实读 RVP 的 `libs/ywzj_vehicle-1.20.1-0.6.3-all.jar` 和 `build/libs/ywzj_rvp-1.20.1-0.1.3_0.6.3-all.jar`，两者 `META-INF/jarjar/simplebedrockmodel-2.6.0-forge-mc1.20.1.jar` 的 SHA-256 均为 `7756606f69eb1cb07bad16fbe2abc1f68b4f70aa7bc12d71fe8c832b24fc27f7`。SBM 自身 `META-INF/jarjar/metadata.json` 内为 **MAE 1.1.4**。新工程编译时显式提供所需签名，开发运行时核对实际解析版本，发行包不再嵌入一份。静态同哈希不能证明用户安装环境的版本选择。
- 用 `javap -public` 对这两份外层 JAR 核过下面的工厂、实例和渲染签名。对与内嵌文件同哈希的 `_tmp_sbm260/sbm-2.6.0-forge.jar` 用 `javap -c -p` 核过 UV、实例复位、手持和缓存生命周期。Forge 行号来自本地 `forge-1.20.1-47.4.13-sources.jar` 中同名文件或补丁。
- 权威包实例为 `ywzj_rvp/limitless_vehicle/rvp/assets/rvp/display/vehicle/ebrcaa.json:2–7`。该 display 明确指定 `rvp` 后端，模型与贴图、动画引用分别能落到 `models/bedrock/entity/ebrc_aa.json`、`textures/entity/ebrc_aa.png`、`animations/bedrock/entity/ebrc_aa.animation.json`。实读模型有 23 根骨、20 根含 `poly_mesh`、5 个 Cube，模型第 27–28 行可见归一化 UV。本体 `src/main/resources/assets/ywzj_vehicle/models/bedrock/item/repair_tool.json:1–32` 则为纯 Cube，整份有 22 根骨、204 个 Cube。两者仅用于验证格式，没有复制或修改资源。

## 2. 从配置到绘制

| 环节 | 上游证据及限制 | 新模组使用方式 |
|---|---|---|
| 模型和动画发现 | `V/client/ClientSetupHandler.java:125–126` 注册 `ClientAssetsManager`。见 `V/client/resource/ClientAssetsManager.java:42–80,113–133`，先收集 `models/bedrock`、`animations/bedrock`，本体源码构建四类 display（RVP 所依赖的本地本体 JAR 只有三类，缺 sight），最后清空两份临时 POJO 表。 | 任意晚注册的监听器和首帧都可能读不到 `getModel/getAnimation`。采用独立的道具 display 监听器，按本次重载传入的 ResourceManager 解析引用。 |
| 资源解析 | `V/custom/serialize/GsonUtil.java:22–34` 注册 Cube、向量、动画关键帧等适配器。`R/client/render/RVP_CustomMountRenderLogic.java:627–646` 按 ID 直读 JSON 再交模型工厂。`R/client/resource/vehicle/RVP_DeferredVehicleModel.java:31,93–110,167–205` 也保留资源入口按需读回，但类为包内可见。 | 复用 `GsonUtil.GSON`、`BedrockModelPOJO`、`BedrockAnimationFile`，仅为本代被引用的资源去重。无需注册虚假的载具、饰品或武器。 |
| 烘焙 | `R/client/resource/vehicle/RVP_VehicleModelFactory.java:42–57,75–130` 的 `createVehicleModel(pojo, effects, backend[, extraPreservedBones])` 公开可用。RVP 后端搜集新版及旧版 Geometry 骨名并保留动画索引，返回 `RVP_VehicleBedrockModel`。`RVP_BedrockBackend.java:7–12` 对未知值回退到 VEHICLE。 | 强校验 `bedrock_backend = rvp`。首版传空效果列表与 `RVP_BedrockBackend.RVP`，用 `hasBakedModel()` 检查结果。保留骨名不意味着兼容所有 Bedrock 格式版本。 |
| 几何、UV 与法线 | SBM `v2.common.model.baked.BedrockGeometryBaker` 的 `bakeBoxUvCube`、`bakePerFaceUvCube`、`bakePolyMesh` 分别处理箱体、逐面 UV 和三角网格。`bakePolyMesh` 读取 positions、normals、uvs、polys，含索引及 `tri_list`、`quad_list` 分支。`createPolyMeshVertex` 偏移 199 检查 `isNormalizedUvs()`。 | 导入时校验几何、索引、有限数值、纹理尺寸和 UV 模式。UV 归一化、法线和模型单位变换交 SBM，避免二次变换。不同分辨率皮肤共用模型前验证 UV 布局。 |
| 模型与实例 | `V/client/resource/vehicle/VehicleBedrockModel.java:40–95,97–110,212–222` 在有 BakerOptions 时才烘焙。无实例参数的重载使用模型默认实例。`V/client/render/entity/vehicle/VehicleRender.java:56–88` 还需要载具、视角和本地驾驶者。 | 调用 `createBakedInstance()`，绘制用 `model.renderToBuffer(instance, poseStack, source, texture, packedLight)`。显式传实例可绕开共享默认姿态，入口无需载具或本地玩家。 |
| 动画 | `V/client/resource/vehicle/BaseDisplay.java:63–69,87–93` 优先使用烘焙索引。`R/client/resource/vehicle/RVP_WeaponDisplay.java:32–47` 按名保存动画。`R/client/render/RVP_VirtualMissileModelRuntime.java:29–60,80–90` 有逐对象运行器、按客户端刻去重、释放和重载样例，仅适用其特定实体。 | 调 `BedrockAnimation.createAnimation(file, model.getBakedModel())`。动画定义可共享，MAE `AnimationRunner`、起始时刻、插值和动态骨状态按实例隔离。使用 `V/client/render/animation/util/PoseBlenders.java:9–12` 的 `BLENDER` 合并绑定姿态，调用 `applyPose`。 |
| 发光与透明 | `VehicleBedrockModel.java:29,85–95,118–161` 按 `^illum_.*` 标记发光骨。`R/client/resource/vehicle/RVP_BakedMeshPass.java:87–119` 可向子骨传递全亮。另有 `V/client/resource/vehicle/SpecialBoneEffect.java:38–45` 的特殊骨枚举，含透明骨。 | 首版仅用 `illum_` 表达指示灯全亮。未验证通用发光遮罩、泛光和照亮邻近方块。后续若引入透明骨，需传效果列表并补调同实例 `renderSpecialBones(..., invisibleBones, false)`，主体通道会隐藏特殊骨。 |

**易漏的复位行为。** SBM `v2.common.model.runtime.BoneTreeInstance.resetPose()` 偏移 22 调用 `BoneState.reset()`，后者偏移 90、95 将 `visible` 设为真、`illuminated` 设为假。首帧创建实例会设置发光，后续每次完整复位都要重放预计算的发光索引，再应用动画与动态状态。单独 `applyPose` 也不会清掉上一次的隐藏标志。昼夜各测两帧以上，覆盖切换手持物后首帧和重载后首帧。

## 3. 两个入口共用一个适配层

```mermaid
flowchart TD
    A["拟建 EquipmentDisplayReloadListener"] --> B["已有 GsonUtil.GSON 与 SBM POJO"]
    B --> C["已有 RVP_VehicleModelFactory.createVehicleModel"]
    C --> D["拟建 本代共享烘焙定义与动画表"]
    E["拟建 EquipmentItemRenderer"] --> G["拟建 EquipmentRenderer"]
    F["拟建 DeployedEquipmentRenderer"] --> G
    D --> G
    G --> H["已有 createBakedInstance 与独立姿态"]
    H --> I["已有 RVP_VehicleBedrockModel.renderToBuffer"]
    I --> J["Cube 与 Poly Mesh 分材质提交"]
    J --> K["满足条件时使用已有共享网格"]
    J --> L["常规 SBM 顶点流"]
```

**物品入口。** Forge `patches/net/minecraft/world/item/Item.java.patch:169–179` 只在物理客户端且非数据生成时调用 `initializeClient`。该钩子只转交客户端工厂，客户端扩展延迟创建一个无逐玩家状态的 `EquipmentItemRenderer`。对应已有 `V/item/RepairToolItem.java:34–47`。公共代码不引用具体 Renderer、Minecraft 单例或本地玩家，扩展的 Forge 泛型签名保留，实际实现经物理端隔离。物品 JSON 需要像本体 `assets/ywzj_vehicle/models/item/repair_tool.json:2` 使用 `builtin/entity`。Forge `IClientItemExtensions.java:156–164` 与 `patches/net/minecraft/client/renderer/entity/ItemRenderer.java.patch:17,42` 表明自定义模型在相机变换后才交给 `getCustomRenderer().renderByItem`。

**首版用普通 BEWLR。** `BlockEntityWithoutLevelRenderer.renderByItem` 只接收物品堆、显示上下文、矩阵、缓冲和光照等信息，没有可靠的持有者参数。物品堆有可信实例标识时，才读取该实例的可见状态。缺少身份的预览使用临时绑定姿态，不从本地玩家推断第三人称持有者。禁止渲染期间写入 NBT。每次绘制 `pushPose` 后用 `finally` 对应 `popPose`，不主动冲刷调用方的全局缓冲。

| 场景 | 已有行为和局限 | 适配与验收重点 |
|---|---|---|
| 第一人称左右手 | `V/client/render/item/RepairItemRenderer.java:30–76,89–100` 用 SBM v1 Handed 模型和 camera 骨，左手直接返回。SBM v2 `AbstractGeoItemRendererV2.m_108829_` 在第一人称提前返回，另有 `renderFirstPerson`。 | 首版沿用正常手持调用和原版手臂动作，对左右手分别用 `first_person_left_hand`、`first_person_right_hand`。不同时接管 RenderHandEvent。专属双手、摄像机骨动画须另做原型。 |
| 第三人称左右手 | `V/client/render/item/DecorationItemRenderer.java:33–60` 在存在 slot_texture 时多场景优先贴图。 | `third_person_left_hand`、`third_person_right_hand` 均画模型，测试观察其他玩家、换手、双持和潜行。 |
| 掉落、展示框、物品栏 | `V/client/render/item/MachineMaxBlockItemRenderer.java:28–53` 按 FIXED、GUI、其余上下文变换并分绘两类几何。SBM v2 上述抽象渲染器的 `render` 在 GUI 走 `renderSlot`。 | 分别使用 `ground`、`fixed`、`gui`。物品栏显示静态烘焙模型，掉落沿用引擎旋转和浮动，展示框检查正反面。缺资源用明确的缺失占位，避免递归渲染同一物品。 |
| 部署实体 | `V/client/ClientSetupHandler.java:90` 注册实体渲染器，`V/client/render/entity/misc/ParagliderCanopyRenderer.java:30–65` 给出独立实体插值和 SBM 提交样例。 | 在客户端 MOD 总线 `EntityRenderersEvent.RegisterRenderers.registerEntityRenderer` 注册本模组实体类型，见 Forge `EntityRenderersEvent.java:102–117`。实体位置和朝向插值后应用 `deployed`，场景光照来自该实体。RVP 自有实体仍归原有类型化渲染器。 |

**变换约定。** 道具 display 的 `transforms` 以小写上下文为键。平移单位为方块，旋转为度，缩放三轴均为正数。按 PoseStack 调用顺序定义局部矩阵 `T · Rx · Ry · Rz · S`，默认平移与旋转为零、缩放为一。BEWLR 先将局部原点移至物品中心，实体沿用自身原点。通用物品外壳不再配置重复的手持偏移。正反面、法线及原点偏差以客户端实测校准，不改上游骨架。

## 4. 缓存与重载边界

1. **只加载引用。** 拟建 `EquipmentDisplayReloadListener` 由客户端 MOD 总线注册，参考 `R/client/RVP_ClientReloadListeners.java:20–38` 和 `R/client/resource/pylon/RVP_PylonDisplayReloadListener.java:36–64`。本体 `V/client/resource/DisplayManager.java:57–82` 只扫描被实例化的目录。使用独立 `display/equipment`，无需让挂件或其他上游管理器代管。若需检测重复定义，应在读取有效资源前核对资源栈，本体 `V/util/ResourceScanner.java:52–56,76–95` 只取最高优先级且会跳过解析失败项。
2. **每代一份几何。** 准备阶段只做 IO、解析和校验，按当前 ResourceManager 解析，不跨代保留资源句柄。应用阶段在客户端执行烘焙与绑定。共享键为资源代次、模型 ID、后端和影响烘焙的骨配置。贴图 ID 与变换不改变几何，动画表还要绑定烘焙索引和动画 ID。释放临时 POJO，贴图由游戏 TextureManager 按资源位置管理。上游会扫描标准 Bedrock 目录，独立监听器可能对本模组引用额外解析一次，需要实测重载峰值。若成为瓶颈，再提议增加仅在清表前回调的一处公共扩展。
3. **隔离可变状态。** 部署实体以客户端世界代次、维度、实体 UUID 和模型代次绑定实例，持有物按可验证的实例标识及显示上下文隔离。每个渲染线程临时实例同一时刻只能借给一次绘制，嵌套预览另借。动画每刻推进一次，重复视角只采样。停止跟踪、换手、退服、换维度与重载时显式释放相应引用。没有可信持有者或实例时不保留跨帧动作。
4. **有条件的快路。** `R/client/resource/vehicle/RVP_VehicleBedrockModel.java:122–145,147–192` 复用姿态工作区并分别提交 Cube 和 Mesh。`R/client/render/RVP_RenderTypes.java:18–37,282–284` 复用按纹理缓存的三角形材质。`R/client/compat/acceleratedrendering/` 下的 `RVP_AcceleratedMeshCompat.java:57–88,108–124` 检查可选模组和阈值，`RVP_AcceleratedMeshBridge.java:95–115,181–192` 在世界渲染阶段尝试共享，`RVP_SharedOpaqueMesh.java:47–73,154–159,187–191` 再检查几何、变换、材质条件并调用 SBM `StaticMeshRenderer.tryDraw`。小模型、混合几何块、第三方光影、特殊缓冲、非均匀缩放等均需验证回退。不要伪造世界渲染阶段。
5. **明确缓存归属。** `RVP_VehicleModelFactory.java:21–39,59–73` 的弱键烘焙缓存仅供无特殊骨的 `createWeaponModel` 路径，`createVehicleModel` 本身没有这层缓存。道具只建本代定义索引。GPU 生命周期交 SBM `v2.client.mesh.MeshLifecycle.registerReloadListener`，其回调清理世界与静态缓存。RVP 自己的 `R/client/resource/RVP_CustomMountReloadListener.java:39–49` 负责上游缓存，不由道具调用。禁止复制上游反射调参。
6. **发布与失败。** 先构建候选快照，整体验证后一次替换并丢弃旧姿态、负缓存和异步结果。视觉资源错误记录包名、ID、引用路径与原因，失败时避免把旧模型配到新纹理上。若引擎已切换资源、旧资源不可用，显示缺失占位，保留服务器业务状态。客户端 F3+T 与服务端数据重载分别验证。`V/command/sub/ReloadCommand.java:43–58` 直接调用的 `ClientAssetsManager.reload` 见该类 83–105 行，只重载其列出的管理器，不承诺刷新独立道具监听器。

## 5. 配置落点与验收

按 [07 的规范](07-内容包规范与JSON设计.md)，道具 display 的 `type` 为 `rvp_tactical:equipment`，`bedrock_backend` 为 `rvp`。模型和动画 ID 不写目录前缀与最终 `.json`，贴图保留 `textures/` 及扩展名。以下仅为拟议路径，未创建美术资产。

| 引用 | 在 `assets/rvp_tactical/` 下的相对路径 |
|---|---|
| `model = rvp_tactical:equipment/beacon` | `models/bedrock/equipment/beacon.json` |
| `texture = rvp_tactical:textures/equipment/beacon.png` | `textures/equipment/beacon.png` |
| `animations = rvp_tactical:equipment/beacon.animation`（可省） | `animations/bedrock/equipment/beacon.animation.json` |

后续自管分支验收以无害标记物为例。使用同一几何的两件物品和两个部署实例，让其分别处于静止与播放动画状态，先后打开物品栏、切换左右手、掉落、部署、回收。核对两种贴图、发光骨、骨骼隐藏和动画进度没有串用。再覆盖纯 Cube、纯 Mesh、混合模型，分别开关可选加速并连续重载，观察每代烘焙次数、旧实例释放、缺面、闪烁及帧时间。多人客户端与专用服需另证。

**首版边界。** `R/client/resource/vehicle/RVP_DisplayBackendUtil.java:60–74,91–94` 的骨规则绑定为包内方法，已知 display 遍历只覆盖载具和饰品。`R/client/render/RVP_LodModelManager.java:237–261` 需要 `AbstractVehicle`。首版依赖正常视锥与距离裁剪，远距降低动画采样频率，不宣称载具专属 `no_cull_bones`、状态隐藏或 LOD 自动生效。若后续确需这些能力，先用独立实例的可见性与配置选择模型，仍有缺口时再提交最小上游 API 方案。新增模型、贴图等必须先按项目约束检查已有资源并获确认。
