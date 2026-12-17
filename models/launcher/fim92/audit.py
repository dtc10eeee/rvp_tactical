from convert import *
import base64,hashlib
from PIL import Image
for k in ('fim92','javelin'):
 folder=D/k
 bb=json.loads((folder/f'{k}.bbmodel').read_bytes())
 m=json.loads((folder/'sources.json').read_bytes())
 for path,sha in m['sha256'].items():
  assert hashlib.sha256((Path(m['base'])/path).read_bytes()).hexdigest()==sha
 assert base64.b64decode(bb['textures'][0]['source'].split(',')[1])==(folder/f'{k}_atlas.png').read_bytes()
 for n in (k,k+'_missile'):
  assert (folder/f'{n}_atlas.png').read_bytes()==(A/f'textures/equipment/{n}.png').read_bytes()
 corners=[]
 for mesh in bb['elements']:
  for f in mesh['faces'].values():
   assert f['texture']==0
   for i in ([0,1,2,2,3,0] if len(f['vertices'])==4 else [0,1,2]):
    n=f['vertices'][i]
    corners.append([*((np.array(mesh['vertices'][n])+mesh['origin'])/16),*(np.array(f['uv'][n])/256)])
 a=np.array(corners);b=np.fromfile(folder/'launcher_baked.bin',dtype='>f4').reshape(-1,5)
 assert a.shape==b.shape and np.max(abs(a-b))<1e-6
 timing=json.loads((folder/'events.json').read_bytes())
 spec=json.loads((A.parents[1]/'data/rvp_gadget/equipment'/f'{k}.json').read_bytes())
 def specs(obj):
  if isinstance(obj,dict):
   if 'events'in obj and 'clips' in obj:yield obj
   for v in obj.values():yield from specs(v)
 config=next(specs(spec))
 assert config['events']==dict(scope_ready=timing['aim_in']['scope_ready'],launch=timing['fire']['launch'],reload_insert=timing['reload']['insert'],reload_complete=timing['reload']['complete'])
 assert {c['name']for c in bb['animations']}==set(config['clips'].values())
 g=Image.open(folder/'reload.gif')
 for ix in range(g.n_frames):g.seek(ix);g.load()
 print(k,'corners',len(b),'max pixel diff',np.max(abs(a[:,3:]-b[:,3:]))*256,'GIF frames',g.n_frames,'events OK')

