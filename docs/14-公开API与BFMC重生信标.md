# 14　公开 API 与 BFMC 重生信标

[总览](README.md) · [投放入口](13-投掷与放置道具专项调研.md) · [网络状态](10-多人同步与性能设计.md) · [数据契约](15-YWZJ数据驱动与双向序列化.md)

**联动目标唯一确定为 [bfmc-core](../../bfmc-core)，Minecraft 1.20.1 的 Forge 模组。** 本次复查 `main@ef7fd59f7fd5`。旧服 1.7.10 插件、MCHeli、FMUR 的事件只解释历史体验，不参与新 API。下文引用当前代码的部分为事实，所有 `TacticalApi`、信标和扩展接口均为拟议，尚无工程实现。

**阶段边界。** 首期为 C4、反坦克地雷保留通用目录、发放、归属、权限、关联查询和清场契约。重生信标是检验 API 扩展性的后续用例，不在首期做物品、部署界面或 BFMC 改动。原生 RVP 实体的 retire 先撤销本局授权及关联，实体清理由有权的上游执行，不能承诺仅靠注销关联就能删除实体。

## 1　接入的是部署选点

[需求与配置](../../bfmc-core/docs/需求与配置.md) 466、566、875、897 提到信标类型及提供方预留。当前 `src`、`web/src` 中未检索到 `beacon`、信标或可注册的 SpawnProvider。`arena/DeploymentRules.java:24,32–38` 仅允许 `base/point/mate/seat` 四个类型键和 `foot/vehicle/seat` 等方法。直接加 `spawns.beacon` 会被校验拒绝。这里的“预留”尚不能作为已发布接口调用。

下表相对 [top/tv90/bfmc](../../bfmc-core/src/main/java/top/tv90/bfmc)。选点前后的流程都属于 BFMC。

|步骤|本地已有调用|对重生信标的影响|
|---|---|---|
|死亡与复活准备|`game/GameService.death:230–234` → `game/MatchRoom.death:441–447`，`GameService.respawnCovered:241–244`、`MatchRoom.tick:448–453`、`GameService.respawn:215–225`、`MatchRoom.prepare:229–237`|保留原有死亡、票数、动画确认与等待。设备不能直接复活、改原版出生点或提前传送。|
|生成可选位置|`GameService.Spawn:436–441` 为私有记录，`spawns:482–502` 汇总固定点、队友、友军座位和停放区。`snapshot:693–724,762–774` 只给未部署者构造点位，另计算费用。|由 BFMC 在私有 spawns 内把公开候选转为自己的记录。不要改 `groundSpawnGroups`，机器人也使用它。不能只在客户端加一张图标。|
|玩家选择|`client/BattleScreen:108–124,503–515`，`BfNetwork.send:105–108/handle:78–88`，`GameService.action:289–337`|沿用 BFMC 的 `deploy` 意图，只发选项 ID。服务端绑定发送者与本局，拒绝客户端上传的出生坐标。|
|服务端复核|`GameService.deploy:515–553` 再取 `spawns`，`legal:503–514` 查战区及部分路径的边界、碰撞。`MatchRoom.deployWait:125` 管等待。|再次检查资格、点位、加载状态、支撑、可站立性、区域、职业和费用。选中列表不是预留，不强加载已卸载区块。|
|正式部署|`GameService.deploy:524–536` 处理装备计划、支出、传送与 `ready`，后者更新新生命、部署代次及界面。|信标在成功时才消费一次。等待重生的玩家未部署，不能用 `combatReady` 判断能否选择自己的信标。|
|载具局差异|`GameService:443–447,503–514,538–553,762–774`，`rules/VehicleSupply.selectedModel:130,spawnSelected:396–398,spawnVehicle:439–453`。没有主动选车时可能使用 fallback。|首轮建议只在 `infantryOnly` 开启信标。混合局需要专门徒步路径，校准费用、可用性和强制载具兵种，不能让选择信标隐式生成载具。|

