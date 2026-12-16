# 01 · FMUR 源码与内容包调研

[返回总览](README.md) · [查完整配置索引](02-战术道具完整玩法清单.md)

> [首期投掷与放置专项](13-投掷与放置道具专项调研.md) 补充 C4、M15 和 FMUR 弹药与发射动作的实际分工。

> **范围更新**　本期暂不考虑枪械玩法。涉及旧版枪械、挂件、枪用弹药的记录只用于核对玩家记忆、查清依赖以及区分重名功能，不进入移植候选。下文以旧包真实注册方式描述医疗和观察等非枪械用途，能否独立设计另见 [03](03-玩法移植可行性与优先级.md)。

## 玩家能做什么

- **团队侦察有三种不同的触发时机。** 放下 T-UGS 或抛出 MTN-55 后会听到周期音，队友可能看见 MCHeli 的实体标记。装上 Detector 后标记来自命中事件。Ballistic Radar 则在附近方块被击中时尝试标出来源。望远镜走本地显示逻辑，SG-1 只有接近触发，不能把这些道具都算作同一个团队扫描功能。
- **同一类物品可以承担多种支援任务。** 医疗包与补给袋留在世界中，附近玩家符合条件便自动获益。EpiPen 短暂施加一组状态。Artillery Locator 同时带有标记、声音和延时支援。外观与名字无法直接说明使用方式。
- **玩家能布置设备，也会收到别人触发的反馈。** 右键放置后，设备可以自行工作。设备被破坏后能否掉落由具体类型决定。旧客户端确实有载具与 FMUR 实体之间的 APS 交互，相关玩家会收到独立 HUD 提示。旧模组有些反馈仅在本机可见，有些取决于 MCHeli 的队伍与显示设置。

以下均为 Minecraft 虚拟物品、实体和界面行为的静态核查，没有游戏实测。Java 位置以 `FMUR/src/main/java/com/flansmod/` 为根，除标明 `api/`、`client/` 外均在 `common/`。配置默认相对 `Flan/BFMC Gun Pack/`。字节码偏移指对同一客户端 `mods/Flan's Mod Ultimate-1.58-Reforged.jar` 与 `mods/mcheli/` 用 `javap -p -c` 读取的方法内偏移，和 Java 行号分开记录。

## 从文本文件到可用物品

1. `FlansMod.java:112,275,318–374` 的 `preInit` 在内容校验通过或未开启校验时，以 `ContentManager.loadContent → proxy.loadFlanAssets → ContentManager.createItems` 为入口。旧的 `readContentPacks` 调用已在 348、370 行注释。客户端 JAR 的 `FlansMod` 也能看到偏移 575、587 的两处管理器调用。
2. `ContentManager.java:58–123` 汇集实现 `IFlansContentProvider` 的模组及 Flan 目录下的目录和合法压缩包，先绑定模型位置。相同包名会跳过，不能据 `HashMap` 的遍历顺序推断覆盖优先级。分类目录见 `types/EnumType.java:17–34`。目录加载 `loadTypesDirectory:208–232` 遍历子目录，扩展名异常会警告但仍尝试读。压缩包加载 `loadTypesArchive:245–270` 检查的是该分类的第一个目录名。任意放在包下的动画、模型类不会自动变成道具。
3. `ContentManager.createItems:129–178` 按枚举类型构造对应数据类。`types/InfoType.read:63–82,112–117` 跳过行首 `//`，按空格切分，解析 `ShortName`。文件名和 `Name` 不能代替内部 ID。物品注册见 `guns/item/ItemShootable.java:23`、`ItemAAGun.java:39`、`ItemAttachment.java:35`、`tools/ItemTool.java:51`、`teams/ItemTeamArmour.java:53`。它们使用 `flansmod` 与 `type.shortName`。同一种行为可以来自不同物品类型。
4. `FlansMod.java:441–460` 分别注册降落伞、士兵、遗体、普通投射实体、投掷实体、受控实体、固定设施。某个实体注册成功不代表包里有匹配物品，更不能证明服务器会把它发给玩家。

## 线索一 · 玩家记忆中的生物探测器

### 会周期性共享的三个实例

| 已核对的配置 | 玩家操作与可见差别 | 核查结论 |
|---|---|---|
| `grenades/MTN-55 Motion Sensor.txt:2,9,25,28–37` · `mtn55` | 手持右键抛出，有投掷音与周期音。每 80 Tick 请求共享，600 Tick 后进入超时清理 | `MotionSensor true`，独立物品 |
| `grenades/T-UGS.txt:2,13–20,30,38–45` · `tugs` | 同样右键使用，初速为零，落在近处。部署音与待机音分开，每 120 Tick 请求共享，寿命设为 2000 Tick | 同一实现通过不同配置呈现放置感，未走固定设施的方块放置入口 |
| `grenades/Artillery Locator.txt:2,24,37–45,47–56` · `artillerylocator` | 放出后出现周期音，同时有延时支援和标记请求 | 实际组合了 `EnableCallArtillery` 与 `MotionSensor`。标记范围字段仅为 0.1，不能描述为和 T-UGS 一样的区域侦察 |

**交互与反馈。** `guns/type/GrenadeType.read:359–380` 分别解析传感开关、范围、显示时间参数和声音参数。`guns/item/ItemGrenade.addInformation:47–61,82–86` 在允许显示说明时按住潜行键可见“传感器”、范围与间隔。`onItemRightClick:135–156` 要求未骑乘、允许投掷且双手冷却就绪，服务端创建实体，非创造消耗一件。`guns/EntityGrenade.java:116–144,152–164,292–303,440–445` 保存使用者，发出声音并在服务端定期提交实体 ID。声音另有计时，即使没有可见标记也可能听到声音。

