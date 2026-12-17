# FGM-148 标枪 · rvp_gadget

## 坐标和挂点

Bedrock geometry 1.12.0，poly_mesh，16 模型单位为 1 格。轴向 +Z 指向筒口，+Y 朝上。以下尺寸按 X × Y × Z 排列，取合盖静止姿态。原点为双握把之间的握持中心。手持模型包含筒内弹，独立弹体以尾端轴心为原点，飞行沿 +Z。

| 模型 | 模型单位 | 格 | 三角面等效数 |
| --- | --- | --- | ---: |
| javelin | 8.0893 × 7.1600 × 24.7090 | 0.5056 × 0.4475 × 1.5443 | 1172 |
| javelin_missile | 7.0380 × 7.0380 × 21.6761 | 0.4399 × 0.4399 × 1.3548 | 124 |

源比例为每 MQO 单位 0.17622174 模型单位。飞行弹保留原弹翼，筒内弹隐藏弹翼并缩入发射筒。

| 骨骼 | Bedrock JSON pivot | 用途 |
| --- | --- | --- |
| root | [0, 0, 0] | 整体放置 |
| weapon | [0, 0, 0] | 持握和后坐，父骨为 root |
| tube | [2.29793, 3.33059, -0.17622] | 可分离筒体，父骨为 weapon |
| clu | [-0.3172, 3.08388, -2.36137] | CLU 目镜 |
| hand_r | [2.45829, 0.0, 0.0] | 右手挂点，移开和接回发射筒 |
| hand_l | [-2.4671, 0.0, 0.0] | 左手挂点，扶稳 CLU |
| missile | [2.29793, 3.33059, -8.03042] | 可隐藏的筒内弹 |
| muzzle | [2.29793, 3.33059, 4.04605] | 筒口轴心，出弹定位 |
| cover_front | [2.29793, 4.69631, 4.04605] | 前盖铰点 |
| cover_back | [2.29793, 5.51574, -18.50328] | 后盖铰点 |

筒口、筒内弹和前后盖随 tube 运动，CLU 和手部标记挂在 weapon。hand_r、hand_l 和 muzzle 为空骨骼。挂接玩家手臂时取当前骨骼变换和枢轴，避免重复加父骨偏移。pivots.json 是转换器的预览坐标，X 与上表相反。

## 动画接入

Bedrock animation 1.8.0，第一与第三人称共用 animation.javelin.<clip>。时间从每段起点算起，帧数按 60 fps 从零折算，以秒为准。events.json 仅是开发对照表，由模组按时间触发。跨帧判断用上次时间小于事件时间且当前时间大于等于事件时间。

| clip | 时长（秒） | 播放 | 事件 |
| --- | ---: | --- | --- |
| idle | 2.2 | 循环 | — |
| equip | 0.44 | 单次 | equip_end 0.44 s（26.40 帧） |
| aim_in | 0.46 | 单次，末帧保持 | scope_ready 0.3864 s（23.18 帧） |
| aim_out | 0.37 | 单次 | — |
| fire | 0.86 | 单次 | launch 0.05 s（3.00 帧） |
| reload | 3.56 | 单次 | open 0.9968 s（59.81 帧）、insert 1.7444 s（104.66 帧）、seated 2.3496 s（140.98 帧）、close 2.8836 s（173.02 帧）、complete 3.56 s（213.60 帧） |
| holster | 0.37 | 单次 | holster_end 0.37 s（22.20 帧） |

- equip、aim_out、reload 结束接 idle 起点。holster 结束移出视野并停止绘制。
- aim_in 在 84% 切入 2D 镜片。Bedrock 的 loop 写作 hold_on_last_frame，SBM 2.6.0 的布尔循环字段按单次解析。请在 AnimationRunner 保留末帧，采样时间上限为 0.46 秒。aim_out 由同一姿势开始。
- 预览坐标下第一人称参考平移为 [-3.84, -4.16, 6.72] 模型单位，aim_in 末帧使 clu 对准 [0, 0, 3.38]。实际相机矩阵、FOV 和手臂绑定需要在客户端确认。
- fire 以 idle 起点为基准，后坐结束回到同一握姿。瞄准发射时可将 weapon 后坐增量叠在瞄准姿势上。launch 同步出弹、播放发射声和隐藏 missile。动作本身将该骨缩小至 0.0001，切换动作后仍需由弹药状态保持隐藏，直至 reload 的 insert 恢复。seated 为完全推入，complete 结束换弹。
- reload 起点播放同名整轨。音效为自主合成的 48 kHz 单声道 Ogg Vorbis。fire_1p、fire_3p、fire_far 按视角和距离选择。locking 与 locked 可按状态循环。

## 贴图与检查

装备 256 × 256，物品 64 × 64 透明底。两张镜片均为 1024 × 1024，中心 (512, 512)，圆角矩形开窗 914 × 708，绿色日间分划。平射和攻顶图标留给运行时。热成像使用浅色分划，仅覆盖画面，场景热成像由模组渲染。按屏幕高度等比绘制并水平居中，宽屏两侧填充 #04070a，倍率只影响场景。

源目录为 D:/MCHR/MCH-Reforged/src/main/resources/mcheli/assets/mcheli 。输入文件和校验值见 sources.json。参考 SBW 的 animations/javelin.animation.json 和同名 geo 文件的分件关系、换弹节奏，参考 JavelinItemModel.java、IglaItemModel.java、ClientEventHandler.kt 的举镜和回弹风格。收放、托手跟进和后坐余摆参考 TACZ 的 animations/rpg7.animation.json。左手稳住 CLU，右手抬离筒体、侧翻下撤、接回入座，再回握。未复制参考工程的关键帧、模型、贴图、音效或图标。图标来自本次模型渲染。

preview.png 为脚本按动画关键帧采样的侧视图，橙点对应右手，蓝点对应左手。reload.gif 为换弹预览。图集前 224 行是发射器，后 32 行是筒内附件，不可直接覆盖原版整图。已使用 SBM 2.6.0 和 RVP 同样的骨骼保留选项进行离线烘焙及 BedrockAnimation.createAnimation 检查。未做游戏内联调。共享转换和校验脚本在 ../fim92，贴图与预览脚本在 ../javelin。重建顺序为 mesh.py、anim.py、audio.py、art.cjs、render.cjs、blockbench.py、check.py、report.py，工作目录为 ywzj_rvp_tactical。
