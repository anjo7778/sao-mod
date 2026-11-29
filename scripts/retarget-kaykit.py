#!/usr/bin/env python3
"""KayKit 1.1 CC0 -> Epic Fight native attributes, separate physical Coord.
Standalone source-specific converter; does not modify UAL2 or BVH scripts.
"""
import argparse, hashlib, json, math, struct, zipfile
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation as R, Slerp

FACING = np.diag([-1.,1.,-1.])
BLENDER = R.from_euler('x',-90,degrees=True).as_matrix()
SELECTION = {
 'CombatMelee': ('Melee_1H_Attack_Chop','Melee_1H_Attack_Slice_Diagonal','Melee_1H_Attack_Slice_Horizontal','Melee_1H_Attack_Stab','Melee_2H_Attack_Chop','Melee_2H_Attack_Slice','Melee_2H_Attack_Spin','Melee_2H_Attack_Stab','Melee_Dualwield_Attack_Chop','Melee_Dualwield_Attack_Slice','Melee_Dualwield_Attack_Stab','Melee_Block','Melee_Block_Attack','Melee_Block_Hit','Melee_Unarmed_Attack_Kick','Melee_Unarmed_Attack_Punch_A'),
 'CombatRanged': ('Ranged_Bow_Draw','Ranged_Bow_Release','Ranged_Bow_Aiming_Idle','Ranged_Magic_Raise','Ranged_Magic_Shoot','Ranged_Magic_Spellcasting_Long','Ranged_Magic_Summon'),
 'MovementAdvanced': ('Dodge_Backward','Dodge_Forward','Dodge_Left','Dodge_Right'),
 'General': ('Interact','PickUp','Hit_A'),
 'Simulation': ('Waving','Sit_Chair_Down','Sit_Chair_Idle','Sit_Chair_StandUp'),
}
PREFIX='assets/sao/animmodels/animations/preview/kaykit/'
META='assets/sao/preview/kaykit/'
def unit(v):
 n=np.linalg.norm(v)
 if n<1e-9: raise ValueError('Degenerate axis')
 return v/n

def between(a,b):
 a,b=unit(a),unit(b); d=np.clip(a@b,-1,1)
 if d<-.999999:
  k=unit(np.cross(a,[1,0,0] if abs(a[0])<.8 else [0,1,0]));return R.from_rotvec(k*np.pi).as_matrix()
 return R.from_quat(np.r_[np.cross(a,b),1+d]).as_matrix()

def transform(t,q):
 m=np.eye(4);m[:3,:3]=R.from_quat(q).as_matrix();m[:3,3]=t;return m