**共享边界。** 查询使用 Minecraft 的 `Entity.class` 与扩展包围盒。这里没有“只含生物”“必须运动”或“仅敌人”的筛选。客户端 JAR 的 `EntityGrenade` 偏移 1592–1723 保留相同调用。`hook/MCHeliUtil.java:35–64,226–235` 要求 MCHeli 已加载和有效的使用者，随后调用 `sendSpotedEntityListToSameTeam`。运行环境还会影响谁能看见什么。

| 实际 MCHeli 字节码 | 能确认的结果 |
|---|---|
| `mcheli.multiplay.MCH_Multiplay.sendSpotedEntityListToSameTeam` 偏移 0–69 | 遍历服务器玩家，发给本人或同队成员。此方法内没有按房间或维度额外筛选 |
| `MCH_MultiplayPacketHandler.onPacket_NotifySpotedEntity` 偏移 10–50 · `MCH_GuiTargetMarker.addSpotedEntity` 偏移 0–68 | 收包后缓存游戏实体 ID 和剩余计数，较长的计数可刷新已有记录。不能直接把 FMUR 的时间参数当成 Tick |
| `MCH_GuiTargetMarker.addMarkEntityPos` 偏移 0–208 · `isEnableEntityMarker` 偏移 0–41 | 最终由外部 HUD 决定显示，受对象类别、`DisplayEntityMarker`、联机侧 `enableEntityMarker` 与尺寸等限制。没有证据说明所有原始 ID 都会成为图标 |

### 同名、近似与组合功能须分开计数

| 实例 | 源码链与限制 |
|---|---|
| `attachments/GADGET_Detector.txt:2,8,16` · `detector` | `AttachmentType.read:314–315` 解析 `IsDetector`。如 `guns/CN_LMG_Type88LMG.txt:56,61` 同时开放附件及 gadget 槽，见 `guns/SlotGun.java:25–46`。`guns/item/ItemGun.onUpdate:872–896 → guns/type/GunType.setDetector:2191–2199 → guns/EntityBullet.onUpdate:814–823,905–926` 在命中后共享实体 ID。客户端 JAR 偏移 4040、5070、5326 仍有 `IMarkable.isDetector`。配置存在，实际装配需要检查玩家物品实例 |
| `aaguns/Ballistic Radar.txt:2,20,26–29` · `radar` | `guns/type/AAGunType.read:271–272` 解析 `IsRadar`。`EntityBullet.onUpdate:932,1044–1065` 在方块碰撞事件中检查附近的设施，若来源为非同队玩家或士兵，向设备放置者所属队伍提交来源 ID。客户端 JAR 偏移 6519、6590 对应。设备空闲转动与标记触发相互独立 |
| `grenades/SG-1 Sensor Grenade.txt:3,34,37–43,54–55` · `sensorgrenade` | 配置为黏附和 `LivingProximityTrigger`，见 `EntityGrenade.onUpdate:498–529`。未开启 `MotionSensor`，不计入周期共享 |
| `armorFiles/PortableRadar.txt:2,9` · `portableradar` | 写了 `Radar true`。当前 `teams/ArmourType.read`、`ItemTeamArmour.onArmorTick:150–217` 和实包 `ArmourType` 字节码均未见对应读取。仅能证明配置意图 |
| `guns/GEN_Tactical Visor.txt:2,27–29,51` · `binoculars` | `GunType.read:867–868 → client/FlansModClient.tick:578–580` 在本地缩放接近完成时切换 `RenderManager.debugBoundingBox`。没有从这里发送队伍标记的证据 |
| `grenades/DS-3 Decoy.txt:2,41` · `ds3decoy` | `GrenadeType.read:382–388 → EntityGrenade.onUpdate:306–316` 周期发声并尝试共享坐标。`hook/MCHeliUtil.sendMarkPointToSameTeam:237–244` 用 `EntityPlayer` 精确查找方法，客户端 JAR 偏移 13–27 相同。实际 `MCH_Multiplay` 的第一个参数为 `EntityLivingBase`。此组合下反射签名不匹配，坐标显示不能算已生效，也没有向敌队发送假标记的依据 |

**多人风险。** `GunType.java:30,517,2183–2199` 把栈上读取的布尔值写回共享类型。多人持有相同型号、不同配件时可能串状态。普通实体命中路径在 905 和 921 行附近有重复发送风险。`AAGunType.java:17` 没实现 `IMarkable`，`EntityAAGun.java:602` 传入的来源类型就是它，不能因 `EntityBullet` 中有设备分支就断言哨塔自带 Detector。新模组宜按实例保存组件，并在服务端确定接收者。

## 线索二 · Minecraft 载具与 FMUR 实体的 APS 交互

**跨模组调用确实存在。** 以下只描述旧版游戏事件与显示结果。FMUR 仓库有 API，用户提供的客户端目录还有外部调用方，两端均已核查。

