from convert import *
from PIL import Image
import soundfile as sf
import hashlib
for k in ['fim92','javelin']:
 j=k=='javelin';folder=D/k;artifacts=[]
 def add(path):
  p=A/path;assert p.is_file() and p.stat().st_size
  artifacts.append(str(path));return p
 def read(path):
  p=add(path);assert p.stat().st_size<=512*1024
  return json.loads(p.read_bytes())
 def texture(path,n):
  im=Image.open(add('textures/'+path+'.png'));im.load()
  assert im.size==(n,n)
  if path.startswith('item/'):assert im.getpixel((0,0))[3]==0
  if path.startswith('gui/'):
   a=np.array(im)[:,:,3];assert (a[256:768,256:768]<50).mean()>.94 and a[0,0]==255
 def geometry(name,kind):
  m=read('models/bedrock/'+kind+'/'+name+'.json');assert m['format_version']=='1.12.0'
  bones=m['minecraft:geometry'][0]['bones'];names={};vs=[];tris=0
  for b in bones:
   if b['name']!='root':assert b['parent'] in names
   assert b['name'] not in names;names[b['name']]=b['pivot']
   if b['name'] in ('hand_l','hand_r','muzzle'):assert 'poly_mesh' not in b and b['parent']==('tube' if j and b['name']=='muzzle' else 'weapon')
   if 'poly_mesh' not in b:continue
   mesh=b['poly_mesh'];assert mesh['normalized_uvs']
   V,N,U=[np.array(mesh[n])for n in ['positions','normals','uvs']]
   assert np.isfinite(V).all() and np.allclose(np.linalg.norm(N,axis=1),1,atol=.00002) and U.min()>=0 and U.max()<=1
   vs.extend(V)
   for f in mesh['polys']:
    assert len(f)==4
    assert all(0<=a<len(V) and 0<=b<len(N) and 0<=c<len(U) for a,b,c in f)
    for i in ([1] if f[0]==f[3] else [1,2]):
     x,y,z=V[[f[0][0],f[i][0],f[i+1][0]]];assert np.linalg.norm(np.cross(y-x,z-x))>1e-9
     tris+=1
  texture('equipment/'+name,256);texture('item/'+name,64)
  return names,np.ptp(vs,axis=0),tris
 bones,sz,tc=geometry(k,'launcher');_,ms,mc=geometry(k+'_missile','missile')
 assert 1.2<=sz[2]/16<=1.6 and len(bones)==(10 if j else 9)
 for sub in ['_scope','_scope_thermal']:texture('gui/launcher/'+k+sub,1024)
 anim=read('animations/bedrock/launcher/'+k+'.json');assert anim['format_version']=='1.8.0'
 clips=anim['animations'];events=json.loads((folder/'events.json').read_bytes())
 assert len(clips)==7
 rows=[]
 for c,ev in events.items():
  clip=clips['animation.'+k+'.'+c];L=clip['animation_length']
  assert all(0<=t<=L for t in ev.values())
  for b,channels in clip['bones'].items():
   assert b in bones
   for track in channels.values():
    assert all(0<=float(t)<=L and len(x)==3 and np.isfinite(x).all() for t,x in track.items())
  assert clip['loop']==(True if c=='idle' else 'hold_on_last_frame' if c=='aim_in' else False)
  timing='、'.join(f'{a} {t:g} s（{t*60:.2f} 帧）'for a,t in ev.items()) or '—'
  mode='循环' if c=='idle' else '单次，末帧保持' if c=='aim_in' else '单次'
  rows.append(f'| {c} | {L:g} | {mode} | {timing} |')
 def pose(c,i):
  return [list(track.values())[i]for track in clips['animation.'+k+'.'+c]['bones']['weapon'].values()]
 for c in ['idle','equip','aim_out','fire','reload']:assert np.allclose(pose(c,-1),pose('idle',0))
 assert pose('aim_in',-1)==pose('aim_out',0)
 for suffix in ['fire_1p','fire_3p','fire_far','reload','locking','locked']:
  v,s=sf.read(add('sounds/launcher/'+k+'_'+suffix+'.ogg'))
  assert v.ndim==1 and s==48000 and .1<max(abs(v))<1
  if suffix=='reload':assert len(v)/s==events['reload']['complete']
 assert len(artifacts)==15
 name='FGM-148 标枪' if j else 'FIM-92 毒刺'
 scope='clu' if j else 'scope'
 base=M if j else NEW
 source=['models/lweapons/fgm148.mqo','textures/lweapons/fgm148.png','models/bullets/fgm148.mqo','textures/bullets/fgm148.png'] if j else ['models/lweapons/fim92.mqo','textures/lweapon/fim92.png']
 manifest={n:hashlib.sha256((base/n).read_bytes()).hexdigest() for n in source}
 (folder/'sources.json').write_text(json.dumps(dict(base=base.as_posix(),sha256=manifest),indent=2,ensure_ascii=False)+'\n',encoding='utf8')
 def size(s):return ' × '.join(f'{x:.4f}' for x in s)
 data=f"""# {name} · rvp_gadget

## 坐标和挂点

Bedrock geometry 1.12.0，poly_mesh，16 模型单位为 1 格。轴向 +Z 指向筒口，+Y 朝上。以下尺寸按 X × Y × Z 排列，取合盖静止姿态。原点为{'双握把之间的握持中心' if j else '右手握把中心'}。手持模型包含筒内弹，独立弹体以尾端轴心为原点，飞行沿 +Z。

| 模型 | 模型单位 | 格 | 三角面等效数 |
| --- | --- | --- | ---: |
| {k} | {size(sz)} | {size(sz/16)} | {tc} |
| {k}_missile | {size(ms)} | {size(ms/16)} | {mc} |

源比例为每 MQO 单位 {16*(1.51/137.1 if j else 1.50/183.834):.8f} 模型单位。{'飞行弹保留原弹翼，筒内弹隐藏弹翼并缩入发射筒。' if j else '新版原件带前后封口，已重建可动盖和内衬。毒刺弹体按新版筒径简化建模，弹翼只在飞行模型显示。'}

| 骨骼 | Bedrock JSON pivot | 用途 |
| --- | --- | --- |
"""
 roles=dict(tube='可分离筒体，父骨为 weapon',root='整体放置',weapon='持握和后坐，父骨为 root',hand_l='左手挂点，扶稳 CLU' if j else '左手挂点，取下和装回前盖',hand_r='右手挂点，移开和接回发射筒' if j else '右手挂点，持握翻筒',missile='可隐藏的筒内弹',muzzle='筒口轴心，出弹定位',clu='CLU 目镜',scope='侧瞄具中心',cover_front='前盖铰点',cover_back='后盖铰点')
 data+='\n'.join(f'| {n} | {v} | {roles[n]} |' for n,v in bones.items())
 data+=f"""

{'筒口、筒内弹和前后盖随 tube 运动，CLU 和手部标记挂在 weapon。' if j else '除根骨骼外，各部件都挂在 weapon。'}hand_r、hand_l 和 muzzle 为空骨骼。挂接玩家手臂时取当前骨骼变换和枢轴，避免重复加父骨偏移。pivots.json 是转换器的预览坐标，X 与上表相反。

## 动画接入

Bedrock animation 1.8.0，第一与第三人称共用 animation.{k}.<clip>。时间从每段起点算起，帧数按 60 fps 从零折算，以秒为准。events.json 仅是开发对照表，由模组按时间触发。跨帧判断用上次时间小于事件时间且当前时间大于等于事件时间。

| clip | 时长（秒） | 播放 | 事件 |
| --- | ---: | --- | --- |
"""+'\n'.join(rows)+f"""

- equip、aim_out、reload 结束接 idle 起点。holster 结束移出视野并停止绘制。
- aim_in 在 84% 切入 2D 镜片。Bedrock 的 loop 写作 hold_on_last_frame，SBM 2.6.0 的布尔循环字段按单次解析。请在 AnimationRunner 保留末帧，采样时间上限为 {clips['animation.'+k+'.aim_in']['animation_length']} 秒。aim_out 由同一姿势开始。
- 预览坐标下第一人称参考平移为 [-3.84, -4.16, 6.72] 模型单位，aim_in 末帧使 {scope} 对准 [0, 0, {3.38 if j else 4.25}]。实际相机矩阵、FOV 和手臂绑定需要在客户端确认。
- fire 以 idle 起点为基准，后坐结束回到同一握姿。瞄准发射时可将 weapon 后坐增量叠在瞄准姿势上。launch 同步出弹、播放发射声和隐藏 missile。动作本身将该骨缩小至 0.0001，切换动作后仍需由弹药状态保持隐藏，直至 reload 的 insert 恢复。seated 为完全推入，complete 结束换弹。
- reload 起点播放同名整轨。音效为自主合成的 48 kHz 单声道 Ogg Vorbis。fire_1p、fire_3p、fire_far 按视角和距离选择。locking 与 locked 可按状态循环。

## 贴图与检查

装备 256 × 256，物品 64 × 64 透明底。两张镜片均为 1024 × 1024，中心 (512, 512)，{'圆角矩形开窗 914 × 708，绿色日间分划。平射和攻顶图标留给运行时。' if j else '圆形开窗半径 449，琥珀色日间分划。'}热成像使用浅色分划，仅覆盖画面，场景热成像由模组渲染。按屏幕高度等比绘制并水平居中，宽屏两侧填充 #04070a，倍率只影响场景。

源目录为 {base.as_posix()} 。输入文件和校验值见 sources.json。参考 SBW 的 animations/{'javelin' if j else 'igla_9k38'}.animation.json 和同名 geo 文件的分件关系、换弹节奏，参考 JavelinItemModel.java、IglaItemModel.java、ClientEventHandler.kt 的举镜和回弹风格。收放、托手跟进和后坐余摆参考 TACZ 的 animations/rpg7.animation.json。{'左手稳住 CLU，右手抬离筒体、侧翻下撤、接回入座，再回握。' if j else '右手上翻筒身再下摆，左手取下前盖并在装入后带回，最后压盖复位。'}未复制参考工程的关键帧、模型、贴图、音效或图标。图标来自本次模型渲染。

preview.png 为脚本按动画关键帧采样的侧视图，橙点对应右手，蓝点对应左手。reload.gif 为换弹预览。图集前 224 行是发射器，后 32 行是筒内附件，不可直接覆盖原版整图。已使用 SBM 2.6.0 和 RVP 同样的骨骼保留选项进行离线烘焙及 BedrockAnimation.createAnimation 检查。未做游戏内联调。共享转换和校验脚本在 ../fim92，贴图与预览脚本在 ../javelin。重建顺序为 mesh.py、anim.py、audio.py、art.cjs、render.cjs、blockbench.py、check.py、report.py，工作目录为 ywzj_rvp_tactical。
"""
 (folder/'notes.md').write_text(data,encoding='utf8')
 print(name,len(artifacts),'files OK',size(sz),tc,mc)
