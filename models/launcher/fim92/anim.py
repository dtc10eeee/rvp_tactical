"""Authored on the MCHR grip and sight pivots. Animation events stay in sync with LauncherSpec."""
from convert import *
from scipy.interpolate import PchipInterpolator
from scipy.spatial.transform import Rotation
def dump(p,d):
 p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(d,indent=2,ensure_ascii=False,allow_nan=False)+'\n',encoding='utf8')
Z=np.zeros(3);one=np.ones(3)
def rot(r):
 return Rotation.from_euler('xyz',np.array(r)*[-1,-1,1],degrees=True)
def track(frames,step=.05):
 # Shape-preserving samples keep the turnarounds, without tangents bleeding into holds.
 ts,v=zip(*frames);c=PchipInterpolator(ts,np.array(v),axis=0);a={}
 for i,(s,t) in enumerate(zip(ts,ts[1:])):
  count=1 if np.allclose(v[i],v[i+1]) else min(6,math.ceil((t-s)/step))
  for x in np.linspace(s,t,count,endpoint=False):a[f'{x:.4f}']=np.round(c(x),5).tolist()
 a[f'{ts[-1]:.4f}']=np.round(v[-1],5).tolist()
 return a
def motion(rows,step=.05):
 return dict(position=track([(t,p)for t,p,r in rows],step),rotation=track([(t,r)for t,p,r in rows],step))
def grip(n,target):
 return (np.array(target)-P[n])*[-1,1,1]