| 环节 | 可复核依据 | 结论 |
|---|---|---|
| 声明 | `guns/type/ShootableType.java:153,336–337`，`guns/item/ItemBullet.java:158–160`、`ItemGrenade.java:73–75` | `CanBeDestructByAPS` 默认关闭。主包中 33 个 bullets 配置和 27 个 grenades 配置显式开启。物品详情有“被主动防御识别”提示。60 条是配置数，不能视为 60 种独立玩法或 60 次实测 |
| 载具侧调用 | `mods/mcheli/mcheli/flare/MCH_APS.class` 的 `onUsing` 偏移 187、295 → `mcheli.MCH_FMURUtil` 的同名桥接方法 | 外部模组实际引用 `com.flansmod.api.FMUR_API`，可和 FMUR 的投射实体、投掷实体交互。源码里单独部署的 MP-APS 只是另一组实例 |
| 实体结算 | `api/FMUR_API.java:17–44` 的 `bulletDestructedByAPS`、`grenadeDestructedByAPS`、`sendAPSMarker`，客户端 JAR 对应偏移 0–66、0–63、0–14 | API 对游戏实体类型、配置与玩家归属作判断，成立时结束该实体并通知原玩家，返回布尔结果。`guns/EntityBullet.setDead:1647–1658,1685–1712` 还会走自己的结算，不能由图标推出无其他世界效果 |
| 界面 | `network/PacketHandler.java:118 → PacketAPSMarker.handleClientSide:28–30 → client/TickHandlerClient.java:57,126,652–655,743–756,912–918` | 发送给事件相关玩家的单独提示，`flansmod:gui/aps.png` 以 20 Tick 计数淡出。周围玩家可能看到世界实体结束或其他粒子，未见该提示向全服广播 |

**可对照的包内记录。** `guns/GEN_GL_QN202.txt:6–7` 关联 `bullets/QN202APAmmo.txt:2,49` 的 `qn202apammo` 与 `QN202HEAmmo.txt:2,48` 的 `qn202heammo`。同类还有 `G84Ammo.txt:2,63` 的 `g84ammo`、`SRAWAmmo.txt:2,63` 的 `srawammo`、`MBTLAWMissile.txt:2,50` 的 `mbtlawammo`、`HVMMissile.txt:2,57` 的 `starammo` 和 `SA18Missile.txt:2,46` 的 `sa14ammo`。相反，`guns/GEN_PT_FlareGun.txt:5–6 → bullets/flaregunammo_cruise.txt:39–40 → bullets/Supp_Cruise.txt:1–2` 解析到 `cruisesupp`，此定义未声明该标志。不能仅因名称有 Missile 就归到已确认名单。完整路径及变体见 [02](02-战术道具完整玩法清单.md)。

**FMUR 自有的三类承载对象。** `aaguns/MP-APS.txt:27`、`MP-APS-V2 Advanced.txt:31` 对应 `AAGunType.read:237–248 → EntityAAGun.onUpdate:297–503`。`grenades/APS Grenade.txt:56,61` 对应 `GrenadeType.read:442–455 → EntityGrenade.onUpdate:318–423`。`armorFiles/PortableADS.txt:9` 对应 `teams/ArmourType.read:168–169 → ItemTeamArmour.onArmorTick:171–217`。三类物品均有明确代码路径，穿戴分支另有未骑乘条件。虚拟实体与事件的所有权须由对应模组承担，旧 MCHeli 接口不能推定为 RVP 公开接口。


## 医疗、补给与救援

### 丢在地上的包和直接使用的工具

| 入口与配置 | 实际操作、反馈、多人约束 |
|---|---|
| `grenades/MedicBag.txt:42,52–59` · `medicbagcn`，`MedicPouch.txt:41,53–60` · `medicpouch` | 右键放出，靠近自动获得治疗。大包按寿命结束，小袋另设 3 次使用。服务端检查受益人缺血且与投放者同队或受益人没有队伍。附近玩家可见爱心粒子。见 `guns/type/GrenadeType.read:396–410`、`guns/EntityGrenade.onUpdate:169–193` |
| `grenades/AmmoBag.txt:42,54–62` · `ammobagcn`，`AmmoPouch.txt:42,54–62` · `ammopouchcn` | 大包与小袋分别设 10 次、1 次。玩家需手持受支持物品，普通路径会检查物品是否允许补给、已持有量和补给上限。成功后播放声音并发送村民喜悦粒子。旧代码另有写死的外部物品特例。见 `GrenadeType.read:412–430`、`EntityGrenade.onUpdate:195–289` |
| `tools/MEDIC_Adrenaline.txt:5–9` 等六个 MEDIC 配置及 18 个治疗型 SP 变体 | 手持右键，默认治疗自己，视线相交时可换成其他存活实体。这里未按同队过滤，也没有优先选最近目标的保证。服务端治疗、广播爱心、消耗耐久。见 `tools/ToolType.read:73–80,94–97 → ItemTool.onItemRightClick:204–240`。耐久耗尽和物品消失是两个条件，`SP_TV90.txt:8` 拼作 `dalse`，布尔解析为 false |
| `tools/FOOD_*.txt:6` 与 `tools/SP_xiaohua.txt:5` | 读取 `Foodness`，使用时进入 `ItemFood` 的食用路径。见 `ItemTool.java:32–51,91–96`。不应按 SP 文件名前缀全部归成医疗工具 |
| `grenades/EpiPen.txt:12–18,41` · `epipen` 与 `EpiPen_speed.txt:12–18,41` · `epipen2` | 右键触发，隐藏普通准星，短时范围状态来自 `SmokeTime 1` 和两条 `SmokeEffect`，附近符合条件的存活实体也可受影响。第一组为效果 ID 10、2，第二组为 1、20。见 `types/InfoType.java:157,350–355`、`GrenadeType.read:304–315`、`EntityGrenade.java:465–495,980–986`、`client/TickHandlerClient.java:287` |

真正走右键领取的分支是 `GrenadeType.java:166,467–482 → EntityGrenade.canBeCollidedWith/interactFirst:1096–1145`，支持同一次交互组合回血、状态与补给。样本未见 `DeployableBag`，四个实际包都走自动分支。旧解析器只要进入此 case 就置 true，不能推断写 false 会关闭。

