const lib="C:/Users/MECHREVO/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/",{createCanvas,loadImage}=require(lib+'@napi-rs/canvas'),{PNG}=require(lib+"pngjs"),fs=require('fs'),M='D:/MCHR/MCH-Reforged/src/main/resources/mcheli/assets/mcheli/textures/',D='models/launcher/',A='rvp_gadget/assets/rvp_gadget/textures/',{sin,cos,abs,floor,max,min,ceil,PI}=Math
const save=(c,p)=>{fs.mkdirSync(require('path').dirname(p),{recursive:true});fs.writeFileSync(p,c.toBuffer('image/png'))}
let seed=842;const r=()=>((seed=Math.imul(seed,1664525)+1013904223>>>0)/4294967296)
function skin(c,y,h,j){
 for(let x=0;x<256;x++){
 let a=x/256,b=a<.047||a>.915?[23,34,38]:a<.09||a>.78?[62,69,59]:[104,112,79]
 if(a>.92)b=[26,59,65]
 if((a>.195&&a<.22)||(a>.735&&a<.748))b=[239,177,45]
 if(a>.77&&a<.788)b=[166,71,39]
 if([.11,.33,.49,.755,.801,.905].some(t=>abs(t-a)<.004))b=[30,33,28]
 for(let i=0;i<h;i++){
 let f=i/h,L=.93+.085*cos(f*8*PI)+.05*r();let q=b.map(v=>v*L)
 if(a>.925)q=q.map(v=>v+150*Math.exp(-((a-.968)**2*1900+(f-.27)**2*170)))
 c.fillStyle='rgb('+q.map(x=>x|0).join(',')+')';c.fillRect(x,y+i,1,1)
 }
 }
}
async function bake(){
 for(let [id,file] of [['fim92','fim92'],['javelin','fgm148']]){
 for(let missile of [false,true]){
 let k=id+(missile?'_missile':''),canvas=createCanvas(256,256),c=canvas.getContext('2d');c.imageSmoothingQuality='high'
 if(!missile||id=='javelin'){
 let src=await loadImage(id=='fim92'?'E:/载具包（临时）/[Client]BFMC-Client Release S2 测试端V3/.minecraft/mods/mcheli/assets/mcheli/textures/lweapon/fim92.png':M+(missile?'bullets/':'lweapons/')+file+'.png')
 c.drawImage(src,0,0,256,missile?256:224)
 if(!missile)skin(c,224,32)
 if(!missile&&id==='javelin')c.drawImage(await loadImage(M+'bullets/fgm148.png'),192,224,64,32)
 }else skin(c,0,256)
 save(canvas,A+'equipment/'+k+'.png')
 save(canvas,D+id+'/'+k+'_atlas.png')
 }}
}
function scope(j,th){
 let cv=createCanvas(1024,1024),c=cv.getContext('2d'),col=th?'#fff3cb':j?'#95ffc1':'#ffbc67',soft=th?'#cbd1da':j?'#dcffec':'#fff1cb'
 function stroke(path,w=2,clr=col){for(let s of [0,1]){c.lineWidth=s?w:w+2;c.strokeStyle=s?clr:'#000b';c.beginPath();path();c.stroke()}}
 function line(x,y,u,v,w=2,clr=col){stroke(()=>{c.moveTo(x,y);c.lineTo(u,v)},w,clr)}
 function arc(x,y,R,a=0,b=Math.PI*2,w=2,clr=col){stroke(()=>c.arc(x,y,R,a,b),w,clr)}
 function label(s,x,y,size=20,clr=soft){c.font="bold "+size+"px Consolas";c.textAlign='center';c.lineWidth=3;c.strokeStyle='#000c';c.strokeText(s,x,y);c.fillStyle=clr;c.fillText(s,x,y)}
 c.translate(512,512);let aperture=()=>{c.beginPath();if(j)c.roundRect(-457,-354,914,708,57);else c.arc(0,0,449,0,2*PI)}
 c.fillStyle='#04070a';aperture();c.rect(-512,-512,1024,1024);c.fill('evenodd')
 c.save();aperture();c.clip()
 let shading=c.createRadialGradient(0,0,224,0,0,j?555:451);shading.addColorStop(0,'#00000000');shading.addColorStop(.80,'#080f1920');shading.addColorStop(1,'#050907ce');c.fillStyle=shading;c.fillRect(-512,-512,1024,1024)
 if(th){c.fillStyle='#07091a10';for(let i=-460;i<460;i+=4)c.fillRect(-470,i,940,1)}
 c.restore();for(let i=0;i<4;i++){c.save();c.scale(1+i*.009,1+i*.011);aperture();c.strokeStyle=['#555d57','#191e23','#343939','#111417'][i];c.lineWidth=3;c.stroke();c.restore()}
 label(j?'CLU   /   148':'F I M   /   9 2',0,j?-390:-478,19)
 label(th?'THERMAL':'DAY',0,j?410:492,18,col)
 for(let sign of [-1,1]){
 c.save();c.scale(sign,1)
 if(j){
 for(let y of [-1,1]){
 line(96,y*69,96,y*106,3);line(96,y*106,61,y*106,3)
 line(328,y*244,363,y*244,1.6,soft);line(363,y*244,363,y*208,1.6,soft)
 }
 line(121,0,322,0,1.5);for(let i=0;i<9;i++)line(138+i*22,-3,138+i*22,i%2?5:10,1.5)
 for(let i=-6;i<=6;i++)line(401,i*28,401-(i%3?8:17),i*28,1.5,soft)
 }else{
 arc(0,0,133,-1.38,1.38,2.4);arc(0,0,144,-.65,.65,1.5,soft)
 line(35,0,99,0);line(155,0,305,0,2)
 for(let i=0;i<6;i++)line(174+24*i,-6,174+24*i,i%2?6:13,1.8)
 for(let i=-8;i<=8;i++){let a=i*PI/18;line(399*cos(a),399*sin(a),(i%2?390:382)*cos(a),(i%2?390:382)*sin(a),1.6,soft)}
 }
 c.restore()
 line(0,sign*20,0,sign*48);line(0,sign*125,0,sign*196,1.5)
 }
 if(j){line(-18,0,-5,0);line(18,0,5,0);line(0,-18,0,-5);line(0,18,0,5);for(let i=-8;i<=8;i++)line(i*24,-278,i*24,-278+(i%4?6:14),1.5,soft)}
 else{arc(0,0,19);line(-10,8,0,-3);line(0,-3,10,8);arc(0,0,5,0,2*PI,1.4,soft)}
 if(th){for(let i=0;i<16;i++){let n=250-14*i;c.fillStyle='rgb('+[n,n,n].join(',')+')';c.fillRect(j?-420:-333,-70+9*i,9,9)}}
 save(cv,A+'gui/launcher/'+(j?'javelin':'fim92')+'_scope'+(th?'_thermal':'')+'.png')
}
bake().then(()=>{if(process.argv.includes("--scopes"))for(let j of [false,true])for(let t of [false,true])scope(j,t)})
