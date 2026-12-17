from convert import *
def put(p,o):
 p.parent.mkdir(exist_ok=True,parents=True)
 if 'minecraft:geometry' in o:
  for b in o['minecraft:geometry'][0]['bones']:
   if 'poly_mesh' not in b:continue
   m=b['poly_mesh']
   for i,n in enumerate(['positions','normals','uvs']):
    seen={};result=[]
    for f in m['polys']:
     for a in f:
      v=tuple(m[n][a[i]])
      if v not in seen:seen[v]=len(result);result.append(v)
      a[i]=seen[v]
    m[n]=result
 data=json.dumps(o,ensure_ascii=False,separators=(',',':'),allow_nan=False)+'\n'
 if 'minecraft:geometry' in o:assert len(data.encode())<=524288;print(p.name,len(data))
 p.write_text(data,encoding='utf-8')
def project(name,kind,model):
 poly=defaultdict(list)
 for b in model:
  if not 'poly_mesh' in b:continue
  m=b['poly_mesh']
  for f in m['polys']:
   for ii in ([f[:3]] if f[3]==f[0] else [f[:3],[f[0],f[2],f[3]]]):
    v=np.array([m['positions'][x] for x,_,_ in ii])*[-1,1,1]
    uv=np.array([m['uvs'][z] for _,_,z in ii])*[1,-1]+[0,1]
    poly[b['name']].append([v.tolist(),uv.tolist()])
 bnds=np.array([p for m in poly.values() for f,t in m for p in f])
 print(name,len(bnds)//3,bnds.min(0).round(3),bnds.max(0).round(3))
 put(D/name.split('_')[0]/(name+'_tri.json'),poly)
 put(A/'models/bedrock'/kind/(name+'.json'),{'format_version':'1.12.0','minecraft:geometry':[dict(description=dict(identifier='geometry.rvp_gadget.'+name,texture_width=256,texture_height=256,visible_bounds_width=5,visible_bounds_height=4,visible_bounds_offset=[0,0,0]),bones=model)]})
def vec(v):return np.around(v,5).tolist()
def bone(n,p=(0,0,0),par=None):
 d=dict(name=n,pivot=vec(np.array(p)*[-1,1,1]))
 if par:d['parent']=par
 return d
def face(b,p,uv):
 if len(p)==4 and np.allclose(p[0],p[1]):p=p[1:];uv=uv[1:]
 if len(p)==4 and np.allclose(p[-1],p[-2]):p=p[:-1];uv=uv[:-1]
 if len(p)==4:
  a=np.round(p,5)
  def area(x,y,z):return np.linalg.norm(np.cross(y-x,z-x))
  if min(area(a[0],a[1],a[2]),area(a[0],a[2],a[3]))<1.e-9:
   p=np.roll(p,1,axis=0);uv=np.roll(uv,1,axis=0)
 for i in ([1] if len(p)==4 else range(1,len(p)-1)):
  v=np.array(p)[[0,i,i+1]];u=np.array(uv)[[0,i,i+1]]
  if len(p)==4:v=np.array(p);u=np.array(uv)
  nn=np.cross(v[1]-v[0],v[2]-v[0]);l=np.linalg.norm(nn)
  if l<1e-9:continue
  m=b.setdefault('poly_mesh',dict(normalized_uvs=True,positions=[],uvs=[],normals=[],polys=[]))
  idx=[]
  for vv,uu in zip(v,u):
   idx.append([len(m['positions']),len(m['normals']),len(m['uvs'])])
   m['positions'].append(vec(vv*[-1,1,1]));m['uvs'].append(vec(uu*[1,-1]+[0,1]))
  m['normals'].append(vec(nn/l*[-1,1,1]));m['polys'].append(idx if len(idx)==4 else idx+[idx[0].copy()])
def mq(b,v,f,u,strip=True):
 face(b,v[f][::-1],(u*[1,.875] if strip else u)[::-1])
def tube(b,x,y,z,prof,N=12,mini=True):
 for (s,r,u),(t,h,w) in zip(prof,prof[1:]):
  for i in range(N):
   def a(j,r,s):return np.array([x+r*math.cos(j*math.tau/N),y+r*math.sin(j*math.tau/N),z+s])
   p=[a(i,r,s),a(i+1,r,s),a(i+1,h,t),a(i,h,t)]
   tex=np.array([[u,i/N],[u,(i+1)/N],[w,(i+1)/N],[w,i/N]])
   face(b,p,tex*[1,.105 if mini else .95]+[0,.884 if mini else .025])
def dart(b,center,L,r,stowed):
 x,y,z=center
 tube(b,x,y,z,[(s*L,q*r,max(.005,min(.995,s))) for s,q in [(0,0),(0,.85),(.02,1),(.17,1),(.18,.94),(.78,.94),(.8,1),(.9,1),(.94,.91),(.98,.62),(1,.19),(1,0)]],12,stowed)
 if not stowed:
  for j in range(4):
   for d in [0,.76]:
    a=j*math.pi/2+.785;sz=1 if d==0 else .68
    p=[[x+math.cos(a)*r*k,y+math.sin(a)*r*k,z+L*(u*sz+d)] for u,k in [(.035,.93),(.02,1+1.25*sz),(.073,1+1.23*sz),(.136,.94)]]
    q=[[.12,.2],[.13,.8],[.14,.8],[.15,.2]]
    face(b,p,q);face(b,p[::-1],q[::-1])
def make(k):
 j=k=='javelin';o=np.array([12.8,-8,17] if j else [2.2,-8,12]);S=16*(1.51/137.1 if j else 1.50/183.834)
 def V(x):return (np.array(x)-o)*S
 cx,cy,z0,z1,r=(-.24,10.9,-97.1,39.96,7.75) if j else (2.155,9.45,-109.50,74.33,4.22)
 scope='clu' if j else 'scope';E=[14.6,9.5,3.6] if j else [14.25,14,15.18]
 pts={'root':[0]*3,'weapon':[0]*3,scope:V(E),'hand_r':V([-1.15,-8,17] if j else [2.2,-8,12]),'hand_l':V([26.8,-8,17] if j else [2.8,-6,38]),'missile':V([cx,cy,(z0+z1)/2]),'muzzle':V([cx,cy,z1]),'cover_front':V([cx,cy+r,z1]),'cover_back':V([cx,cy+(12.4 if j else 6.14),z0+(9.1 if j else 0)])}
 if j:pts={'root':pts['root'],'weapon':pts['weapon'],'tube':V([cx,cy,16]),**pts}
 b={n:bone(n,x,None if n=='root' else 'root' if n=='weapon' else 'weapon') for n,x in pts.items()}
 if j:
  for child in ('missile','cover_front','cover_back','muzzle'):b[child]['parent']='tube'
 for i,(_,v,fs) in enumerate(load(paths[int(j)])):
  if not len(v):continue
  if not j:group={h:g for g,q in enumerate(parts(v,fs)) for h in q}
  for h,(f,u) in enumerate(fs):
   name='weapon'
   if j:
    name='clu' if i<=10 else 'tube'
    if i==12:name='cover_back'
    if i==13:
     if h>=24:continue
     name='cover_front'
     if 0 in f or 17 in f:
      u=(v[f,:2]-[-.24,10.8])*[.005,-.005]+[.57,1.071]
    if i==14 and 72 in f:continue
    # Keep the small raised plate off the white gutter after downsampling.
    if i==14 and 144<=h<=167:
     u=u.copy()
     u[:,0]=.450+(u[:,0]-.442)*.94
     u[:,1]=.028+(u[:,1]-.019)*.84
     if h>=151 and min(u[:,0])>.58:u[:,1]=.045+(u[:,1]-.042)*.46
   else:
    if group[f[0]] in (4,5,16,28,29):name='scope'
    if 2654 in f or 2379 in f:continue
   vv=V(v[f]+([0,0,4.84] if j and i==13 else [0,0,0]))
   mq(b[name],vv,list(range(len(f))),u)
 x,y,_=V([cx,cy,0])
 if not j:
  for n,z,R in [('cover_front',z1,4.23),('cover_back',z0,6.16)]:
   tube(b[n],x,y,V([cx,cy,z])[2],[(a*S,w*S,u) for a,w,u in [(-.43,0,.49),(-.43,R,.52),(.36,R,.54),(.57,R*.957,.48),(.57,0,.55)]])
 # Inner sleeve and lip
 for z,sign in [(z1,1),(z0+9 if j else z0,-1)]:
  R=r if sign==1 else (9.35 if j else 6.14)
  prof=[(-sign*12,R*.94,.02),(-sign*.4,R*.95,.045),(0,R,.047)]
  if sign==1:prof.reverse()
  tube(b['tube' if j else 'weapon'],x,y,V([cx,cy,z])[2],[(a*S,w*S,u)for a,w,u in prof],8 if j else 20)
 missile=bone('missile')
 if j:
  for i,(_,v,fs) in enumerate(load(paths[2])):
   vv=(v-[0,.26449,.34214401])*S
   for f,u in fs:
    if i==0 and f in ([24,18,17,23],[25,19,18,24]):continue
    mq(missile,vv,f,u,False)
    if i==0:
     body=(v-[0,.26449,.3])*[.77,.77,.93]+[cx,cy,-77]
     mq(b['missile'],V(body),f,u*[.25,.125]+[.75,.875],False)
 else:
  dart(missile,[0,0,0],154*S,3.78*S,False);dart(b['missile'],V([cx,cy,-87]),154*S,3.78*S,True)
 project(k,'launcher',list(b.values()));project(k+'_missile','missile',[bone('root'),dict(missile,parent='root')])
 put(D/k/'pivots.json',{n:vec(q) for n,q in pts.items()})
for k in ['fim92','javelin']:make(k)