**同一 Tick 的边界。** 自动分支满足次数上限后调用 `setDead()`，没有立刻退出当前玩家循环。两名玩家同时进入小袋范围，需测试会否超额发放。`HealSupplyEvent` 在回血后用剩余缺口算数，补满时可能记成 0。补给事件在 `addItemStackToInventory` 返回成功时用请求量记录。新系统应按实际增量记账，耗尽后立即停止受益人遍历，并给事件去重。反馈来源见 `EntityGrenade.java:176–188,228–238` 和 `network/PacketFlak.handleClientSide:84–100`。

### AED 和注射器有两条独立的结果

1. `guns/GEN_Defibrillator.txt:2,4,56` 与 `GEN_SyringeCN.txt`、`GEN_SyringeRU.txt`、`GEN_SyringeUS.txt:2,4–5,52` 都设置 `AED true`。另有 `bullets/DefibrillatorAmmo.txt:29–31`、`Morphine.txt:29–31`、`KCl.txt:47–49` 的 `PotionEffect` 列表。`guns/type/BulletType.read:461–462 → guns/raytracing/PlayerHitbox.hitByBullet:151–156` 及 `EntityBullet.onUpdate:890–894` 能对存活实体施加游戏状态，具体组合随实例引用变化。
2. `guns/type/GunType.read:900–901 → guns/item/ItemGun.shoot:1503–1506,1550–1594` 另在服务端寻找使用者面前、足够近且计分板同队的 `EntityCorpse`，选中后发布 `eventhandlers/PlayerReviveEvent.java:5–28` 并移除遗体。实包 JAR 的 `ItemGun` 偏移 903–1105 亦有此分支。当前仓库中未找到完成玩家复活的事件订阅者，不能承诺服务器已经恢复生命、装备或对局身份。
3. 遗体来自 `mob/ItemCorpseSpawner.java:23–65` 的 `corpsespawner` 或 `mob/api/SoldierAPI.spawnCorpse:291–294`。名字和姿态经 `mob/EntityCorpse.writeSpawnData/readSpawnData:115–169` 同步，`onUpdate:73–79` 按墙钟 15 秒清理。未找到 FMUR 独立处理每次玩家死亡并自动生成遗体的完整链。移植时需由对局服务认领死亡记录、确认复活成功，再回收可交互对象。

## 投掷实体、状态与客户端反馈

### 先分清入口

`grenades/` 中 **9 个**配置关闭 `CanThrow`，包括 25mm、40mm、84mm 的若干变体以及 `MGL140Ammo.txt`。例如 `grenades/40mmFlashbang.txt:22` 配合 `guns/CN_GL_QLG-10A Flashbang.txt:6`。在 `GunType.read:844–847` 中由通用 `ShootableType` 解析引用，经 `ItemGun.shoot:1503–1537` 调 `ItemGrenade.getEntity:220–234` 创建同类实体。这解释了为何某些看似手持的道具无法直接右键抛出。另两个重载在 `ItemGrenade.java:195–201,212–217` 直接返回 null，不能假设所有载具或工具调用都有效。

| 玩法 | 内容包实例和关键字段 | 实际 Java 处理及玩家反馈 |
|---|---|---|
| 烟幕与附加状态 | `grenades/M18 Smoke.txt:5,14–16,36`、`M83 Smoke.txt:14–15,36`，`RG-VO PoisonGas.txt:10,15–19`、`40mmPoisonGas.txt:15,20–22`、`114514 Grenade.txt:9–14` | `GrenadeType.read:304–315,483–491 → EntityGrenade.detonate:980–986 → onUpdate:465–495`。附近客户端通过 `PacketFlak:84–100 → client/FlansModClient.getParticle:775–778` 绘制 `newcloud` 等粒子。效果列表另行施加，未见由这段逻辑阻断游戏 AI 视线。M18 文案写 20 秒，实际 `SmokeTime 300` 对应 20 TPS 下约 15 秒的发包期，粒子自身寿命另算 |
| 保护和持续状态 | `grenades/M34 Incendiary.txt:11–14,48` 与 `Molotov.txt:13–16,51` 的 `IsIncendiary` | `teams/ArmourType.java:156–157 → EntityGrenade.java:473–489` 有 `SmokeProtection` 检查，样本护甲中未见开启。它只过滤效果列表，游戏着火状态单独处理 |
| 屏幕闪光 | `grenades/M84 Flashbang.txt:46–57`、`40mmFlashbang.txt:51–59`、`Illuminating Grenade.txt:40–51` | `GrenadeType.read:322–358 → EntityGrenade.detonate:988–1006 → network/PacketFlashBang.handleClientSide:41–46 → client/FlansModClient.tick:584–603 → client/TickHandlerClient.java:410–432`。附近接收者有渐入、保持、渐出的白色或黑色覆盖，现有缩放被中断。状态效果与画面各有条件。照明命名不足以证明世界持续发光 |
| 电子干扰 | `grenades/EMP Grenade.txt:11–13,44` 的 `EMPGrenade`，其他投掷物上的 `CanBeDestructByEMP` | `GrenadeType.java:501–503`、`ShootableType.java:338–339`、`EntityGrenade.detonate:914–933`。包内可组合状态和粒子。服务端对设备、带标志的投掷实体、MCHeli 外部对象分别触发实体结束或受损，多人共同看到世界结果。没有统一的定时禁用后自动恢复状态 |
| 延时、接近、附着、弹跳 | `grenades/RGO Impact.txt:25–26`、`TimingBomb.txt:42`、`SG-1 Sensor Grenade.txt:34,38`、`M2 SLAM.txt:40–42,46`、`Bouncy Grenade.txt:42–44` | `GrenadeType.java:257–288,432–440`、`ShootableType.java:322–324`、`EntityGrenade.onUpdate:498–547,573–583,646–676,732–800` 分开处理计时、方块接触、实体附着和运动状态。`Bouncy Mine.txt:60–64` 的弹跳选项为注释，不能凭名称认定启用。接近玩家时的友军检查还依赖旧对局规则 |
| 远程交互 | `grenades/C4 Explosive.txt:44`、`RDX DemoPak.txt:43`、`Remote Grenade.txt:40` 与 `tools/TOOL_C4Remote.txt:9–12` | `ItemGrenade.java:151–153,227–234 → PlayerData.java:67 → tools/ItemTool.onItemRightClick:121–149`。玩家使用遥控器时会先清理失效引用，再请求队首一个实体的事件。不会一次广播到其他玩家的全部设备。`IED.txt:44`、`TimingBomb.txt:48` 写的是 `Remote false` |
| 物品返还 | `grenades/Combat Axe.txt:32` 的 `DropItemOnDetonate combataxe` | `EntityGrenade.detonate:968–978` 通过 `InfoType.getRecipeElement:264–272` 生成世界掉落物。需拾取，未见绑定原玩家背包的逻辑。超时移除与正常结算路径也不同 |
| 拆除事件 | `guns/GEN_BlowTorch.txt:4` 引用 `bullets/GasContainer.txt:2,26` 的 `IsEOD` | `BulletType.java:497–498 → EntityBullet.java:665–687,890,1623–1625 → EntityGrenade.attackEntityFrom:851–867` 有独立的实体清理结果和日志。该实现不证明原生工具的载具修理功能已被此实例启用 |
| 延时生成其他实体 | `grenades/Artillery Locator.txt:37–43` 和 `bullets/flaregunammo.txt:39–45`、`flaregunammo_cruise.txt:39–45` 分别指向 `Supp_Artillery.txt:2` 或 `Supp_Cruise.txt:2` | `ShootableType.read:308–321`、`EntityGrenade.java:434–438,580–583,870–893` 及 `EntityBullet.java:371–375,1040–1042,1896–1918`。方块碰撞设置状态，服务端继续计时并按注册名查找另一物品来生成新实体。原实体是否能存续至回调要按场景验证。未在这三处找到 `rocketsupp` 的直接引用 |

