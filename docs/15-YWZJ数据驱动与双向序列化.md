# 15　YWZJ 数据驱动与双向序列化

[架构](05-模组总体架构设计.md) · [格式与样例](07-内容包规范与JSON设计.md) · [RVP 对接](08-RVP接口适配方案.md) · [API](14-公开API与BFMC重生信标.md)

**目标是作者能独立改投放方式、替换 RVP 引用、保存后重读，服端能识别旧实例。** 首期只有 C4 和反坦克地雷。两件都用同一种 RVP 引用格式。首期没有自定义弹药库，也不需要独立的投掷预设文件。下面用 `V/` 指 [本体源码](../../ywzj_vehicle/src/main/java/org/ywzj/vehicle)。所有道具类型名均为设计稿。

## 本体的四条读写路径

|路径|源码可核对的位置|适合借鉴的做法和边界|
|---|---|---|
|资源 → 构建对象|`V/custom/VehicleDataManager.java:66–78,99–131` 扫描 vehicles，缓存 JSON 文本，取 type，缺省 generic，查 `VEHICLE_DATA_TYPE_SUPPLIER` 后 parse，补 ID 和名称。`V/all/AllVehicleDataTypes.java:12–31` 将 Gson 反序列化得到的各类 Pojo 送往 build。`V/custom/vehicle/BaseVehicleData.java:91–122` 生成派生值。|引用和原始字段留在配置对象，派生量留在运行对象。本体的缓存先于逐条 parse，异常可跳过。道具目录要在整批验证后才发布。|
|类型与嵌套字段|`V/custom/vehicle/VehicleDataType.java:15–33` 公开 parse。`V/custom/serialize/GsonUtil.java:22–34` 注册适配器，`PartUnitEntrySerializer.java:14–34` 按 type 查注册表，再 parseAndCreate。它和同目录 WeaponInfoSerializer 只实现反序列化。|采用显式类型登记。每个可编辑类型都必须同时有读、写、校验三种操作。不能假定把运行对象交回 Gson 就能还原原文件。|
|存档与初始同步|`V/item/VehicleSpawnItem.java:36–42,77–87` 用 ID 绑定物品。`V/entity/vehicle/AbstractVehicle.java:205–260,280–305,337–384` 读定义、初始化、按部件 ID 恢复 NBT，初次生成另行同步。|物品只引用定义。服端状态按稳定键恢复。登录、追踪、存档不能共用同一份完整对象。|
|编辑与变化同步|`V/client/screen/DecorationSettingsScreen.java:213–229` → `V/network/message/ClientDecorationAction.java:26–103` 和 `ServerDecorationAction.java:67–86`。`V/vehicle/part/DecorationUnit.java:102–146` 有更新及 NBT 双向读写。`V/api/custom/sync/SyncDataSerializer.java:11–41`、`V/custom/sync/SyncDataHolder.java:43–59` 管读写和版本检查。|可参考“请求修改、服务端确认、写状态、更新视图”。这是实例编辑依据，不能据此认定上游支持整包无损写回。`V/custom/sync/PartUnitSyncData.java:42–85` 和 `SyncDataManager.java:80–125` 依赖载具，独立道具不继承。|

本体 `V/custom/CommonAssetsManager.java:33–45,60–106` 固定顺序传三张缓存表并压缩，`V/network/SliceReassembler.java:14–46` 以 256 KiB 分片，重组交回 CommonAssetsManager。`VehicleDataManager.ClientCache:51–60` 再解码。道具使用自己的通道和有界公开视图，不向已有顺序插入第四张表。

另有一处静态风险。`V/custom/serialize/Vec3Serializer.java:9–30` 写侧先创建 `new JsonArray(3)` 再按索引 set。Gson 的容量不保证已有元素。未来道具的三元组写侧依次 add，读侧检查恰好三个有限数字，单独覆盖往返测试。本次没改上游，也没把这一点当作实机报错。

## 提议的定义管线

```mermaid
flowchart LR
    A["当前包 JSON 和来源"] --> B["严格解析文档树"]
    B --> C["EquipmentSpec 配置记录"]
    C --> D["校验组合、引用和上游能力"]
    D --> E["EquipmentDefinition 运行快照"]
    E --> F["只读目录及 API"]
    C --> G["作者修改副本"]
    G --> H["按同一类型写出 JSON"]
    H --> I["重读并比较后导出草稿"]
    I -.明确发布后重载.-> A
```