## 2　API 由道具模组发布，BFMC 负责调用

建议 `org.ywzj.rvp.tactical.api` 为唯一对外包，提供轻量 API 编译产物和运行模组中的同一套类。BFMC 编译期使用 `compileOnly`，运行只由道具模组提供一份类。BFMC 通过可选集成类加载并在双方初始化完成后检查契约版本。道具公共 API 不导入任何 BFMC 私有类型、客户端类、RVP 内部实现或裸 JSON 运行对象。由 BFMC 提供上下文实现，避免道具和 BFMC 互为必需依赖。

```mermaid
flowchart LR
    B["BFMC 1.20.1 集成模块"] -->|查询与预留| A["拟新增 TacticalApi v1"]
    B -->|注册对局上下文| C["拟新增 MatchContextProvider"]
    A --> S["道具目录与部署服务"]
    S -->|按操作重新取资格| C
    S -->|只读生命周期事件| B
    S -->|已核验的游戏能力| R["现有 RVP"]
```

**拟定的服务端契约。** 调用点按物理服务器实例获取 `TacticalApi.forServer(MinecraftServer)`。以下签名用短名描述，均未在上游实现。第一批随使用者一起落地，禁止只放空方法或返回假成功。

|公开面|拟议方法|谁来调用及保证|
|---|---|---|
|功能发现|`apiVersion()`、`supports(ResourceLocation capability)`|BFMC 校验主版本和 `rvp_tactical:respawn_point` 能力。能力缺失时不展示、不接受部署。已配置为必需时启动报错。|
|道具定义|`catalog().find(id)`、`list(kind)`、`revision()`|只读 `DefinitionView`，含 ID、入口、展示键和公开能力。用于 BFMC 配装选项、验证引用、重载失效。|
|物品发放|`items().template(definitionId)`、`materialize(template, recipient, grantId)`、`inspect(stack)`|模板只有定义 ID，发放时产生新的实例 UUID。`grantId` 由 BFMC 标识一次发放，重复请求只返回已处理状态，不再造一件。不得将模板视为可控制设备的凭据。|
|对局与授权|`registerMatchContext(provider)`、`provider.contextOf(player, purpose)`、`provider.mayPlace(player, pos, definitionId)`|BFMC 返回当前局、队伍、小队、玩家阶段和部署代次。purpose 分放置、控制、查询重生点、最终部署。未知时拒绝对局能力。|
|部署物|`deployments().find(scope, deploymentId)`、`listOwned(scope, playerId)`、`retire(scope, id, reason)`、`endMatch(scope)`|仅服务端可信联动调用。返回不可变公开视图。清场与注销具备幂等性。管理查询不得原样发给客户端。|
|信标查询|`respawnPoints().listFor(viewer)`、`tryReserve(viewer, key, requestId)`|只为指定玩家返回获准候选。预留复查身份、余量和设备修订。`viewer` 必须是服务器玩家。|
|信标结算|`commit(reservationId, requestId)`、`cancel(reservationId, requestId, reason)`|只能由原部署事务完成。重复提交返回同一终态，取消不扣次数，已提交不能靠取消恢复。|
|生命周期|`onPlaced`、`onLanded`、`onRetired`、`onAvailabilityChanged`、`onCatalogPublished`|只读完成事件，含事件号、作用域、实例及修订。供 BFMC 刷新当前房间、清账、统计。监听抛错不能回滚已经提交的效果。|
|后续扩展|`registerComponentType(id, codec, handler)`、`registerUsePolicy(policy)`|在有外部组件时开放启动期注册，重复 ID 拒绝，加载前冻结。同步的前置策略只能追加限制，不能授予超出原系统的权限。|

