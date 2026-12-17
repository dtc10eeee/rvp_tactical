from convert import *
import soundfile as sf
from scipy.signal import butter,sosfilt
folder=A/'sounds/launcher';folder.mkdir(exist_ok=True,parents=True)
rng=np.random.default_rng(5712);rate=48000
def init(seconds):
 global t,a
 t=np.arange(round(seconds*rate))/rate;a=np.zeros(len(t))
def fl(x,f,kind='lowpass'):
 return sosfilt(butter(3,f,btype=kind,fs=rate,output='sos'),x)
def noise(l,h):
 v=fl(rng.normal(size=len(t)),[l,h],'bandpass')
 return v/v.std()
def env(s,d,r=.002):
 u=(t-s).clip(0)
 return np.exp(-u/d)*(-np.expm1(-u/r))
def save(name,x,peak=.82):
 x=x.copy()
 x[:180]*=np.linspace(0,1,180);x[-960:]*=np.linspace(1,0,960)
 x=np.tanh(x*1.45/np.max(abs(x)));x*=peak/max(abs(x))
 p=folder/(k+'_'+name+'.ogg')
 sf.write(p,x,rate,format='OGG',subtype='VORBIS')
 v,s=sf.read(p);print(p.name,len(v)/s,round(max(abs(v)),3))
 assert s==rate and v.shape==x.shape and max(abs(v))<.999
for k,j in [('fim92',0),('javelin',1)]:
 ev=json.loads((D/k/'events.json').read_bytes())['reload']
 q=.81 if j else 1
 for i,tag in enumerate(['fire_1p','fire_3p','fire_far']):
  init(2.14+.36*i+.16*j)
  s=.067 if j else .026
  if j:a+=env(.003,.043)*(.83*noise(200,3300)+np.sin(760*t))
  a+=env(s,.052/q,.001)*(noise(1200,13900)*.72+noise(290,1350)*.84)
  u=t-s
  a+=env(s,.15/q,.004)*(2.25*np.sin(2*np.pi*q*(54*u-4.3*np.exp(-u/.036)))+1.41*noise(44,234))
  a+=env(s+.013,.29/q,.036)*(noise(120,750)*1.55+.68*noise(650,5300)+.21*noise(3500,12000))
  a+=env(s+.072,.26,.07)*np.sin(2*np.pi*q*(400*t-42*t*t))*.14
  for d,g in [(.098,.16),(.184,.11),(.365,.07),(.51,.034)]:
   n=int(rate*d);a[n:]+=g*fl(a[:-n],2200)
  a+=env(.13,.53,.08)*noise(72,390)*(.21+.2*i)
  save(tag,fl(a,[16000,5600,1190][i]),[.84,.8,.7][i])
 init(ev['complete'])
 def click(s,g):
  global a
  a+=g*(env(s,.009,.0004)*noise(800,8500)+.57*env(s,.031)*noise(105,570))
  for f in [450,1280,2810]:
   a+=g*.26*np.sin(2*np.pi*q*f*(t-s))*env(s,.031)
 for s,g in [(.104,.52),(.154,.45),(.207,.51),(.257,.68),(.49,.37),(.63,.4),(.66,1),(.676,.52),(.76,.7),(.81,.88),(.824,.51),(.912,.26)]:
  click(s*ev['complete'],g)
 for l,h,g in [(.01,.12,.08),(.28,.46,.09),(.49,.66,.23),(.716,.8,.11),(.822,.96,.10)]:
  b=(t/ev['complete']-l)/(h-l);a+=g*np.sin(np.pi*b.clip(0,1))*(noise(185,1440)+.32*noise(1200,5600))
 save('reload',a,.68)
 for lock in [False,True]:
  init(1.2 if j else 1.)
  pulse=.4 if j else .25
  for s in np.arange(0,t[-1],pulse):
   for off,f in ([(0,720),(.111,960)] if j else [(0,1190)]):
    u=t-s-off;length=(.162 if j else .185) if lock else (.08 if j else .096)
    f=([1440,1080][j] if lock else f)
    if lock and off:continue
    if lock:length=pulse*.95
    window=np.sin(.5*np.pi*(u/.009).clip(0,1))*np.sin(.5*np.pi*((length-u)/.022).clip(0,1))
    phase=2*np.pi*f*u+(0 if lock else 1.8*np.sin(35*u))
    a+=window*(np.sin(phase)+.18*np.sin(2*phase)+.045*np.sin(3*phase))
  save('locked' if lock else 'locking',a,.21 if lock else .18)