1. **读入。** 保存来源包、相对路径、原始字节摘要和文档树，校验重复键、大小、格式版本和字段类型。ID 由 namespace 和路径推导。每条错误附带文件与 JSON Pointer。
2. **分派。** `kind` 决定投掷还是放置。`rvp_weapon` 仅保存完整资源 ID。两种入口共享 RVP 外键解析。无上游引用的测试组件按 `type` 分派，`id` 仅在定义内唯一。内建短名只按当前 Schema 处理，未来外部类型使用完整命名空间并在启动期登记。未知类型不加载，禁止根据类名反射。
3. **构建。** `EquipmentSpec` 仅保存作者字段。`build(spec, lookup)` 复核依赖、类型和交接能力，创建不可变定义。RVP 武器索引的引用不能跨代持有。明确区分结构合法、引用存在、行为可用，前两项通过仍不能宣称已有手持 C4 或地雷能力。
4. **发布。** 依照 [07](07-内容包规范与JSON设计.md) 验整批数据，在主线程交换快照并通知订阅者。计算摘要时对象键排序，数组保序，数字规范化，缺省值按语义折算。作者文件的字节摘要用于防止覆盖并发编辑，运行摘要用于识别行为变化，两者分开。上游独立重载须重查能力。
5. **写出。** 提议 `DefinitionCodec<T>.decode / validate / encode`，`EquipmentDocuments.read / edit / exportDraft`。输入为配置记录或可编辑文档副本。禁止序列化实体、武器实例、缓存、绝对路径或构建时派生值。可选字段原来省略且没改时继续省略，保留声明顺序，保证语义一致，不承诺空白和数值拼写逐字一致。
6. **保存。** 默认导出到作者明确指定的新草稿目录，不写游戏目录、上游包、ZIP 或 JAR。按允许根目录校验实际路径和链接，拒绝越界及同名冲突。写临时文件后重新解析、校验并比较，核对源摘要未变，再在同卷原子发布新文件。失败保留原文件和运行快照。修改既有包仍须遵循项目确认与备份规则。普通游戏客户端、BFMC 查询接口均无文件写入权。

### 以两件道具为例

|作者希望改变的内容|改动的位置|读回后应保持不变的内容|
|---|---|---|
|调整 C4 的投掷手感|只改道具定义的 `throw` 子对象|原 RVP 引用、展示、物品实例、上游文件全部不动|
|为反坦克地雷更换合法的 RVP 引用|仅改 `rvp_weapon`，重新核对放置能力|仍为 `placeable`，不得出现投掷字段|
|改展示外观|同 ID 的客户端 display|道具行为摘要不变，已交接的原生实体由 RVP 显示|
|以后调整重生信标配额|定位 `components[id=rally]` 再改 `uses`，不依赖数组下标|颜色、灯光、其他组件和既有实例余额不被直接重写|

## 存储与跨模组边界

|数据|写入者与读取者|恢复原则|
|---|---|---|
|物品 NBT|道具服务写 `definition`、实例 UUID、修订号和格式版本，BFMC 只通过模板 API 发放|预览模板不含可复用实例。按当前定义重新核验。|
|RVP 原生实体|仅 RVP 负责实体状态与存档。道具端最小关联账本含操作号、来源实例、所有者、所属局、世界和上游实体 UUID。|只对账，不凭账本再造实体。区块未加载与实体已结束分开处理。无法重建可信归属就暂停操作，缺少上游生命周期通知时列为接口缺口。|
|自管设备，后续扩展|实体 NBT 保存行为摘要、修订、到期刻，按组件局部 ID 保存类型、状态版本及数据。SavedData 只索引有效租期。|先验格式和定义，再按稳定 ID 恢复，缺失或类型不符进入惰性状态。仅此路径存储自管设备计数。|
|网络与联动|服务端从只读视图筛选允许公开的字段，BFMC 经 [14](14-公开API与BFMC重生信标.md) 取本局视图。|网络协议、API 主版本、定义版本、包 revision、存档格式和实例修订均独立。客户端不能用回传的快照取代服务端校验。|

验收要求见 [11](11-测试与验收方案.md)。当前只有文档结构测试，未实现 Java 编解码器、编辑器、文件保存或存档迁移。