**配置和执行不等价。** 20 个投掷配置开启 `FlashBang`，其中 17 个写 `FlashTime 1`，客户端计算出的第一个 Tick 透明度已为零，不能都记作显著闪屏。`M84 Flashbang.txt:57` 和 `Illuminating Grenade.txt:51` 的 `FlashEffectionsLevel` 与解析器的 `FlashEffectsLevel` 拼写不符。`EntityGrenade.java:980–1006` 先设置烟雾状态，在闪光分支末尾立即 `setDead()`，因此这类组合的后续烟雾 Tick 不应计为可靠效果。另有 `SmartGrenade` 解析及调用，但 `EntityGrenade.java:428–430,895–897` 的 `guide()` 为空。投掷音的 `TeamThrowSound` 只按队名拼接资源名，见 `EntityGrenade.java:138–143`，不能据此写成仅队友听见。


## 部署、交互和生命周期

### 七个设备和五个固定席位

**放置。** `guns/item/ItemAAGun.onItemRightClick:43–75` 只接受命中方块上表面的交互，服务端生成设备，非创造玩家消耗一件。`guns/EntityAAGun.java:99–105,128–132` 记住放置者，创建空槽。`interactFirst:770–798` 对已占用的座位、下车、可乘坐设备以及可补充的空槽分别处理。能否乘坐取决于 `isSentry:626–628`。对照 `guns/type/AAGunType.read:213–224`，这七份配置各至少开启一个目标类别，均进入自动设施分类，不能将其算作七个玩家操作席位。

| 配置组 | 玩家看见的行为和边界 |
|---|---|
| `aaguns/SG-34 Sentry Gun.txt:3–4,17–22,30–34`、`SG-36 Sentry Gun.txt:3–4,18–23,33–37` | `sentrygun`、`sg36` 都有自动活动和间歇状态，类别配置不同。空槽时不能仅凭外观认定已经工作。见 `EntityAAGun.onUpdate:256–295,544–622` 和 `getValidTarget:630–665`。普通玩家分支检查放置者和游戏队伍 |
| `aaguns/AA Mine.txt:3,17–22,31–35`、`UAV Jammer.txt:3,18–23,32–36` | `aamine`、`uavjammer` 都借助同一个设备实体，有空闲转动和使用次数触发的结束事件。后者引用 `bullets/uavjammerammo.txt:2`，未见以此配置实现独立的持续断联或关闭操作界面的逻辑 |
| `aaguns/Ballistic Radar.txt:20,26–29`、`MP-APS.txt:20,27–31`、`MP-APS-V2 Advanced.txt:20,29–33` | 这三份均设置 `TargetMechas true`，能令 `isSentry()` 返回 true，但 `getValidTarget()` 没有独立针对该单一字段的匹配。主要功能依赖前文的特殊事件。两份 MP-APS 的 `Ammo` 引用有缺口，特殊分支仍需单独判断 |

