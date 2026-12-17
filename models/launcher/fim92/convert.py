from pathlib import Path
import json,math,re,shutil
import numpy as np
from collections import Counter,defaultdict
D=Path(__file__).resolve().parents[1]
A=D.parents[1]/'rvp_gadget/assets/rvp_gadget'
M=Path('D:/MCHR/MCH-Reforged/src/main/resources/mcheli/assets/mcheli')
def load(path):
 s=(M/'models'/path).read_bytes().decode('cp932','replace')
 groups=[]
 for ob in s.split('\nObject "')[1:]:
  name=ob.split('"')[0]
  vs=re.search(r'\bvertex \d+ \{([^}]*)',ob)[1]
  v=np.fromstring(vs.strip(),sep=' ').reshape(-1,3); fs=[]
  for line in re.search(r'\bface \d+ \{([^}]*)',ob)[1].splitlines():
   if 'V(' not in line:continue
   ids=list(map(int,re.search(r'V\(([^)]*)',line)[1].split()))
   uv=re.search(r'UV\(([^)]*)',line)
   fs.append((ids,np.fromstring(uv[1],sep=' ').reshape(-1,2) if uv else np.zeros((len(ids),2))))
  groups.append((name,v,fs))
 return groups
def parts(v,fs):
 a=list(range(len(v)))
 def top(i):
  while i!=a[i]:i=a[i]
  return i
 for ids,_ in fs:
  for i in ids:a[top(i)]=top(ids[0])
 res=defaultdict(list)
 for i in range(len(a)):res[top(i)].append(i)
 return list(res.values())
NEW=Path('E:/载具包（临时）/[Client]BFMC-Client Release S2 测试端V3/.minecraft/mods/mcheli/assets/mcheli')
paths=[NEW/'models/lweapons/fim92.mqo','lweapons/fgm148.mqo','bullets/fgm148.mqo']
if __name__=='__main__':
 for path in paths:
  for i,(name,v,fs) in enumerate(load(path)):
   if len(v):print(i,name,len(fs),v.min(0).round(1),v.max(0).round(1))
   if 'fim92' in path:
    for j,g in enumerate(parts(v,fs)):print(j,len(g),v[g].min(0).round(1),v[g].max(0).round(1))