def build(k):
 global P
 j=k=='javelin'
 P={n:np.array(v)for n,v in json.loads((D/k/'pivots.json').read_bytes()).items()}
 out={};events={}
 def clip(c,L,weapon,extras=None,event=None,loop=False):
  out[f'animation.{k}.{c}']=dict(loop=loop,animation_length=L,bones={'weapon':weapon,**(extras or {})})
  events[c]=event or {}
 view=json.loads((A/f'display/equipment/{k}.json').read_bytes())['transforms']['first_person_right_hand']
 eye=P['clu' if j else 'scope']
 # 180 degree Y display transform. Align the eyepiece, not the launch tube.
 target=np.array(view['translation'])*[16,-16,16]+[0,0,3.38 if j else 4.25]
 cant=-3.8 if j else -6.4
 adsRot=[0,0,cant];aim=(target-rot(adsRot).apply(eye))*[-1,1,1]
 assert np.linalg.norm(rot(adsRot).apply(eye)+aim*[-1,1,1]-target)<1.e-6
 L=2.2 if j else 2
 rows=[]
 for t in np.linspace(0,L,17):
  a=t/L*math.tau;u=math.sin(a);v=1-math.cos(a)
  rows.append((t,[.026*v,.065*u-.014*math.sin(2*a),.026*v],[.21*u,.084*v,.108*math.sin(a*2)]))
 clip('idle',L,motion(rows,.1),loop=True)
 # TACZ shoulder draw: grip leads, support hand catches the last sweep.
 L=.44 if j else .4
 draw=[(0,[2.8,-17,9],[-78,7,-7]),(.19,[1.8,-6.3,6.2],[-51,8,-1]),(.34,[1.24,-2.1,4.1],[-34,3,5]),(.49,[.68,-1.8,2.35],[-25,-1,4]),(.67,[.27,-1.14,.35],[-6.2,-2.8,1.4]),(.82,[-.055,.18,-.16],[1.12,.32,-.8]),(.94,[-.022,.04,-.03],[.24,.2,-.1]),(1,Z,Z)]
 reach=motion([(0,[.6,-4,-1.3],[20,-18,37]),(.31*L,[.83,-3,-1],[15,-15,26]),(.58*L,[-.54,-1,.5],[6,-8,10]),(.76*L,[.04,.11,0],[-1,0,-2]),(.86*L,Z,Z),(L,Z,Z)],.025)
 clip('equip',L,motion([(s*L,p,r)for s,p,r in draw],.02),{'hand_l':reach},{'equip_end':L})
 # SBW-style eased travel plus a distinct off-axis arc for each sight.
 for inward,L in ((True,.46 if j else .42),(False,.37 if j else .33)):
  rows=[]
  for f in sorted(set([i/24 for i in range(25)]+[.84])):
   u=f if inward else 1-f
   q=(u**4/(u**4+(1-u)**4));bow=4*u*(1-u)
   if u>.83:q=1;bow*=max(0,(.9-u)/.07)
   p=aim*q+bow*np.array([.14 if j else -.12,.48 if j else -.31,-.34 if j else -.16])
   r=[(.65 if j else -.72)*bow,-.7*bow,cant*q+(1.4 if j else 2.65)*bow]
   rows.append((f*L,p,r))
  clip('aim_in' if inward else 'aim_out',L,motion(rows),event={'scope_ready':round(L*.84,4)} if inward else {},loop='hold_on_last_frame' if inward else False)
 L=.86 if j else .76
 def hinge(frames):
  return {'rotation':track([(t,[v,0,0]) for t,v in frames],.025)}
 # Separately timed kick, shoulder compression, and alternating roll.
 fire=[(0,Z,Z),(.033,Z,Z),(.05,[.01,.03,-.13],[.3,-.03,-.28]),(.084,[.14,.19,-1.12],[2.8,-.68,-1.15]),(.127,[.12,.31,-.78],[3.65,-.45,-.54]),(.188,[-.03,.09,-.28],[1.15,.23,.94]),(.25,[-.045,-.09,.087],[-.57,.14,.44]),(.32,[.016,-.03,.043],[-.11,-.06,-.36]),(.41,[.01,.025,-.03],[.21,0,-.15]),(.54,[0,-.012,.01],[-.065,.025,.1]),(.68,Z,[0,0,-.03]),(L,Z,Z)]
 recoil=motion([(s,np.array(p)*(1 if j else .81),np.array(r)*(1 if j else .87))for s,p,r in fire],.025)
 clip('fire',L,recoil,{'cover_front':hinge([(0,0),(.042,105),(.108,123),(.21,98),(.39,0),(.43,4),(.48,0)]),
 'missile':{'position':track([(0,Z),(.034,Z),(.05,[0,0,1.15])]),'scale':track([(0,one),(.049,one),(.05,one*.0001),(L,one*.0001)])}},{'launch':.05})
 L=3.56 if j else 3.08
 ev={a:round(q*L,4)for a,q in [('open',.28),('insert',.49),('seated',.66),('close',.81),('complete',1)]}
 def frac(rows):return motion([(t*L,p,r)for t,p,r in rows],.056)
 extra={}
 for name,sign in [('cover_front',1),('cover_back',-1)]:
  d=.05 if sign<0 else 0
  extra[name]=hinge([(q*L,sign*angle)for q,angle in [(0,0),(.104+d,0),(.16+d,74),(.207+d,121),(.23+d,114),(.67+d,114),(.715+d,68),(.76+d,0),(.777+d,4),(.794+d,0),(1,0)]])
 extra['missile']={'scale':track([(0,one*.0001),(ev['insert']-.001,one*.0001),(ev['insert'],one),(L,one)]),
 'position':track([(0,[0,0,-8]),(ev['insert'],[0,0,-8]),(.54*L,[0,0,-6.4]),(.627*L,[0,0,-.55]),(ev['seated'],Z),(L,Z)])}
 if j:
  # Brace the CLU with the left hand. Lift the tube clear of its shoe before it swings.
  body=[(0,Z,Z),(.045,[.22,-.31,.07],[1.1,-1.6,2]),(.132,[.91,-2.16,.18],[10,-10,13]),(.2,[.78,-2.43,.22],[8,-8,8]),(.274,[.96,-3.25,.39],[11,-12,6]),(.327,[.74,-3.02,.63],[12,-9,4]),(.371,[.97,-3.56,.12],[8,-11,7]),(.46,[.75,-3.24,.16],[8,-8,10]),(.56,[.86,-3.19,.25],[7,-8,8]),(.63,[.56,-2.31,.56],[3,-5,9]),(.676,[.66,-2.67,.3],[4,-3,6]),(.719,[.39,-1.42,.73],[1,-4,4]),(.81,[.18,-.45,.24],[-1,1,-2]),(.87,[-.14,.18,-.12],[.7,1,-.7]),(.935,[.04,-.048,.01],[-.19,-.16,.3]),(1,Z,Z)]
  swing=[(0,Z,Z),(.274,Z,Z),(.313,[.37,.87,.9],[-3,-1,-4]),(.348,[2.3,1.42,1.9],[-5,1,-14]),(.387,[5.4,.23,1.4],[2,4,-39]),(.45,[8.3,-9.4,-.5],[14,-7,-91]),(.489,[8.1,-14,-1.9],[16,-9,-108]),(.53,[7.9,-10.2,-1.1],[11,-4,-89]),(.59,[5.2,.62,1.47],[-3,4,-29]),(.63,[2.12,1.24,1.35],[-2.4,2,-8]),(.652,[.38,.77,.37],[-1,0,-2]),(.665,Z,Z),(.676,[0,.095,.03],[.18,0,.3]),(.69,Z,Z),(1,Z,Z)]
  extra['tube']=frac(swing)
  # Calculate the carrying hand in weapon space from the moving tube, then release.
  wrist=[(0,Z,Z),(.137,Z,Z),(.179,[.92,1.21,-.67],[24,7,-18]),(.223,[1.95,3,-.34],[47,-12,-31])]
  socket=P['tube'];hold=socket+[-1.48,-.29,-1.08]
  for f,p,r in swing[1:-1]:
   g=socket+np.array(p)*[-1,1,1]+rot(r).apply(hold-socket)
   wrist.append((f,grip('hand_r',g),np.array([54,-13,-23])+np.array(r)*[.6,.5,.5]))
  wrist.extend([(.735,[1.86,2.9,-.88],[56,-14,-29]),(.785,[1.2,1.8,-.46],[37,-9,-10]),(.844,[-.03,.12,.04],[1,1,2]),(.885,Z,Z),(1,Z,Z)])
  extra['hand_r']=frac(wrist)
 else:
  # Roll the tube up, swing it under, bring the front cap back on the opposite arc.
  body=[(0,Z,Z),(.043,[-.58,-.34,.33],[-5,-2,2]),(.095,[-2.17,-.39,1.3],[20,-7,11]),(.147,[-3.1,-2.31,3.8],[47,-2,-6]),(.209,[-3.64,-5.47,7.3],[67,9,-32]),(.247,[-3.77,-5.84,7.8],[56,14,-37]),(.302,[-2.75,-5,7.44],[5,18,-21]),(.363,[-1.69,-3.74,6.61],[-33,15,-5]),(.409,[-.96,-2.05,4.4],[-25,9,1]),(.462,[-.42,-.76,2.1],[-6,2,-7]),(.503,[.16,-.35,1.49],[2,-4,-16]),(.587,[.31,-.14,1.36],[-1,-8,-28]),(.652,[.4,-.28,1.69],[-3,-10,-34]),(.682,[.23,-.1,1.12],[2,-8,-29]),(.747,[.23,.04,1.31],[2,-5,-23]),(.814,[.14,-.11,.83],[1,-4,-12]),(.88,[-.04,.11,.19],[-.66,.44,1.2]),(.947,[.01,-.04,.05],[.25,-.2,-.68]),(1,Z,Z)]
  cap=[(0,Z,Z),(.104,Z,Z),(.161,[0,0,.25],[67,0,0]),(.213,[0,0,.57],[118,0,-7]),(.26,[-1,.43,1.08],[115,4,-18]),(.32,[-4.5,-1.19,2.6],[85,-15,-52]),(.397,[-6.27,-5.1,2.7],[59,-36,-92]),(.5,[-5.83,-6.02,1.26],[54,-32,-110]),(.579,[-4.83,-2.19,1.5],[72,-23,-68]),(.631,[-2.27,.59,1.31],[102,-5,-28]),(.673,[0,0,.32],[114,0,0]),(.702,Z,[110,0,0]),(.76,Z,Z),(.777,Z,[4,0,0]),(.796,Z,Z),(1,Z,Z)]
  extra['cover_front']=frac(cap)
  wrist=[(0,Z,Z),(.04,Z,Z),(.081,[-.84,1.1,2.7],[19,17,-13])]
  for f,p,r in cap[1:14]:
   point=P['cover_front']+np.array(p)*[-1,1,1]+rot(r).apply([.55,-.34,.05])
   wrist.append((f,grip('hand_l',point),np.array([26,14,-18])+np.array(r)*[.43,-.36,.47]))
  wrist.extend([(.793,[-1,2,4.1],[28,15,-15]),(.84,[-1.13,.52,1.56],[18,5,-9]),(.901,[-.02,-.06,.07],[1,1,0]),(.946,Z,Z),(1,Z,Z)])
  extra['hand_l']=frac(wrist)
 clip('reload',L,frac(body),extra,ev)
 L=.37 if j else .34
 lower=[(0,Z,Z),(.12,[.1,-.16,.04],[-4,.24,-.3]),(.3,[.44,-1.5,.63],[-16,-1,.21]),(.49,[.84,-4.54,2.03],[-32,-3,1.11]),(.68,[1.29,-10.21,3.61],[-51,-4,2]),(.86,[1.53,-22,5.11],[-64,-4,1]),(1,[1.6,-38,5.67],[-69,-4,0])]
 clip('holster',L,motion([(q*L,p,r)for q,p,r in lower],.021),{'hand_l':motion([(0,Z,Z),(.32*L,Z,Z),(.71*L,[-1,-1.6,-.42],[13,-3,11]),(L,[-2,-4,.7],[31,0,27])])},{'holster_end':L})
 dump(A/'animations/bedrock/launcher'/(k+'.json'),{'format_version':'1.8.0','animations':out})
 dump(D/k/'events.json',events)
for k in ['fim92','javelin']:build(k)