服务端变更必须在主线程。查询返回限定长度、不可变、排序稳定的快照。写操作返回明确结果，如 `OK`、`WRONG_MATCH`、`STALE`、`FORBIDDEN`、`FULL`、`UNLOADED`、`EXPIRED`、`UNAVAILABLE`。不向未授权玩家透露隐藏点位。版本号、能力 ID 和原因码独立于网络协议。BFMC 不持有实体引用，不反射内部字段，不保存返回对象当永久权限。关闭服务端或集成卸载时注销订阅。

### 首期两件道具对 BFMC 暴露什么

|拟议服务|可对外提供的结果|由谁决定|
|---|---|---|
|`catalog().find(id)`|`kind`、显示键、当前可用性、原因码与目录代次|BFMC 可以据此过滤配装。查询不泄露运行对象，不授予使用权。|
|`deliveries().find(scope, operationId)`|交接状态、来源实例、已确认的上游 UUID 和修订号|道具服务只返回该局授权视图。按操作号核对失败重试，结果未知时不重复执行。|
|`onDeliveryCommitted`、`onDeliveryRejected`、`onLinkRetired`|操作号、定义、所属局、操作者、结果和事件号|BFMC 按事件号幂等统计。交接成功只代表实体入世，关联失效也不能冒充实体已结束。|
|`endMatch(scope)`|已撤授权数量、待上游确认清理的关联、失败原因|BFMC 负责局终通知。道具服务撤权并核对 RVP 回执，不能向 BFMC 报告未经证实的清场成功。|

接口使用公开值对象。对局侧无需了解 RVP 内部类、访问实体字段或传入投掷参数。由服务端根据实际手持栈和已发布配置生成意图，避免多个模组各自修改同一份参数。以下重生用例单独受能力开关控制。

## 3　作用域和存续策略

|拟议值对象|最少数据与约束|
|---|---|
|`MatchScope`|`roomId`、`matchId`、维度键、世界会话。BFMC 的 `MatchRoom:259` 用 UUID 生成字符串，保留原值。即便可解析为 UUID，也须由已接入的权威提供方确认和 RVP 是同一局。|
|`MemberContext`|玩家 UUID、阵营、小队、是否已部署、当前部署代次、当前资格。`GameService:98–102,118–135` 有相关查询。`MatchRoom.assignSquad:141–145` 会调整小队，0 或未知不能当公共小队。|
|`RespawnPointView`|稳定 deployment UUID、设备修订、所属局、显示键、可站立位置候选、可用性与有效期。对客户端只投影已授权的选项。建议选项 ID 为 `beacon:<uuid>:<revision>`，标识失效即拒绝，不能据旧 ID 自动选择替代点。|
|`Reservation`|服务端生成的令牌、请求号、玩家、局、设备 UUID、候选版本和短期截止刻。首版同设备最多一笔在途，预留时不扣费、不减永久余额。|

**重生信标是普通死亡清理规则的例外。** 建议后续的重生信标作用于本局原阵营、本人及当前同一有效小队。允许部署者死亡后仍作为重生候选。保留的是设备在局内的资格，原生命的控制权和按键会话仍撤销。选择点位时重查队伍、归属、小队、区域和剩余次数，不要求旧 `deploymentStamp` 与新生命相同。切房、换边、换维度、离线、换局、到期或被清场立即撤销。小队变动立即重算资格，不能把原小队信标自动带给新小队。普通测试信标没有重生能力，其他设备默认按 [10](10-多人同步与性能设计.md) 处理。上述共享范围与死亡保留属于推荐规则，待确认。

```mermaid
sequenceDiagram
    participant P as 等待部署玩家
    participant B as BFMC 服务端
    participant T as Tactical API
    B->>T: listFor 玩家
    T-->>B: 本局可见候选与修订号
    B-->>P: 部署页快照
    P->>B: deploy 和选项 ID
    B->>B: 复核局、身份、等待、职业、空间与费用
    B->>T: tryReserve 玩家、候选、操作号
    alt 权限变化或位置失效
      T-->>B: 拒绝并刷新候选
    else 预留成功
      T-->>B: 短期令牌
      B->>B: 最终合法性检查和徒步部署
      alt 部署完成
        B->>T: commit 同一操作号
      else 部署失败或中止
        B->>T: cancel 同一操作号
      end
    end
```