**旁观、回收与存档。** `EntityAAGun.onUpdate:621–623 → network/PacketAAGunAngles.handleClientSide:48–58` 向附近客户端持续同步动画角度。放置者和旁观者都可能看到更新。`attackEntityFrom:173–193`、`onUpdate:224–240` 与 `setDead:692–704` 分别处理破坏权限、耐久归零、空闲超时和掉落。`IsDropThis` 仅在这七份中的 `radar` 为真，库存掉落另行处理。未见统一的仅限所有者回收入口。`writeEntityToNBT/readEntityFromNBT:727–762` 存储类型、生命、朝向、库存和放置者名称，`getValidTarget:633–636` 按名称找回在线玩家。不能据此承诺离线或跨维度仍可维持全部功能。

**玩家操作席位来自另一套类型。** `vehicles/US_HMG_M2HB.txt`、`RU_HMG_KORD.txt`、`CN_HMG_QJZ-89.txt` 的 8–11、24–27 行，以及 `GEN_ATW_9M14.txt`、`GEN_ATW_HJ-73.txt` 的 10–13、26–28、46–47 行都有驾驶席、零额外乘客、零行驶和转向参数。见 `driveables/DriveableType.java:359,436,508–511,677,721,786–803`、`VehicleType.java:96–103`、`EntityVehicle.onUpdate:586–618`。这支持静止使用的设计意图，不保证不受世界物理推动。

- `driveables/ItemVehicle.java:49,122–159` 注册、检查地形及生成实体，`EntityVehicle.interactFirst:200–222 → EntitySeat.interactFirst:743–779` 服务端安排入座。
- `EntityVehicle.attackEntityFrom:1271–1288` 在玩家落地、驾驶席空闲且允许拆除的条件下可返还携带载具 NBT 的物品。五份代表固定席位口径，不能用来证明所有自动设备都可这样回收。
- `guns/item/ItemGun.java:1606–1635 → guns/EntityMG.interactFirst:271–319` 还有单独的 `Deployable` 分支。样本未见 `guns/` 开启它，仅作旧版能力记录。

### 障碍物、训练反馈和地图设备

| 实例 | 观察结果 |
|---|---|
| `blocks/sandbag.txt:7–10`、`blindage.txt:7–11`、`advanced blindage.txt:7–10` | `ContentManager.java:187 → blocks/BlockType.read:63–82 → BlockFactory.createBlock:7–45`。普通方块与 `falling` 分开注册，后者继承 `BlockFalling`，见 `blocks/impl/FallingBreakableBlock.java:19–34`。玩家放置后属于世界方块。未见这三个实例按寿命消失或自动还原地形。`BlockAPI.java:5–18` 暴露破坏标志，`guns/FlansModExplosion.java:146,462` 消费其中一项，其他模组是否遵守须另测 |
| `blocks/target_block.txt:11` · `target_block` | `BlockFactory.java:40–41 → EntityBullet.java:327–329,1015–1022 → network/PacketBlockHit.java:37–39 → client/FlansModClient.java:606–610 → client/TickHandlerClient.java:642–643`。命中反馈含本地声音与给原玩家的 DPS 数值，其他人没有收到这条私人统计的依据 |
| 内置 `flagpole`、`opStick` 和 `teamsSpawner` | `FlansMod.java:298–305` 直接注册。`teams/ItemFlagpole.java:26–66` 放置旗点。`ItemOpStick.java:43–75,104–115,139–168` 可在有地图时请求据点编辑界面，或建立据点与对象的关联。`BlockSpawner.java:159–186` 服务端检查管理员权限，配置生成间隔及物品，`TileEntitySpawner.updateEntity:67–135` 管理重生，`EntityTeamItem.onCollideWithPlayer:71–106` 先发拾取事件再检查 FMUR 队伍。它们属于地图管理设施，不能直接作为普通玩家的临时部署物 |
| 内置 `soldierspawner` 和 `corpsespawner` | 前者在 `mob/ItemSoldierSpawner.java:34–47,50–104,108–134` 按玩家队伍创建游戏士兵，服务器广播名称与队伍，`mob/EntitySoldier.setDead:388–393` 清理静态索引。后者见前述救援链。未查到把这类管理物品常规发给玩家的对局配置 |

**未完成的调用。** `TileEntitySpawner.java:120–123 → ItemAAGun.spawnAAGun:79–86` 会传入空放置者，`EntityAAGun.java:99–103` 随即读取其名称。不能把地图自动生成该类设施写成已经可用。玩家直接放置传入真实玩家，不受同一个空值问题影响。

## 其他装备、组合入口与未生效的配置

