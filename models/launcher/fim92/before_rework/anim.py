from convert import *
def dump(p,d):
 p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(d,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
def keys(frames):
 return {f'{t:.4f}':np.around(v,5).tolist() for t,v in frames}
Z=[0,0,0]
for k in ['fim92','javelin']:
 j=k=='javelin';P=json.loads((D/k/'pivots.json').read_bytes());e=np.array(P['clu' if j else 'scope'])
 # Runtime offsets in launcher-local coordinates, before the view transform
 aim=(np.array([0,0,4.65])-np.array([-3.8,-5.4,6.8])-e)*[-1,1,1]
 out={};events={};w=1 if j else -1
 def clip(id,L,frames,ev={},extra={},loop=False):
  bones={'weapon':{'position':keys([(t,p)for t,p,r in frames]),'rotation':keys([(t,r) for t,p,r in frames])},**extra}
  out['animation.'+k+'.'+id]=dict(loop=loop,animation_length=L,bones=bones)
  events[id]=ev
 clip('idle',2.2 if j else 2,[(t*(1.1 if j else 1),[.032*w*math.sin(math.pi*t),.066*math.sin(math.pi*t),.025*(1-math.cos(math.pi*t))],[.19*math.sin(math.pi*t),.09*math.sin(2*math.pi*t),.1*w*(1-math.cos(math.pi*t))]) for t in np.arange(0,2.01,.25)],loop=True)
 l=.44 if j else .4
 clip('equip',l,[(0,[3,-15,-3],[-39,-21,29*w]),(.18*l,[2.7,-11,-2.8],[-32,-19,25*w]),(.52*l,[.78,-2.6,-.5],[-10,-7,11*w]),(.78*l,[-.12,.29,.14],[1.9,.6,-2*w]),(.91*l,[0,.075,.04],[.34,0,-.4*w]),(l,Z,Z)],{'equip_end':l})
 l=.46 if j else .42
 clip('aim_in',l,[(0,Z,Z),(.17*l,aim*.075+[0,-.08,-.1],[-1,1.4*w,1.8*w]),(.4*l,aim*.42+[0,.06,-.22],[.85,2.1*w,3*w]),(.64*l,aim*.86+[0,.1,-.03],[.36,.8*w,1.12*w]),(.84*l,aim*1.008,[.05,.1*w,-.1*w]),(.94*l,aim,Z),(l,aim,Z)],{'scope_ready':round(l*.84,4)},loop='hold_on_last_frame')
 l=.37 if j else .33
 clip('aim_out',l,[(0,aim,Z),(.15*l,aim*.96,[.14,-.4*w,.22*w]),(.45*l,aim*.48+[0,-.12,-.2],[-1,-1.6*w,2*w]),(.75*l,aim*.06+[-.1,-.16,0],[-.61,0,1*w]),(.9*l,[.025,.042,0],[.15,0,-.13*w]),(l,Z,Z)])
 l=.86 if j else .76;f=1.14 if j else .9
 def hinge(ts):return {'rotation':keys([(t,[a,0,0]) for t,a in ts])}
 clip('fire',l,[(0,Z,Z),(.035,Z,Z),(.067,[.09,.17,-.91*f],[3.75*f,-.7,1.1*w]),(.118,[.13,.31,-.74*f],[5.9*f,-1.21,1.72*w]),(.22,[.08,.2,-.27],[3.7*f,-.62,1.1*w]),(.37,[0,-.06,.05],[-.88,.28,-.5*w]),(.5,[-.02,-.04,.024],[-.29,.1,-.12*w]),(.65,[0,.014,0],[.12,0,.04*w]),(l,Z,Z)],{'launch':.05},{'cover_front':hinge([(0,0),(.045,102),(.095,125),(.19,116),(.29,60),(.39,0),(.44,4),(.49,0)]),'missile':{'position':keys([(0,Z),(.036,Z),(.05,[0,0,1.25])]),'scale':keys([(0,[1]*3),(.049,[1]*3),(.05,[.0001]*3),(l,[.0001]*3)])}})
 l=3.56 if j else 3.08
 def T(q):return round(q*l,4)
 ev={a:T(q) for a,q in [('open',.28),('insert',.49),('seated',.66),('close',.81),('complete',1)]}
 tr={}
 for n,sign in [('cover_front',1),('cover_back',-1)]:
  d=.05 if sign<0 else 0
  tr[n]=hinge([(T(t),sign*a)for t,a in [(0,0),(.104+d,0),(.163+d,59),(.207+d,124),(.23+d,116),(.67+d,116),(.72+d,58),(.76+d,0),(.78+d,5),(.8+d,0),(1,0)]])
 tr['missile']={'position':keys([(T(q),[0,0,z])for q,z in [(0,-15),(.49,-15),(.54,-11.4),(.625,-.75),(.66,0),(1,0)]]),'scale':keys([(0,[.0001]*3),(T(.49)-.002,[.0001]*3),(T(.49),[1]*3),(l,[1]*3)])}
 # Left-hand marker travels round the underside to the exposed section of the round.
 def reach(x,y,z):
  return (np.array(P['missile'])+[x,y,z]-P['hand_l'])*[-1,1,1]
 tr['hand_l']={'position':keys([(T(t),v) for t,v in [(0,Z),(.09,Z),(.18,[-1.6,1,-1]),(.29,reach(4,-3,-1)),(.41,reach(3,-3,-9)),(.49,reach(1,-1,-13)),(.54,reach(1,-1,-10)),(.61,reach(1.5,-1.3,-6)),(.68,reach(2,-1.7,-4)),(.79,reach(3,-2,1)),(.91,Z),(1,Z)]]),'rotation':keys([(T(t),v)for t,v in [(0,Z),(.12,Z),(.35,[-12,30,33]),(.53,[17,19,-18]),(.71,[11,11,-15]),(.92,Z),(1,Z)]])}
 clip('reload',l,[(T(t),p,r) for t,p,r in [(0,Z,Z),(.06,[.1,-.36,-.14],[-3,-3,4]),(.16,[-.48,-1.14,.27],[-11,-14,23]),(.26,[-.66,-1.55,.39],[-15,-23,32]),(.35,[-.43,-1.27,.62],[-12,-19,30]),(.48,[-.26,-1.19,.88],[-8,-17,27]),(.58,[-.2,-1.34,.94],[-9,-17,25]),(.66,[-.32,-1.22,1.29],[-8,-14,22]),(.704,[-.25,-1.29,.8],[-10,-16,25]),(.81,[-.32,-1.04,.5],[-6,-8,14]),(.935,[.07,.15,-.07],[1,1,-1.6]),(1,Z,Z)]],ev,tr)
 l=.37 if j else .34
 clip('holster',l,[(0,Z,Z),(.18*l,[-.16,.13,.04],[2,-1,-2*w]),(.5*l,[.91,-3,-1],[-12,8,13*w]),(.79*l,[3,-11,-2],[-32,16,26*w]),(l,[4,-39,-3],[-49,25,36*w])],{'holster_end':l})
 dump(A/'animations/bedrock/launcher'/(k+'.json'),{'format_version':'1.8.0','animations':out})
 dump(D/k/'events.json',events)