def glb(raw):
 assert raw[:4]==b'glTF' and struct.unpack_from('<I',raw,4)[0]==2
 l,kind=struct.unpack_from('<II',raw,12);assert kind==0x4e4f534a
 doc=json.loads(raw[20:20+l]);n,kind=struct.unpack_from('<II',raw,20+l);assert kind==0x004e4942
 buf=raw[28+l:28+l+n]; nodes=doc['nodes']; names={v['name']:i for i,v in enumerate(nodes)}
 parents={c:i for i,v in enumerate(nodes) for c in v.get('children',[])}
 translations=np.array([v.get('translation',[0,0,0]) for v in nodes],float)
 rotations=np.array([v.get('rotation',[0,0,0,1]) for v in nodes],float)
 assert all('matrix' not in v and np.max(np.abs(np.array(v.get('scale',[1,1,1]))-1))<.0001 for v in nodes)
 def access(i):
  a=doc['accessors'][i];v=doc['bufferViews'][a['bufferView']];w={'SCALAR':1,'VEC3':3,'VEC4':4}[a['type']]
  assert a['componentType']==5126 and not a.get('sparse') and v.get('byteStride',4*w)==4*w
  return np.frombuffer(buf,dtype='<f4',count=a['count']*w,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(-1,w).astype(float)
 def fk(t,q):
  out={}
  def rec(i):
   if i not in out:out[i]=(rec(parents[i]) if i in parents else np.eye(4))@transform(t[i],q[i])
   return out[i]
  return {name:rec(i) for name,i in names.items()}
 rest=fk(translations,rotations)
 animations={a['name']:a for a in doc['animations']}
 def evaluator(name):
  a=animations[name];channels=[];duration=0
  for ch in a['channels']:
   s=a['samplers'][ch['sampler']];t=access(s['input']).ravel();v=access(s['output']);duration=max(duration,t[-1]);p=ch['target']['path'];i=ch['target']['node']
   assert s.get('interpolation','LINEAR')=='LINEAR'
   if p=='scale':
    assert np.max(np.abs(v-1))<.001;continue
   assert p in ('translation','rotation') and np.all(np.diff(t)>0)
   channels.append((i,p,t,v,Slerp(t,R.from_quat(v)) if p=='rotation' and len(t)>1 else None))
  def sample(sec):
   t,q=translations.copy(),rotations.copy()
   for i,p,ts,v,interp in channels:
    x=np.clip(sec,ts[0],ts[-1])
    if p=='translation':t[i]=[np.interp(x,ts,v[:,j]) for j in range(3)]
    else:q[i]=interp(x).as_quat() if interp else v[0]
   return fk(t,q)
  return duration,sample
 return rest,evaluator

def rig(jar):
 with zipfile.ZipFile(jar) as z:d=json.loads(z.read('assets/epicfight/animmodels/entity/biped.json'))['armature']
 order=[];local={};parents={};rest={}
 def walk(n,p=None):
  name=n['name'];m=np.array(n['transform']).reshape(4,4)
  if p is None:m[:3,:]=BLENDER@m[:3,:]
  order.append(name);local[name]=m;parents[name]=p;rest[name]=(rest[p] if p else np.eye(4))@m
  for child in n['children']:walk(child,name)
 walk(d['hierarchy'][0]);assert order==d['joints'] and len(order)==20
 return order,local,parents,rest

def retarget(source_rest,src,target,origin):
 order,local,parents,rest=target
 length=sum(np.linalg.norm(source_rest[b][:3,3]-source_rest[a][:3,3]) for a,b in [('upperleg.r','lowerleg.r'),('lowerleg.r','foot.r')])
 ratio=2*np.linalg.norm(local['Leg_R'][:3,3])/length
 root=ratio*FACING@(src['root'][:3,3]-origin)
 desired={}
 for t,s in {'Root':'hips','Torso':'spine','Chest':'chest','Head':'head'}.items():
  desired[t]=FACING@src[s][:3,:3]@source_rest[s][:3,:3].T@FACING.T@rest[t][:3,:3]
 for side in ('R','L'):
  s=side.lower()
  for t,n in [(f'Thigh_{side}',f'upperleg.{s}'),(f'Leg_{side}',f'lowerleg.{s}'),(f'Arm_{side}',f'upperarm.{s}'),(f'Hand_{side}',f'lowerarm.{s}')]:
   sb=FACING@source_rest[n][:3,:3];tb=rest[t][:3,:3];aligned=between(tb[:,1],sb[:,1])@tb
   desired[t]=FACING@src[n][:3,:3]@sb.T@aligned
  # KayKit exports explicit equipment slot orientation. Tool -Z follows
  # slot +Z; the slot itself (rather than a generated sweep) drives the grip.
  desired[f'Tool_{side}']=FACING@src[f'handslot.{s}'][:3,:3]@np.diag([-1.,1.,-1.])
 hip=rest['Root'][:3,3]+ratio*FACING@((src['hips'][:3,3]-src['root'][:3,3])-(source_rest['hips'][:3,3]-source_rest['root'][:3,3]))
 out={};frames={}
 for t in order:
  base=(out[parents[t]] if parents[t] else np.eye(4))@local[t];q=np.eye(3);loc=np.zeros(3)
  if t=='Root':loc=base[:3,:3].T@(hip-base[:3,3])
  if t in desired:q=base[:3,:3].T@desired[t]
  if t.startswith(('Knee_','Elbow_')):
   name=('Leg_' if t.startswith('Knee_') else 'Hand_')+t[-1]
   q=R.from_rotvec(R.from_quat(np.array(frames[name]['rot'])[[1,2,3,0]]).as_rotvec()*.5).as_matrix()
  m=np.eye(4);m[:3,3]=loc;m[:3,:3]=q;out[t]=base@m
  frames[t]={'loc':loc.tolist(),'rot':R.from_matrix(q).as_quat()[[3,0,1,2]].tolist(),'sca':[1,1,1]}
 # Reconcile vertical ground reference for different limb proportions without
 # overwriting the source's crouches or intentional lift of both feet.
 leglen=np.linalg.norm(local['Leg_R'][:3,3]);feet=lambda m:[(m['Leg_'+s]@np.array([0,leglen,0,1]))[1] for s in ('R','L')]
 source_floor=min((src['foot.'+s][:3,3]-src['root'][:3,3])[1] for s in ('r','l'))
 source_bind=min((source_rest['foot.'+s][:3,3]-source_rest['root'][:3,3])[1] for s in ('r','l'))
 shift=min(feet(rest))+ratio*(source_floor-source_bind)-min(feet(out))
 if abs(shift)>.4:raise ValueError(f'Excessive vertical rig correction {shift}')
 frames['Root']['loc']=(np.array(frames['Root']['loc'])+local['Root'][:3,:3].T@[0,shift,0]).tolist()
 return frames,root,ratio,shift

def build(source,ef,output):
 target=rig(ef);catalog=[];assets={};total=0
 with zipfile.ZipFile(source) as z:
  license=z.read(next(n for n in z.namelist() if n.endswith('/License.txt')))
  assert b'Creative Commons Zero, CC0' in license
  for category,selection in SELECTION.items():
   name=next(n for n in z.namelist() if n.endswith('/Rig_Medium_'+category+'.glb'))
   rest,eval_clip=glb(z.read(name))
   for clip in selection:
    duration,sample=eval_clip(clip);count=round(duration*30)+1;times=np.linspace(0,duration,count);origin=sample(0)['root'][:3,3]
    records=[retarget(rest,sample(t),target,origin) for t in times]
    tracks=[];tt=times.round(7).tolist();shifts=[r[3] for r in records]
    for joint in target[0]:
     frames=[];previous=None
     for fs,*_ in records:
      f=fs[joint];q=unit(np.array(f['rot']));q=-q if previous is not None and previous@q<0 else q;previous=q
      frames.append({'loc':np.round(f['loc'],7).tolist(),'rot':q.round(7).tolist(),'sca':[1,1,1]})
     tracks.append({'name':joint,'time':tt,'transform':frames})
    coord=np.array([r[1] for r in records]);assert np.max(np.abs(coord[:,1]))<.001
    coord[:,1]=0;coord=coord.round(7);tracks.append({'name':'Coord','time':tt,'transform':[{'loc':v.tolist(),'rot':[1,0,0,0],'sca':[1,1,1]} for v in coord]})
    alias='kay_'+clip.lower();raw=json.dumps({'format':'attributes','animation':tracks},separators=(',',':')).encode();assets[PREFIX+alias+'.json']=raw
    catalog.append(dict(name=alias,source=clip,category=category,duration=tt[-1],min=float(min(0,-coord[:,2].max())),max=float(max(0,-coord[:,2].min())),minRight=float(min(0,coord[:,0].min())),maxRight=float(max(0,coord[:,0].max())),samples=count,sha256=hashlib.sha256(raw).hexdigest(),maxGroundCorrection=round(max(abs(v) for v in shifts),4)))
    total+=count*20
 with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
  for path,raw in assets.items():z.writestr(path,raw)
  z.writestr(META+'catalog.json',json.dumps({'schema':1,'source':'KayKit Character Animations 1.1 CC0','entries':catalog},indent=2));z.writestr(META+'LICENSE.txt',license)
 print(f'{len(catalog)} clips; {total} body joint keyframes; source-preserving root motion')
 for e in catalog: print(e['name'],e['duration'],e['min'],e['max'],e['minRight'],e['maxRight'],e['maxGroundCorrection'])
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('source',type=Path);p.add_argument('epicfight',type=Path);p.add_argument('output',type=Path);a=p.parse_args();build(a.source,a.epicfight,a.output)