信标初版只允许同一主线程内完成的徒步部署。预留后冻结该次余额，执行最终复查，已成功的部署必须能以令牌结算，即使设备在回调中退出也保留这笔结算记录。`commit` 不应重新要求玩家此时仍未部署。失败释放预留，若已经扣费须由 BFMC 负责补偿。重入、超时和关服时对未决项做对账，结果未知不能自动再部署。不能把两个模组的存档写入视为原子事务。

## 4　接入时实际要改动的地方

1. **配装与模板。** `game/ConfigurationChecks.item:187–204` 对非特定模组只保证注册项和标签可解析。`ClassLoadouts:199–217` 缓存模板，`PlayerKit.resolve/equip:98–119` 复制栈。模板内放实例 UUID 会复制相同身份。建议 BFMC 校验目录引用，在最终装备副本授权时生成独立实例。费用和兵种由 BFMC 保留。
2. **冒险模式。** `PlayerKit.equip:117` 和 `MatchRoom.prepare:231` 都设置 ADVENTURE。Forge 47.4.13 源码包 `patches/net/minecraft/world/item/ItemStack.java.patch:89–99` 与 `net/minecraftforge/common/ForgeHooks.java:568–580` 在服务端放置调用之前有建造权限与可放置标签检查。不能只在创造模式验证 `useOn`。建议只对本模组实体道具使用 `Item.use` 与服务端方块选取，或在合法放置面由 `useOn` 进入同一服务。尊重交互取消、地图区域和保护，不授予建造权限。`GameService.interact/fieldVehicle:257–278` 已有未部署取消和载具物品专用逻辑，不能借用载具标签冒充载具。两个事件不能重复消费或在被拒绝后回退重试。
3. **BFMC 的最小接线。** 由 BFMC 侧新增可选集成模块，向本 API 注册提供方，`GameService.spawns` 追加候选，`deploy` 徒步分支接入预留和提交。`DeploymentRules.validate` 增加类型键 `beacon`，方法复用 `foot`。`GameService.snapshot` 单独计费用。`ConfigurationEffects:245–255` 只把动态候选算作有条件可用。
4. **UI 与配置。** `client/DeploymentMap:469–494,656–667` 核对绘制、命中和失效，`client/DeploymentConfigForm:23`、`web/src/pages/PresetForm.vue:52` 与双语资源补开关。`BfNetwork:20–23` 当前主协议为 18，若请求或快照语义变化，按 BFMC 约束同步升级、同版验收。`snapshot` 有部署候选，`tactical:777–784` 不能代替候选刷新。
5. **可选依赖。** 本地 BFMC 0.1.0 低于本地 RVP 对可选 bfmc 的 `[0.1.2,)` 声明。此处描述本地源码可能的接入位置，不宣称这两件产物已能同服运行。首期用测试提供方先验证 API，再按兼容发行版复查。修改 BFMC 或 RVP 须单独确认，本轮没有修改。

## 5　联动验收

- 同一配装发给两人，定义 ID 一致，实例 UUID 不同。普通信标不会出现在部署页。
- 玩家 A 放下重生信标后死亡，等 BFMC 正常返回部署页才可见。本人、同小队、其他小队、同名异房阵营、观战者分别核对服务端收件人和界面。
- 同一份剩余名额被两人同时选择，仅一笔提交。客户端反复点击、丢失应答后重试、旧房间发包都不多扣次数或费用。
- 选点后移除设备、区块卸载、空间被占、点位过期或换局，拒绝且刷新。失败不传送、不消耗，已提交操作不重放。
- 纯步兵局先通。混合局默认不提供信标，不误生成 fallback 载具。没有道具模组时 BFMC 原有部署流程仍能工作。
