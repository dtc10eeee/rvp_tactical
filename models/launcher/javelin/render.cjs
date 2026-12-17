const lib="C:/Users/MECHREVO/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/",{createCanvas,loadImage}=require(lib+'@napi-rs/canvas'),{PNG}=require(lib+"pngjs"),fs=require('fs'),D='models/launcher/',A='rvp_gadget/assets/rvp_gadget/',{sin,cos,abs,floor,max,min,ceil,PI}=Math
const save=(c,p)=>{fs.mkdirSync(require('path').dirname(p),{recursive:true});fs.writeFileSync(p,c.toBuffer('image/png'))}
const read=p=>JSON.parse(fs.readFileSync(p,'utf8')),zero=[0,0,0]
function sample(track,t,init=zero){
 if(!track)return init
 let f=Object.entries(track);for(let i=1;i<f.length;i++){
 let [a,u]=f[i-1],[b,v]=f[i];if(t<=+b)return v.map((x,j)=>u[j]+(x-u[j])*max(0,(t-a)/(b-a)))}
 return f.at(-1)[1]
}
function bone(p,track,t){
 if(!track)return a=>a
 let [a,b,c]=sample(track.rotation,t).map((x,i)=>x*PI/180*(i==2?1:-1)),[dx,dy,dz]=sample(track.position,t),[sx,sy,sz]=sample(track.scale,t,[1,1,1])
 return ([x,y,z])=>{
 x=(x-p[0])*sx;y=(y-p[1])*sy;z=(z-p[2])*sz
 let v=y*cos(a)-z*sin(a),w=z*cos(a)+y*sin(a),u=x*cos(b)+w*sin(b)
 return [u*cos(c)-v*sin(c)+p[0]-dx,u*sin(c)+v*cos(c)+p[1]+dy,w*cos(b)-x*sin(b)+p[2]+dz]
 }
}
async function main(){
 let board=createCanvas(960,644),ctx=board.getContext('2d');ctx.fillStyle='#17212a';ctx.fillRect(0,0,960,644)
 for(let [i,k] of ['fim92','javelin'].entries()){
 const dir=D+k+'/',p=read(dir+'pivots.json'),clips=read(A+'animations/bedrock/launcher/'+k+'.json').animations
 for(let [j,id] of [k,k+'_missile'].entries()){
 let geom=read(dir+id+'_tri.json'),tex=PNG.sync.read(fs.readFileSync(A+'textures/equipment/'+id+'.png'))
 async function draw(W,H,az,el,roll,s,clip={},t=0,mid){
 const img=new PNG({width:W,height:H}),depth=new Float32Array(W*H).fill(-1000)
 const pose=bone(zero,clip.weapon,t)
 let all=[],bounds=[Infinity,-Infinity,Infinity,-Infinity]
 for(let [name,faces] of Object.entries(geom)){
 let part=name==='weapon'?a=>a:bone(p[name],clip[name],t)
 let carrier=(p.tube&&['cover_front','cover_back','missile'].includes(name))?bone(p.tube,clip.tube,t):a=>a
 let fn=q=>carrier(part(q))
 function rot(q){
 let [x,y,z]=pose(fn(q)),h=x*cos(az)-z*sin(az),d=z*cos(az)+x*sin(az),v=y*cos(el)-d*sin(el)
 let X=h*cos(roll)-v*sin(roll),Y=h*sin(roll)+v*cos(roll)
 bounds=[min(bounds[0],X),max(bounds[1],X),min(bounds[2],Y),max(bounds[3],Y)]
 return [X,Y,d*cos(el)+y*sin(el)]}
 for(let [pts,uv] of faces)all.push([pts.map(rot),uv])
 }
 let [l,r,b,a]=bounds;let [cx,cy]=mid||[(l+r)/2,(b+a)/2]
 if(!s)s=min(W/(r-l),H/(a-b))*.91
 for(let [pts,uv] of all){
 let [[x,y,z],[u,v,w],[f,g,h]]=pts.map(([x,y,z])=>[W/2+(x-cx)*s,H/2-(y-cy)*s,z*s]),d=(u-x)*(g-y)-(v-y)*(f-x)
 if(abs(d)<.0001)continue
 let nx=(v-y)*(h-z)-(w-z)*(g-y),ny=(w-z)*(f-x)-(u-x)*(h-z),L=.76+.66*max(0,Math.sign(d)*(-.42*nx-.73*ny+.55*d)/Math.hypot(nx,ny,d))+.12*(1-abs(d)/Math.hypot(nx,ny,d))
 for(let Y=max(0,floor(min(y,v,g)));Y<min(H,ceil(max(y,v,g)));Y++)for(let X=max(0,floor(min(x,u,f)));X<min(W,ceil(max(x,u,f)));X++){
 let o=X+Y*W,dx=X+.5-x,dy=Y+.5-y,b1=(dx*(g-y)-dy*(f-x))/d,b2=(dy*(u-x)-dx*(v-y))/d,b0=1-b1-b2
 if(min(b1,b2,b0)<-1e-6)continue
 let Z=b0*z+b1*w+b2*h;if(depth[o]>Z)continue
 let U=k=>max(0,min(255,floor(256*(uv[0][k]*b0+uv[1][k]*b1+uv[2][k]*b2)))),idx=4*(U(0)+256*U(1))
 if(tex.data[idx+3]<30)continue
 depth[o]=Z;for(let k=0;k<3;k++)img.data[4*o+k]=min(255,tex.data[idx+k]*L+4);img.data[4*o+3]=255
 }
 }
 let base=await loadImage(PNG.sync.write(img))
 if(!mid)return base
 let cv=createCanvas(W,H),ctx=cv.getContext('2d');ctx.drawImage(base,0,0)
 for(let [name,color] of [['hand_r','#ffbb53'],['hand_l','#5bdbff']]){
 let [x,y,z]=pose(bone(p[name],clip[name],t)(p[name])),X=x*cos(az)-z*sin(az),Y=y*cos(el)-(z*cos(az)+x*sin(az))*sin(el)
 ctx.fillStyle=color;ctx.strokeStyle='#233340';ctx.lineWidth=2.5;ctx.beginPath();ctx.arc(W/2+(X-cx)*s,H/2-(Y-cy)*s,5,0,2*PI);ctx.fill();ctx.stroke()
 }
 return cv
 }
 let icon=createCanvas(64,64),c=icon.getContext('2d');c.imageSmoothingQuality='high';c.shadowColor='#040812e0';c.shadowBlur=1.1;c.shadowOffsetY=1
 c.drawImage(await draw(384,384,1.36,.25,-.73),0,0,64,64);if(process.argv.includes('--icons'))save(icon,A+'textures/item/'+id+'.png')
 let x=i*480;ctx.fillStyle='#d4dce1';ctx.fillRect(x+3,3+150*j,454,145);ctx.drawImage(await draw(1080,400,1.32,.22,0),x+8,3+150*j,363,128)
 ctx.fillStyle='#7c8b98';ctx.fillRect(x+387,40+150*j,64,64);ctx.drawImage(icon,x+387,40+150*j)
 ctx.fillStyle='#1f3442';ctx.font="bold 14px Consolas";ctx.fillText(id,x+14,141+150*j)
 if(j)continue
 let sheet=createCanvas(1260,1048),ct=sheet.getContext('2d');ct.fillStyle='#18242e';ct.fillRect(0,0,1260,1048);ct.font='bold 19px Consolas';ct.fillStyle='#f5cb86';ct.fillText(k.toUpperCase()+'    /    SBM     •     7 CLIPS',16,28)
 ct.fillStyle='#ffbb53';ct.fillText('●  hand_r',960,28);ct.fillStyle='#5bdbff';ct.fillText('●  hand_l',1100,28)
 for(let [row,[key,clip]] of Object.entries(clips).entries()){
 let n=key.split('.').at(-1),Y=43+row*143
 ct.fillStyle='#e4edf0';ct.font='bold 18px Consolas';ct.fillText(n,10,Y+62);ct.font='15px Consolas';ct.fillText(clip.animation_length+' s',10,Y+88)
 let frames=({idle:[0,.25,.5,.75,1],fire:[0,.05,.118,.37,clip.animation_length],reload:[.12,.21,.37,.49,.61,.76,1],holster:[0,.32,.52,.74,1]})[n]||[0,.22,.5,.77,1]
 for(let [ii,r] of frames.entries()){
 let t=n==='fire'?r:r*clip.animation_length,U=floor(1140/frames.length),X=111+ii*U
 ct.fillStyle=(row+ii)%2?'#c7d3dc':'#dce4eb';ct.fillRect(X,Y,U-3,140)
 let drop=n==='equip'||n==='holster',reload=n==='reload'
 let view=await draw((U-3)*2,280,-1.34,.24,0,reload?7.7:drop?6.7:14.1,clip.bones,t,[reload?-5:i?-7:-4,drop?-6:reload?-4:n.startsWith('aim')?3.6:1.6])
 ct.drawImage(view,X,Y,U-3,140);ct.fillStyle='#30495c';ct.font='13px Consolas';ct.fillText(t.toFixed(3)+' s',X+6,Y+132)
 }
 }
 save(sheet,dir+'preview.png')
 if(process.argv.includes('--gif')){
 const {GifEncoder}=require(lib+'@napi-rs/canvas'),W=640,H=360,cv=createCanvas(W,H),g=cv.getContext('2d'),enc=new GifEncoder(W,H,{quality:8})
 const seq=clips['animation.'+k+'.reload']
 g.imageSmoothingQuality='high'
 for(let frame=0;frame<=ceil(25*seq.animation_length);frame++){
  let time=min(frame*.04,seq.animation_length)
  g.fillStyle='#192733';g.fillRect(0,0,W,H)
  let grad=g.createLinearGradient(0,38,0,H);grad.addColorStop(0,'#edf1f4');grad.addColorStop(1,'#bacbd6')
  g.fillStyle=grad;g.fillRect(0,38,W,313)
  g.font='bold 17px Consolas';g.fillStyle='#fff';g.fillText((i?'FGM-148':'FIM-92')+'   /   RELOAD',15,25)
  g.fillStyle='#ffbb53';g.fillText('● R',298,25);g.fillStyle='#5bdbff';g.fillText('● L',356,25)
  g.fillStyle='#fff';g.fillText(time.toFixed(2)+' / '+seq.animation_length+' s',480,25)
  let view=await draw(1280,626,-1.08,.25,0,i?30:26,seq.bones,time,[i?-8:-2,i?-4:-3])
  g.drawImage(view,0,38,640,313)
  g.fillStyle='#eca54e';g.fillRect(0,H-9,W*time/seq.animation_length,9)
  enc.addFrame(new Uint8Array(g.getImageData(0,0,W,H).data.buffer),W,H,{delay:frame==0||time>=seq.animation_length?570:40})
 }
 fs.writeFileSync(dir+'reload.gif',enc.finish())
 }
 }
 for(let j=0;j<2;j++){
 let x=i*480+230*j;ctx.fillStyle='#52616b';ctx.fillRect(x+3,304,224,224);ctx.drawImage(await loadImage(A+'textures/gui/launcher/'+k+'_scope'+(j?'_thermal':'')+'.png'),x+3,304,224,224)
 }
 ctx.fillStyle='#ddeaf0';ctx.font='bold 18px Consolas';ctx.fillText(i?'FGM-148   /   JAVELIN':'FIM-92   /   STINGER',i*480+10,566);ctx.fillStyle='#93bfbe';ctx.font='15px Consolas';ctx.fillText('DAY                     THERMAL',i*480+10,599)
 }
 save(board,D+'fim92/overview.png')
}
main().catch(e=>{console.error(e);process.exitCode=1})
