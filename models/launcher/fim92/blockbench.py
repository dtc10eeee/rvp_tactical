from pathlib import Path
from uuid import uuid5,NAMESPACE_URL
import base64,json
D=Path(__file__).resolve().parents[1]
A=D.parents[1]/'rvp_gadget/assets/rvp_gadget'
def read(p):return json.loads(p.read_bytes())
def flip(v):return [-v[0],*v[1:]]
def build(k):
 def uid(s):return str(uuid5(NAMESPACE_URL,'rvp_gadget/'+k+'/'+s))
 bones=read(A/f'models/bedrock/launcher/{k}.json')['minecraft:geometry'][0]['bones']
 clips=read(A/f'animations/bedrock/launcher/{k}.json')['animations']
 img=(A/f'textures/equipment/{k}.png').read_bytes()
 assert img==(D/k/f'{k}_atlas.png').read_bytes(),f'{k} texture mismatch, rebuild art.cjs first'
 tex=dict(name=k+'.png',id='0',uuid=uid('tex'),width=256,height=256,uv_width=256,uv_height=256,mode='bitmap',source='data:image/png;base64,'+base64.b64encode(img).decode())
 bb=dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=k,model_identifier=k,resolution=dict(width=256,height=256),textures=[tex],elements=[],outliner=[],animations=[])
 groups={};zero=[0,0,0]
 for b in bones:
  n=b['name'];o=flip(b['pivot'])
  g=groups[n]=dict(name=n,uuid=uid(n),origin=o,rotation=zero,children=[],isOpen=n in ('root','weapon'),export=True,visibility=True)
  (groups[b['parent']]['children'] if 'parent' in b else bb['outliner']).append(g)
  if 'poly_mesh' not in b:continue
  m=b['poly_mesh']
  verts={};faces={}
  for i,f in enumerate(m['polys']):
   if f[0]==f[3]:f=f[:3]
   uv={}
   for a,_,u in f:
    key=f'{a:06x}'
    verts[key]=[round(x-y,7) for x,y in zip(flip(m['positions'][a]),o)]
    x,y=m['uvs'][u];uv[key]=[round(x*256,6),round((1-y)*256,6)]
   assert len(uv)==len(f)
   faces[f'{i:06x}']=dict(vertices=list(uv),uv=uv,texture=0)
  mesh=dict(name=n+'_mesh',uuid=uid(n+'_mesh'),type='mesh',origin=o,rotation=zero,vertices=verts,faces=faces,visibility=True,export=True)
  bb['elements'].append(mesh);g['children'].append(mesh['uuid'])
 for name,c in clips.items():
  clip=dict(name=name,uuid=uid(name),loop={False:'once',True:'loop','hold_on_last_frame':'hold'}[c['loop']],override=False,snapping=60,length=c['animation_length'],animators={})
  for n,channels in c['bones'].items():
   frames=[]
   for ch,track in channels.items():
    for time,v in track.items():
     frames.append(dict(uuid=uid('/'.join([name,n,ch,time])),channel=ch,time=float(time),color=-1,interpolation='linear',data_points=[dict(zip('xyz',map(str,v)))]))
   clip['animators'][groups[n]['uuid']]=dict(name=n,type='bone',keyframes=sorted(frames,key=lambda f:f['time']))
  bb['animations'].append(clip)
 out=D/k/(k+'.bbmodel')
 out.write_text(json.dumps(bb,separators=(',',':'),allow_nan=False),encoding='utf8')
 d=read(out)
 assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==img
 assert len(d['animations'])==7 and len(groups)==(10 if k=='javelin' else 9)
 counts=0
 for c in d['animations']:
  src=clips[c['name']]
  assert c['length']==src['animation_length']
  for gid,a in c['animators'].items():
   n=a['name'];assert gid==groups[n]['uuid']
   for f in a['keyframes']:
    assert [float(f['data_points'][0][axis])for axis in 'xyz']==src['bones'][n][f['channel']][format(f['time'],'.4f')]
    counts+=1
 assert counts==sum(len(t)for c in clips.values() for b in c['bones'].values() for t in b.values())
 print(out,out.stat().st_size,'bytes',counts,'keys',sum(len(f['vertices'])-2 for m in d['elements'] for f in m['faces'].values()),'triangles')
for k in ['fim92','javelin']:build(k)
