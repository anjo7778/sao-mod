#!/usr/bin/env python3
"""Retarget CC0 Quaternius UAL2 Standard RM to the exact local Epic Fight bind rig.
Preserve authored source rotations/timing and separate root travel; no generated swing.
Requires numpy, scipy, the original CC0 source ZIP, and pinned dependency JAR.
"""
import argparse,json,zipfile,struct,hashlib
from functools import lru_cache
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation as R,Slerp
C=R.from_euler('y',180,degrees=True).as_matrix()
B=R.from_euler('x',-90,degrees=True).as_matrix()
def unit(v):
    n=np.linalg.norm(v)
    if n<1e-9:raise ValueError('degenerate vector')
    return v/n
def between(a,b):
    a,b=unit(a),unit(b);d=np.clip(a@b,-1,1)
    if d<-.999999:
        q=unit(np.cross(a,[1,0,0] if abs(a[0])<.8 else [0,0,1]));return R.from_rotvec(q*np.pi).as_matrix()
    return R.from_quat(np.r_[np.cross(a,b),1+d]).as_matrix()
def matrix(t,q):
    m=np.eye(4);m[:3,3]=t;m[:3,:3]=R.from_quat(q).as_matrix();return m
@lru_cache(maxsize=2)
def open_source(path):
    with zipfile.ZipFile(path) as z:
        name=next(n for n in z.namelist() if n.endswith('/UAL2_Standard_RM.glb'))
        b=z.read(name);license=next(n for n in z.namelist() if n.endswith('/License.txt'))
        assert 'CC0 1.0' in z.read(license).decode()
    l,typ=struct.unpack_from('<II',b,12);assert typ==0x4e4f534a
    d=json.loads(b[20:20+l]);n,typ=struct.unpack_from('<II',b,20+l);assert typ==0x004e4942
    buf=b[28+l:28+l+n];nodes=d['nodes'];names={v['name']:i for i,v in enumerate(nodes)}
    def arr(i):
        a=d['accessors'][i];v=d['bufferViews'][a['bufferView']];width={'SCALAR':1,'VEC3':3,'VEC4':4}[a['type']]
        assert a['componentType']==5126 and not a.get('sparse') and v.get('byteStride',4*width)==4*width
        return np.frombuffer(buf,dtype='<f4',count=a['count']*width,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(a['count'],width).astype(float)
    trans=np.array([v.get('translation',[0,0,0]) for v in nodes],float);quat=np.array([v.get('rotation',[0,0,0,1]) for v in nodes],float)
    parents={c:i for i,v in enumerate(nodes) for c in v.get('children',[])}
    def fk(t,q):
        out={}
        def g(i):
            if i not in out:out[i]=(g(parents[i]) if i in parents else np.eye(4))@matrix(t[i],q[i])
            return out[i]
        for i in range(len(nodes)):g(i)
        return {name:out[i] for name,i in names.items()}
    rest=fk(trans,quat);animations={}
    for a in d['animations']:
        channels=[];duration=0
        for ch in a['channels']:
            sam=a['samplers'][ch['sampler']];ts=arr(sam['input']).ravel();v=arr(sam['output']);duration=max(duration,ts[-1]);p=ch['target']['path'];idx=ch['target']['node']
            assert sam.get('interpolation','LINEAR')=='LINEAR'
            if p=='scale':continue
            if p=='rotation':
                rot=R.from_quat(v);interp=Slerp(ts,rot) if len(ts)>1 else None
                channels.append((idx,p,ts,v,interp))
            else:channels.append((idx,p,ts,v,None))
        animations[a['name']]=(duration,channels)
    def evaluate(name,time):
        duration,channels=animations[name];time=np.clip(time,0,duration);t=trans.copy();q=quat.copy()
        for i,p,ts,v,interp in channels:
            x=np.clip(time,ts[0],ts[-1])
            if p=='translation':t[i]=[np.interp(x,ts,v[:,j]) for j in range(3)]
            elif p=='rotation':q[i]=interp(x).as_quat() if interp else v[0]
        return fk(t,q)
    return rest,animations,evaluate
@lru_cache(maxsize=2)
def open_target(path):
    with zipfile.ZipFile(path) as z:d=json.loads(z.read('assets/epicfight/animmodels/entity/biped.json'))['armature']
    order=[];local={};parents={};rest={}
    def walk(n,p=None):
        name=n['name'];m=np.array(n['transform']).reshape(4,4)
        if p is None:m[:3,:]=B@m[:3,:]
        local[name]=m;parents[name]=p;order.append(name);rest[name]=(rest[p] if p else np.eye(4))@m
        for child in n['children']:walk(child,name)
    walk(d['hierarchy'][0]);assert order==d['joints']
    return order,local,parents,rest
def retarget(src_rest,source,target,root_origin):
    order,local,parents,rest=target
    src_leg=sum(np.linalg.norm(src_rest[b][:3,3]-src_rest[a][:3,3]) for a,b in [('thigh_r','calf_r'),('calf_r','foot_r')])
    ratio=2*np.linalg.norm(local['Leg_R'][:3,3])/src_leg
    delta_root=C@(source['root'][:3,3]-root_origin)*ratio
    desired={}
    for t,s in {'Root':'pelvis','Torso':'spine_01','Chest':'spine_03','Head':'Head'}.items():
        desired[t]=C@source[s][:3,:3]@src_rest[s][:3,:3].T@C.T@rest[t][:3,:3]
    for side in ['R','L']:
        s=side.lower()
        for t,b in [(f'Thigh_{side}',f'thigh_{s}'),(f'Leg_{side}',f'calf_{s}'),(f'Arm_{side}',f'upperarm_{s}'),(f'Hand_{side}',f'lowerarm_{s}')]:
            target_bind=rest[t][:3,:3];src_bind=C@src_rest[b][:3,:3];src_world=C@source[b][:3,:3]
            aligned=between(target_bind[:,1],src_bind[:,1])@target_bind
            desired[t]=src_world@src_bind.T@aligned
        hand=source[f'hand_{s}'][:3,:3];h0=src_rest[f'hand_{s}']
        idx=src_rest[f'index_01_{s}'][:3,3];pinky=src_rest[f'pinky_01_{s}'][:3,3]
        blade=unit(C@hand@h0[:3,:3].T@(idx-pinky));normal=C@hand[:,0]
        z=-blade;x=unit(np.cross(normal,z));y=unit(np.cross(z,x));desired[f'Tool_{side}']=np.column_stack([x,y,z])
    hip=rest['Root'][:3,3]+ratio*(C@((source['pelvis'][:3,3]-source['root'][:3,3])-(src_rest['pelvis'][:3,3]-src_rest['root'][:3,3])))
    out={};frames={}
    for t in order:
        parent=out[parents[t]] if parents[t] else np.eye(4);base=parent@local[t];q=np.eye(3);loc=np.zeros(3)
        if t=='Root':loc=base[:3,:3].T@(hip-base[:3,3])
        if t in desired:q=base[:3,:3].T@desired[t]
        if t.startswith(('Knee_','Elbow_')):
            side=t[-1];related=f'Leg_{side}' if t.startswith('Knee_') else f'Hand_{side}'
            q=R.from_rotvec(R.from_quat(np.array(frames[related]['rot'])[[1,2,3,0]]).as_rotvec()*.5).as_matrix()
        m=np.eye(4);m[:3,3]=loc;m[:3,:3]=q;out[t]=base@m
        frames[t]={'loc':loc.tolist(),'rot':R.from_matrix(q).as_quat()[[3,0,1,2]].tolist(),'sca':[1,1,1]}
    return frames,delta_root
def convert(source_zip,ef_jar,sequence):
    src_rest,animations,ev=open_source(source_zip);target=open_target(ef_jar)
    parts=[(n,animations[n][0]) for n in sequence];origin=ev(parts[0][0],0)['root'][:3,3]
    records=[];offset=0
    for i,(name,d) in enumerate(parts):
        for j,sec in enumerate(np.linspace(0,d,round(d*30)+1)):
            if i and j==0:continue
            f,root=retarget(src_rest,ev(name,sec),target,origin)
            records.append((round(offset+sec,8),f,root))
        offset+=d
    time=[r[0] for r in records];tracks=[]
    for name in target[0]:
        prev=None;frames=[]
        for _,fs,_ in records:
            f=fs[name];q=np.array(f['rot']);q=q/np.linalg.norm(q)
            if prev is not None and prev@q<0:q=-q
            prev=q;frames.append({'loc':np.round(f['loc'],7).tolist(),'rot':q.round(7).tolist(),'sca':[1,1,1]})
        tracks.append({'name':name,'time':time,'transform':frames})
    coord=[]
    for _,_,r in records:
        assert abs(r[1])<1e-5
        coord.append({'loc':[round(float(r[0]),6),0,-round(float(-r[2]),6)],'rot':[1,0,0,0],'sca':[1,1,1]})
    tracks.append({'name':'Coord','time':time,'transform':coord})
    return {'format':'attributes','animation':tracks}
def build(source,ef,output):
    assert hashlib.sha256(source.read_bytes()).hexdigest()=='4008ea208a604773a2b2177d965f0f5d3195498b5bf838c3f5785d68e95f2a68'
    assert hashlib.sha256(ef.read_bytes()).hexdigest()=='8b882554cf10086398340fbdc741819ee72a801a3adce516c7f4768326a39526'
    specs={'attack_a':['Sword_Regular_A','Sword_Regular_A_Rec'],'attack_b':['Sword_Regular_B','Sword_Regular_B_Rec'],
           'heavy_cut':['Sword_Regular_C'],'dash':['Sword_Dash'],'regular_combo':['Sword_Regular_Combo'],'heavy_combo':['Sword_Heavy_Combo'],'block':['Sword_Block']}
    cat=[]
    with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
        for name,seq in specs.items():
            a=convert(source,ef,seq);t=a['animation'][0]['time'];root=[-f['loc'][2] for f in a['animation'][-1]['transform']]
            payload=json.dumps(a,separators=(',',':')).encode()
            z.writestr('assets/sao/animmodels/animations/preview/ual2/'+name+'.json',payload)
            cat.append({'name':name,'duration':t[-1],'samples':len(t),'forward':root[-1],'min_forward':min(root),'max_forward':max(root),'sha256':hashlib.sha256(payload).hexdigest()})
        z.writestr('assets/sao/preview/ual2/catalog.json',json.dumps(cat,indent=2))
        z.writestr('assets/sao/preview/ual2/LICENSE.txt','Quaternius Universal Animation Library 2 Standard (CC0 1.0 Universal)\nhttps://quaternius.itch.io/universal-animation-library-2\nhttps://creativecommons.org/publicdomain/zero/1.0/\n')
    print('Seven UAL2 sequences generated from pinned source and rig.')
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('source',type=Path);p.add_argument('ef',type=Path);p.add_argument('output',type=Path);a=p.parse_args();build(a.source,a.ef,a.output)
