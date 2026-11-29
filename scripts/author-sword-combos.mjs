// Original SAO full-body combo authoring; provide the compatible rig extracted
// locally from the pinned Epic Fight JAR, not third-party animation assets.
// Input JSON: ordered [jointName,parentName,bindTranslation,activeBindQuaternionWXYZ].
// Usage: node scripts/author-sword-combos.mjs rig.json output-directory
import {readFileSync,writeFileSync,mkdirSync} from 'node:fs';
import {join} from 'node:path';
function authorSequence(rig){
  const add=(a,b)=>a.map((v,i)=>v+b[i]),sub=(a,b)=>a.map((v,i)=>v-b[i]),mul=(a,s)=>a.map(v=>v*s),dot=(a,b)=>a.reduce((s,v,i)=>s+v*b[i],0),cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]],len=a=>Math.hypot(...a),unit=a=>{let n=len(a);if(n<1e-8)throw Error("degenerate vector");return mul(a,1/n)},mix=(a,b,t)=>a.map((v,i)=>v+(b[i]-v)*t),clamp=(x,a,b)=>Math.max(a,Math.min(b,x)),ease=t=>{t=clamp(t,0,1);return t*t*(3-2*t)},rad=x=>x*Math.PI/180;
  const I=[1,0,0,0],conj=q=>[q[0],-q[1],-q[2],-q[3]],qm=(a,b)=>[a[0]*b[0]-a[1]*b[1]-a[2]*b[2]-a[3]*b[3],a[0]*b[1]+a[1]*b[0]+a[2]*b[3]-a[3]*b[2],a[0]*b[2]-a[1]*b[3]+a[2]*b[0]+a[3]*b[1],a[0]*b[3]+a[1]*b[2]-a[2]*b[1]+a[3]*b[0]],rot=(q,v)=>qm(qm(q,[0,...v]),conj(q)).slice(1),axis=(v,d)=>[Math.cos(rad(d)/2),...mul(unit(v),Math.sin(rad(d)/2))],yaw=d=>axis([0,1,0],d),pitch=d=>axis([1,0,0],d),roll=d=>axis([0,0,1],d);
  function qbetween(a,b){a=unit(a);b=unit(b);let d=dot(a,b);if(d<-.99999){let p=cross(a,Math.abs(a[0])<.8?[1,0,0]:[0,1,0]);return[0,...unit(p)]}return unit([1+d,...cross(a,b)])}
  function qmat(x,y,z){let m00=x[0],m01=y[0],m02=z[0],m10=x[1],m11=y[1],m12=z[1],m20=x[2],m21=y[2],m22=z[2],t=m00+m11+m22,q;if(t>0){let s=Math.sqrt(t+1)*2;q=[s/4,(m21-m12)/s,(m02-m20)/s,(m10-m01)/s]}else if(m00>m11&&m00>m22){let s=Math.sqrt(1+m00-m11-m22)*2;q=[(m21-m12)/s,s/4,(m01+m10)/s,(m02+m20)/s]}else if(m11>m22){let s=Math.sqrt(1+m11-m00-m22)*2;q=[(m02-m20)/s,(m01+m10)/s,s/4,(m12+m21)/s]}else{let s=Math.sqrt(1+m22-m00-m11)*2;q=[(m10-m01)/s,(m02+m20)/s,(m12+m21)/s,s/4]}return unit(q)}
  function slerp(a,b,t){let d=dot(a,b);if(d<0){b=mul(b,-1);d=-d}if(d>.9995)return unit(mix(a,b,t));let angle=Math.acos(clamp(d,-1,1)),s=Math.sin(angle);return add(mul(a,Math.sin((1-t)*angle)/s),mul(b,Math.sin(t*angle)/s))}
  const keys=rig.map(r=>r[0]),rest=Object.fromEntries(rig.map(([n,p,t,q])=>[n,{p,t,q:unit(q)}]));
  if(keys.length!==20||!rest.Tool_R||!rest.Root||!rest.Leg_R)throw Error("Unexpected installed biped rig");
  function state(){return Object.fromEntries(keys.map(n=>[n,{loc:[0,0,0],rot:I.slice(),sca:[1,1,1]}]))}
  function fk(p){let out={};for(const n of keys){let r=rest[n],v=p[n],par=r.p?out[r.p]:{pos:[0,0,0],q:I},base=qm(par.q,r.q);out[n]={pos:add(add(par.pos,rot(par.q,r.t)),rot(base,v.loc)),q:unit(qm(base,v.rot))}}return out}
  function setWorldRotation(p,n,w){let f=fk(p),r=rest[n],parent=r.p?f[r.p].q:I,base=qm(parent,r.q);p[n].rot=unit(qm(conj(base),w))}
  function aim(p,n,child,dir){let f=fk(p),basis=qm(rest[n].p?f[rest[n].p].q:I,rest[n].q);let local=rot(conj(basis),unit(dir));p[n].rot=qbetween(unit(rest[child].t),local)}
  function solve(p,upper,lower,end,target,pole,length2){
    let f=fk(p),origin=f[upper].pos,l1=len(rest[lower].t),l2=length2??len(rest[end].t),offset=sub(target,origin),d=clamp(len(offset),Math.abs(l1-l2)+.012,l1+l2-.009),a=unit(offset),per=sub(pole,mul(a,dot(pole,a)));
    if(len(per)<.001)per=sub([1,0,0],mul(a,a[0]));per=unit(per);
    let along=(l1*l1-l2*l2+d*d)/(2*d),h=Math.sqrt(Math.max(0,l1*l1-along*along)),k=add(origin,add(mul(a,along),mul(per,h))),tip=add(origin,mul(a,d));
    aim(p,upper,lower,sub(k,origin));
    if(end)aim(p,lower,end,sub(tip,k));else{let f2=fk(p),base=qm(f2[upper].q,rest[lower].q);p[lower].rot=qbetween([0,1,0],rot(conj(base),unit(sub(tip,k))))}
    return tip;
  }
  const specs={
    sonic_leap:[{pre:.22,hit:.44,end:.72,dir:1,plane:"v",f:0,l:0,lead:"R"}],
    horizontal_square:[{pre:.13,hit:.34,end:.58,dir:1,plane:"h",f:.24,l:.18,lead:"R"},{pre:.13,hit:.34,end:.58,dir:-1,plane:"h",f:.10,l:-.22,lead:"L"},{pre:.13,hit:.34,end:.58,dir:-1,plane:"h",f:.13,l:-.18,lead:"L"},{pre:.13,hit:.34,end:.68,dir:1,plane:"h",f:.30,l:.22,lead:"R"}],
    vertical_square:[{pre:.14,hit:.36,end:.61,dir:1,plane:"v",f:.28,l:.10,lead:"R"},{pre:.14,hit:.36,end:.61,dir:-1,plane:"v",f:.09,l:-.17,lead:"L"},{pre:.14,hit:.36,end:.61,dir:-1,plane:"v",f:.14,l:.17,lead:"R"},{pre:.14,hit:.36,end:.72,dir:1,plane:"v",f:.38,l:-.12,lead:"L"}]
  };
  const theta=(s,ang)=>{let alpha=s.plane==="h"?0:Math.PI/2;return {blade:[Math.sin(ang)*Math.cos(alpha),Math.sin(ang)*Math.sin(alpha),-Math.cos(ang)],normal:[-Math.sin(alpha),Math.cos(alpha),0],level:s.plane==="h"?1:0}};
  function bladeFrame(ss,i,t){let s=ss[i];if(t<s.pre){let initial=i===0?.30:.68*s.dir;return theta(s,initial+(1.12*s.dir-initial)*ease(t/s.pre))}
    if(t<=s.hit)return theta(s,1.12*s.dir+(-1.08*s.dir-1.12*s.dir)*ease((t-s.pre)/(s.hit-s.pre)));
    if(i+1===ss.length)return theta(s,-1.08*s.dir+(.30+1.08*s.dir)*ease((t-s.hit)/(s.end-s.hit)));
    let a=theta(s,-1.08*s.dir),b=theta(ss[i+1],.68*ss[i+1].dir),u=ease((t-s.hit)/(s.end-s.hit));return {blade:unit(mix(a.blade,b.blade,u)),normal:unit(mix(a.normal,b.normal,u)),level:a.level+(b.level-a.level)*u};
  }
  const neutralFeet={R:[.19,.015,-.12],L:[-.18,.015,.12]};
  function boundary(ss,i){if(i===0||i===ss.length)return {hip:[0,.68,0],angles:[8,-6,4,0],feet:neutralFeet};
    let s=ss[i],r=s.lead==="R";return {hip:[r?.018:-.018,.655,-.018],angles:[-10*s.dir,-13*s.dir,6,0],feet:{R:[.21,.015,r?-.15:.12],L:[-.21,.015,r?.12:-.15]}};}
  function posture(ss,i,t,sonic){let s=ss[i],a=boundary(ss,i),b=boundary(ss,i+1);let prep={hip:[s.lead==="R"?.035:-.035,sonic?.60:s.plane==="v"?.65:.63,sonic?-.09:-.025],angles:[s.plane==="v"?-7*s.dir:-24*s.dir,s.plane==="v"?-5*s.dir:-20*s.dir,sonic?21:8,sonic?-3:0]};
    let impact={hip:[s.lead==="R"?.015:-.015,sonic?.60:.62,-.055],angles:[s.plane==="v"?5*s.dir:5*s.dir,s.plane==="v"?6*s.dir:9*s.dir,sonic?15:9,0]};
    let follow={hip:[s.lead==="R"?.04:-.04,s.plane==="v"?.59:.615,-.065],angles:[s.plane==="v"?13*s.dir:28*s.dir,s.plane==="v"?8*s.dir:25*s.dir,sonic?15:s.plane==="v"?12:7,0]};
    let mid=(s.pre+s.hit)/2,points=[[0,a],[s.pre,prep],[mid,impact],[s.hit,follow],[s.end,b]];for(let j=1;j<points.length;j++)if(t<=points[j][0]+1e-9){let [ta,pa]=points[j-1],[tb,pb]=points[j],u=ease((t-ta)/(tb-ta));return {hip:mix(pa.hip,pb.hip,u),angles:mix(pa.angles,pb.angles,u)}}return b;}
  function feet(ss,i,t,sonic){let s=ss[i],a=boundary(ss,i).feet,b=boundary(ss,i+1).feet;
    if(sonic){let k=[[0,a],[.055,{R:[.19,.055,-.27],L:[-.18,.015,.22]}],[.11,{R:[.20,.015,.27],L:[-.17,.11,-.28]}],[.165,{R:[.21,.12,-.29],L:[-.18,.015,.22]}],[s.pre,{R:[.23,.015,-.24],L:[-.20,.015,.27]}],[s.hit,{R:[.23,.015,-.24],L:[-.20,.015,.27]}],[s.end,b]];for(let j=1;j<k.length;j++)if(t<=k[j][0]+1e-9){let [ta,fa]=k[j-1],[tb,fb]=k[j],u=ease((t-ta)/(tb-ta));return {R:mix(fa.R,fb.R,u),L:mix(fa.L,fb.L,u)}}return b;}
    // Nominal root travel uses the same skill-specific preparation curve as the server.
    let d=[s.l,0,-s.f],progress=ease(t/s.pre),result={};
    for(let side of ["R","L"]){
      let lead=side===s.lead;
      if(lead){let v=mix(a[side],add(b[side],d),progress);if(t<s.pre)v[1]+=.09*Math.sin(Math.PI*clamp(t/s.pre,0,1))**2;result[side]=sub(v,mul(d,progress))}
      else{let u=ease((t-s.hit)/(s.end-s.hit)),v=mix(a[side],add(b[side],d),u);if(t>s.hit&&t<s.end)v[1]+=.08*Math.sin(Math.PI*clamp((t-s.hit)/(s.end-s.hit),0,1))**2;result[side]=sub(v,mul(d,progress))}
    }return result;
  }
  function turn(ss,i,t,name){if(name!=="horizontal_square"||(i!==1&&i!==2))return 0;let a=ss[1],b=ss[2],begin=a.hit+.025,end=b.pre-.035,tail=a.end-begin,total=tail+end;let p=i===1?ease((t-begin)/total):ease((tail+t)/total);return p*360;}
  function frame(ss,i,t,name){
    let s=ss[i],sonic=name==="sonic_leap",p=state(),body=posture(ss,i,t,sonic),fr=bladeFrame(ss,i,t),foot=feet(ss,i,t,sonic);
    let [hipYaw,torsoYaw,lean,tilt]=body.angles,rootQ=yaw(hipYaw);
    p.Root.loc=rot(conj(rest.Root.q),sub(body.hip,rest.Root.t));p.Root.rot=qm(conj(rest.Root.q),rootQ);
    p.Torso.rot=qm(yaw(torsoYaw*.36),qm(pitch(lean*.40),roll(tilt*.5)));p.Chest.rot=qm(yaw(torsoYaw*.64),qm(pitch(lean*.60),roll(tilt*.5)));
    p.Head.rot=qm(yaw(-(hipYaw+torsoYaw)*.88),pitch(-lean*.55));
    for(let side of ["R","L"]){let u="Thigh_"+side,l="Leg_"+side;solve(p,u,l,null,foot[side],rot(rootQ,[0,.05,-1]),len(rest[l].t));p["Knee_"+side].rot=slerp(I,p[l].rot,.5)}
    let f=fk(p),shoulder=f.Arm_R.pos,blade=fr.blade,normal=fr.normal;
    let wrist=add(add(shoulder,[-.13,-.12,-.045]),mul(blade,.43));if(fr.level)wrist[1]+=(1.30-wrist[1])*fr.level;
    let offset=sub(wrist,shoulder),max=(len(rest.Hand_R.t)+len(rest.Tool_R.t))*.97;
    if(fr.level&&Math.abs(offset[1])<max){let radius=Math.sqrt(max*max-offset[1]*offset[1]),xz=Math.hypot(offset[0],offset[2]);if(xz>radius){let q=radius/xz;wrist=add(shoulder,[offset[0]*q,offset[1],offset[2]*q])}}
    solve(p,"Arm_R","Hand_R","Tool_R",wrist,[.7,-.65,.35]);let z=mul(blade,-1),x=unit(cross(normal,z)),y=unit(cross(z,x));setWorldRotation(p,"Tool_R",qmat(x,y,z));
    p.Elbow_R.rot=slerp(I,p.Hand_R.rot,.5);
    // Counterarm follows the torso, not a second weapon swing.
    f=fk(p);let left=f.Arm_L.pos,shift=body.angles[1]/30;let leftWrist=add(left,[-.24-.04*Math.abs(shift),-.32,.09-.14*shift]);solve(p,"Arm_L","Hand_L","Tool_L",leftWrist,[-.8,-.5,.25]);p.Elbow_L.rot=slerp(I,p.Hand_L.rot,.5);
    let degrees=turn(ss,i,t,name);
    if(degrees>0&&degrees<360){
      // Turn the rig around an offset pivot, not the player hitbox.
      // Lift the free leg through the pivot and re-solve its knee.
      let angle=yaw(degrees),pivot=[-.10,0,.01],pos=add(pivot,rot(angle,sub(body.hip,pivot)));
      p.Root.loc=rot(conj(rest.Root.q),sub(pos,rest.Root.t));
      p.Root.rot=qm(conj(rest.Root.q),qm(angle,rootQ));
      // Foot support and body are coordinated in the rotated local frame;
      // no claim of runtime terrain-adaptive planting.
    }
    return p;
  }
  function sample(clip,t){let times=clip.animation[0].time,j=times.findIndex(v=>v>=t-1e-8);if(j<0)j=times.length-1;let i=Math.max(0,j-1),u=j===i?0:clamp((t-times[i])/(times[j]-times[i]),0,1);return Object.fromEntries(clip.animation.map(a=>[a.name,{loc:mix(a.transform[i].loc,a.transform[j].loc,u),rot:slerp(a.transform[i].rot,a.transform[j].rot,u),sca:[1,1,1]}]))}
  let assets=[],metrics=[];
  for(let [name,ss] of Object.entries(specs)){
    let last=null;for(let i=0;i<ss.length;i++){let s=ss[i],time=[...new Set([0,s.pre,s.hit,s.end,(s.pre+s.hit)/2,...Array.from({length:Math.ceil(s.end*60)},(_,j)=>Math.min(s.end,j/60))].map(t=>Math.round(t*1e6)/1e6))].sort((a,b)=>a-b);if(name==="horizontal_square"&&i===1)time.push(s.hit+.025);if(name==="horizontal_square"&&i===2)time.push(s.pre-.035);time=[...new Set(time.map(t=>Math.round(t*1e6)/1e6))].sort((a,b)=>a-b);
      let poses=time.map(t=>frame(ss,i,t,name));let boundaryError=0;
      if(last)for(let n of keys){boundaryError=Math.max(boundaryError,len(sub(last[n].loc,poses[0][n].loc)),1-Math.abs(dot(last[n].rot,poses[0][n].rot)))}
      if(boundaryError>.0001)throw Error(name+" boundary "+i+" "+boundaryError);last=poses.at(-1);
      const round=v=>Math.round(v*1e7)/1e7;
      const clip={format:"attributes",animation:keys.map(n=>{let prev=null;return{name:n,time,transform:poses.map(p=>{let q=p[n].rot;if(prev&&dot(prev,q)<0)q=mul(q,-1);prev=q;return{loc:p[n].loc.map(round),rot:q.map(round),sca:[1,1,1]}})}})};
      let minDot=1,minY=Infinity,maxY=-Infinity,start,end,midZ=0;
      for(let k=0;k<=16;k++){let t=s.pre+(s.hit-s.pre)*k/16,pose=sample(clip,t),f=fk(pose),v=rot(f.Tool_R.q,[0,0,-1]),expected=theta(s,1.12*s.dir+(-1.08*s.dir-1.12*s.dir)*ease(k/16)).blade,tip=add(f.Tool_R.pos,mul(v,.94));minDot=Math.min(minDot,dot(v,expected));minY=Math.min(minY,tip[1]);maxY=Math.max(maxY,tip[1]);if(k===0)start=tip;if(k===16)end=tip;if(k===8)midZ=tip[2];}
      let dx=Math.abs(end[0]-start[0]),dy=Math.abs(end[1]-start[1]);if(minDot<.96||midZ>-.85||(s.plane==="h"&&(maxY-minY>.20||dx<1.25))||(s.plane==="v"&&dy<1.05))throw Error(JSON.stringify({name,i,minDot,dx,dy,midZ,height:maxY-minY}));
      let supportDrift=0;
      if(name!=="sonic_leap"){let support=s.lead==="R"?"L":"R",foot0=null;for(let k=0;k<=20;k++){let t=s.pre+(s.hit-s.pre)*k/20,p=sample(clip,t),f=fk(p),foot=add(f["Leg_"+support].pos,rot(f["Leg_"+support].q,[0,len(rest["Leg_"+support].t),0]));if(!foot0)foot0=foot;supportDrift=Math.max(supportDrift,len(sub(foot,foot0)));}}
      const stem=name+(i===0?"":"_strike_"+(i+1))+"_authored";
      assets.push({stem,clip});metrics.push({skill:name,strike:i+1,keys:time.length,bladeDot:+minDot.toFixed(5),tipDx:+dx.toFixed(3),tipDy:+dy.toFixed(3),midZ:+midZ.toFixed(3),heightSpan:+(maxY-minY).toFixed(3),contactFootDrift:+supportDrift.toFixed(3),boundaryError:+boundaryError.toFixed(7)});
    }
  }
  return {assets,metrics};
}
const rig=JSON.parse(readFileSync(process.argv[2],'utf8'));
const result=authorSequence(rig);mkdirSync(process.argv[3],{recursive:true});
for(const a of result.assets)writeFileSync(join(process.argv[3],a.stem+'.json'),JSON.stringify(a.clip));
console.log(JSON.stringify(result.metrics,null,2));