| 实例或接口 | 确认到哪一步 |
|---|---|
| `tools/TOOL_Parachute.txt:10–15` · `parachute` | `tools/ToolType.java:67–68 → ItemTool.onItemRightClick:96–119 → EntityParachute.canUseParachute/onUpdate:46–89`。玩家在周边碰撞检查通过时右键，服务端生成伞并安排乘坐，移动键影响水平方向。落地、入水或失去乘员会清理。其他玩家可通过已注册的世界实体观察 |
| `armorFiles/IBAArmorPlate.txt:8–12`、`Flan/Armor/armorFiles/DLbag.txt:28,38–41` | 使用装备槽的属性配置。`teams/ArmourType.read:112–137 → ItemTeamArmour.java:50,61–72,134,150–156` 分别处理受击属性、移动修饰和跳跃状态。DLbag 的 `JumpModifier 1.6` 是第二个包实际启用的特殊能力，未见增加背包容量的依据 |
| `guns/GEN_FlagCN.txt`、`GEN_FlagRU.txt`、`GEN_FlagUS.txt:2,19–21,28,32–33` | 三种手持旗帜配置不同贴图及相同待机音和移动属性。`GunType.java:693–694,728–732,922` 读取，`ItemGun.onUpdateClient:322–340` 在手持时请求播放，联机收听结果待测。`teams/GameTypeCTF.java:232–278` 的计分依赖地图旗点的 `EntityFlag` 和对局队伍，未见持有这三个 ID 就能得分 |
| `guns/GEN_BallisticShield.txt:2,16,30,32` · `riotshield` | 旧版将盾放入手持物体系。`GunType.read:955–959` 解析 `Shield`，`guns/raytracing/PlayerSnapshot.java:64–80` 将手持物加入玩家游戏快照，`PlayerHitbox.java:254–268` 处理碰撞结果。不能据此假设其他模组也识别这份快照 |
| `tools/TOOL_card.txt:5–8` 与 `parts/teleportus.txt`、`teleportcn.txt`、`teleportru.txt`、`money.txt`、`rank.txt`、`dogtag.txt` | Card 没有 `Key true`，且 `tools/ItemTool.java:241–253` 的钥匙分支也只见查询。`parts/ItemPart.java:20–58` 提供注册、说明与图标。未发现由这些名字直接触发传送、货币结算或身份验证的 FMUR 实现。外部插件待查 |
| 修理和再充能 | `tools/ToolType.read:75–95,addRecipe:107–115`、`ItemTool.java:168–203` 提供旧载具部件修理及配方入口。已检查的工具配置未见 `Repair true` 或 `RepairVehicles true`，不能用 `blowtorch` 的名称补证 |
| 工作台界面 | `BlockFlansWorkbench.onBlockActivated:60–66` 选择界面，ID 2 由 `CommonProxy.java:129–136` 和 `client/ClientProxy.java:257–269` 分别提供容器和界面。`guns/InventoryGunModTable.markDirty:23–73` 将配件写入栈 NBT，`client/gui/GuiGunModTable.java:133,319` 控制槽位显示。另有 `paintjob/BlockPaintjobTable.java:56–68` 的界面 13。此处用于核实 Detector 的旧入口 |
| 公开配置与实际光效 | `attachments/GADGET_FlashLight.txt:9–10` 开关被注释，实际读取的是 `GRIP_X400.txt:6–7` 等配置中的有效行。`AttachmentType.java:205–210 → client/TickHandlerClient.clientTickStart:922–975` 客户端扫描所见玩家的手持物，写入本地光照，强度常量为 12。`client/KeyInputHandler.java:56,106,175–176` 的默认 T 键只切换布尔值，未见该路径读取此值。另有 `IsLaserPointer` 解析（`AttachmentType.java:278–279`），未证实有对应绘制或同步 |
| 远程画面 | `guns/GEN_SUAVLauncher.txt:21 → bullets/SUAV.txt:54` 用 `enableCameraFollow`。`BulletType.java:363–365`、`client/KeyInputHandler.java:64,82`、`client/FlansModClient.java:300–306`、`EntityBullet.java:350–362` 与 `client/BulletEntityCamera.java:31–75` 共同控制跟随视角。默认长按 O 且聊天窗口关闭，限本地拥有者，松开后恢复。覆盖层见 `client/TickHandlerClient.java:196–215`。没有证明队友能共享视频。`guns/GEN_AR-UAV.txt:24–25` 的两个引用也没有自动获得此前的团队标记能力 |
| 消息隔离 | 跟随画面与可控制对象集合是两种状态。`PlayerData.java:67–68` 为每名玩家持有集合，`network/PacketMissileMCLOSOffset.java:37–45`、`PacketMissileMCLOSAccelerate.java:31–44` 清理死亡引用后遍历整个集合。不能认为按玩家隔离就保证同一玩家的多个对象独立。此处与旧工作台、挂件等仅作历史证据 |

## 多人移植最需要验证的差异

- **名称与 ID。** `PlayerHandler.java:40–44,128–153,175–214` 按用户名区分客户端、服务端，退出时可能保留到对局结束。`PlayerData.playerKilled:177–181` 重置部分动作，没有在该方法清理上述两个集合。应测试死亡后重生、切房、跨维度和旧实体 ID 被复用。
- **卸载与重连。** `EntityGrenade.java:1030–1087` 的 NBT 记录类型、投掷者名称与朝向，初次生成包传输游戏实体 ID。读回时找不到投掷者，下一轮更新会在 160–164 行结束。这个序列没有恢复剩余次数、计时和附着关系的完整记录。持久化不能照搬。
- **反馈的接收范围。** 旧版的计分板、`PlayerData.team`、MCHeli 以及对局规则各自参与不同接口。音效按维度和附近范围投递（`network/PacketPlaySound.java:25–36`），设备角度发给附近玩家，个人提示发给单个玩家，团队标记交给 MCHeli。实际联机要分别验证本人、同队、对手、无队伍、观战以及另一房间的收包和渲染。
- **负载。** `EntityGrenade.java:465–469` 在持续状态中重复发粒子消息，`EntityAAGun.java:621–623` 每次服务端更新都可能广播姿态，旧救援路径还遍历当前世界实体。它们说明了需要测量的成本来源，不能由静态代码给出单机或专用服的容量数字。


## 工作区与客户端快照

静态取证日期为 2026-12-14。逐仓库在子目录执行 Git 状态、远端和 HEAD 核查。当前副本优先于历史文档路径。

|来源|工作区基线与偏差|
|---|---|
|[FMUR](../../FMUR)|本地原先没有该目录，从 [TV90/FMUR](https://gitee.com/TV90/FMUR) 新克隆。`master@a91dbba762d7483e7085354349ac31cebc17b94f`，初检干净，无现有工作区被切换。`FlansMod.java:92,113` 使用 `@VERSION@` 占位，无法由仓库名推定与实包同一构建。|
|[YWZJ Vehicle](../../ywzj_vehicle)|`1.20.1-dev@6170a2261d4d814b14c95524f715cb614dcabde7`，未跟踪的编辑器设置、日志、mcmodsrepo、临时提取和备份等未用作技术依据。相同版本的源码与二进制有差异，见 [04](04-YWZJ与RVP现有能力复用矩阵.md)。|
|[RVP](../../ywzj_rvp)|`master@1959f6789b6621af29aa95fd4c3e72d99492c19a`。跟踪上游 `github/master`，也配置了 Gitee origin。已有变更涉及 `blockbench_plugins/Meshy-法线变换修复` 和 `docs/RVP武器数据模型/RVP包新增参数字段说明.md`，另有未跟踪资产、备份、日志等。核查时 `src`、`build.gradle`、`gradle.properties` 没有状态差异。按根权威包的磁盘实物核对，没有拉取或同步。|
|[BFMC Core](../../bfmc-core)|`main@ef7fd59f7fd5110422dc5d8e4af3ebb71494f40b`，初检干净。作为可选兼容对象查阅。这个 1.20.1 项目不能代替老服端配装、计分或发放规则。|

实包根在 `E:\[Client]BFMC-Client Update 2026-7-4 - 副本\[Client]BFMC-Client Update 2026-7-4\.minecraft\Flan`。使用字面路径读取，按目录遍历，JAR 只读 ZIP 项。没有加载用户提供的模型类或运行旧客户端。

|实际检查范围|结果|
|---|---|
|`BFMC Gun Pack/`|734 份类型 TXT。grenades 48、aaguns 7、tools 34、armorFiles 15、vehicles 5、blocks 21、attachments 94、parts 25、bullets 177、guns 308。另读中英文语言表，资源目录不增加类型数。|
|`Armor/`|14 份 armorFiles 和两个语言表。除属性外不能凭包名认定特殊效果。|
|`BFMC Gun Pack Exp/`|类型目录无 TXT，两个语言表内容为空。存在包描述及资源索引，未把目录名计为新玩法。|
|`BFMCpack/`|94 个 OBJ、39 个 JSON、2 个 MQO，未找到类型 TXT。136 条 `GLTFAnimation` 直接路径去重为 35 条，按大小写均能在此目录找到文件。例 `BFMC Gun Pack/guns/BP_PT_BALD EAGLE.txt:52–53` → `BFMCpack/animations/HG_Reload_2.json`。`types/InfoType.read:147–156 → client/ClientProxy.loadAnimation:356–357 → client/model/animation/gltf/AnimationResourceHandler.addAnimationFile:41–51` 按路径找文件。只验证存在性，不证明渲染成功。|
|`simple parts-content pack-1.7.10-4.10.0.jar`|120 个归档项，39 份 parts、4 份 bullets，tools 仅目录。SHA-256 为 `700f03a920017812bc9a885335dd9546ec23da013a6e2d1a35942f696b65fe37`。本次 Flan 树里未见其他 ZIP/JAR/RAR/7z。|
|同客户端 `mods/Flan's Mod Ultimate-1.58-Reforged.jar` 与 `mods/mcheli/`|JAR 内 `mcmod.info` 写 Minecraft 1.7.10、1.58-Reforged，SHA-256 为 `f51844782fbc47711e41f3d0a7f7af95562b8426da804f36077aaafb08dd35d1`。上文列出抽查的方法和字节码，未将一份客户端当成服务端实装证明。|

**引用检查。** [02](02-战术道具完整玩法清单.md) 收录 791 份类型文本和 791 个区分大小写的 ShortName。扫描 `Ammo`、`Submunition`、`ArtilleryType`、`DropItemOnDetonate` 的直接引用时，`aaguns/MP-APS.txt:3`、`MP-APS-V2 Advanced.txt:3` 都找不到 `mpapsammo`，`guns/US_SR_M40A5.txt:9` 找不到 `762x51flash5rdmag`。`AAGunType.read:199–205` 和 `GunType.read:844–847` 查不到类型就不加入相应列表。不能从这个缺口推断整个设备不工作。`vehicles/` 下五个配置的 `AddGun` 或 `ShootPointPrimary` 引用可归到四个 Stationary 配置，两个外观共用 `kord`。这些是已检查的直接边，不代表外部模组提供的内容、动态脚本、所有素材或所有配方都已验证。

## 许可与资料使用边界

- **玩法研究**只抽取配置事实、交互结果与接口约束，重新设计新模组。新工程不依赖老版类、网络协议和外部模组。
- **代码**查得 [FMUR/LICENSE](../../FMUR/LICENSE) 为 GPL v2 文本，[LICENSE-fml.txt](../../FMUR/LICENSE-fml.txt) 单列 FML 的 LGPL 2.1 或以后版本及例外。仅凭仓库许可证文件不能确定每个文件的授权范围或版本选择。上游 [YWZJ](../../ywzj_vehicle/LICENSE.txt) 与 [RVP](../../ywzj_rvp/LICENSE) 提供 GPL v3 文本，另读 [第三方声明](../../ywzj_rvp/THIRD_PARTY_NOTICES.md)。BFMC 的 `mods.toml:3` 标为 All Rights Reserved。本阶段不复制实现，不给跨版本代码合并或再分发作许可结论。
- **资源**单独核对。实包目录和 simple parts 归档未确认可再分发授权，RVP 主包 `vehicle_pack.meta.json:7` 标 All Rights Reserved，固定设施子包声明保留原条款。不得将旧模型、贴图、音效、语言文件或客户端 JAR 自动带进工程。首件使用已获许可的自有资源，发行前逐件登记来源、作者、许可文本和允许用途，复查实际交付的嵌套依赖与通知。
