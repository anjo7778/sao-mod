"""Exact UAL reference adapter plus explicit BVH/KayKit anatomical mapping.

Output uses Epic Fight's attributes format (bind-relative xyzw -> wxyz),
with physical travel only in Coord. Uncalibrated assets remain candidates.
"""
from __future__ import annotations
import importlib.util
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation
from motion import Motion

_spec = importlib.util.spec_from_file_location('sao_ual_reference',Path(__file__).parents[2]/'scripts'/'retarget-ual2.py')
REFERENCE = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(REFERENCE)

def unit(v):
    length = np.linalg.norm(v,axis=-1,keepdims=True)
    if np.any(length < 1e-8):
        raise ValueError('Degenerate anatomical direction')
    return v/length

def between(a,b):
    """Shortest-arc rotation, with a deterministic antiparallel case."""
    a,b = np.broadcast_arrays(a,b); a,b = unit(a),unit(b)
    d = np.clip(np.sum(a*b,axis=-1),-1,1)
    q = np.concatenate((np.cross(a,b),(1+d)[...,None]),axis=-1)
    mask = d < -.999999
    if np.any(mask):
        aa = a[mask]; helper = np.broadcast_to([1.,0,0],aa.shape).copy()
        helper[np.abs(aa[:,0])>.8] = [0,0,1]
        q[mask,:3] = unit(np.cross(aa,helper)); q[mask,3] = 0
    return Rotation.from_quat(q.reshape(-1,4)).as_matrix().reshape(*q.shape[:-1],3,3)

def orthogonal(matrix):
    # glTF rig containers may have static scale. Remove scale only from the
    # orientation; world joint positions still include all authored scaling.
    u,_,v = np.linalg.svd(matrix)
    out = u@v
    if np.any(np.linalg.det(out)<0):
        raise ValueError('Mirrored skeleton needs an explicit handedness profile')
    return out

def normalize(name):
    return ''.join(c for c in name.split(':')[-1].lower() if c.isalnum())

def mapping(motion):
    lookup = {normalize(n):i for i,n in enumerate(motion.names)}
    def find(*names,required=True):
        for name in names:
            if normalize(name) in lookup:
                return lookup[normalize(name)]
        if required:
            raise ValueError(f'Unmapped required source bone: {names}')
        return None
    result = {
        'Root':find('pelvis','Hips','hip'),
        'Torso':find('spine_01','Spine','lowerback','Chest'),
        'Chest':find('spine_03','Chest4','Chest3','Chest','Spine2','Spine1','upperback'),
        'Head':find('Head'),
    }
    for side,word in [('L','Left'),('R','Right')]:
        s = side.lower()
        result.update({
            f'Shoulder_{side}':find(f'clavicle_{s}',f'Shoulder_{side}',word+'Collar',word+'Shoulder',required=False),
            f'Arm_{side}':find(f'upperarm_{s}',f'UpperArm_{side}',word+'Arm',word+'Shoulder'),
            f'Hand_{side}':find(f'lowerarm_{s}',f'LowerArm_{side}',word+'ForeArm',word+'Elbow'),
            f'Tool_{side}':find(f'hand_{s}',f'Hand_{side}',word+'Hand',word+'Wrist'),
            f'Thigh_{side}':find(f'thigh_{s}',f'UpperLeg_{side}',word+'UpLeg',word+'Hip',f'upperleg.{s}'),
            f'Leg_{side}':find(f'calf_{s}',f'LowerLeg_{side}',word+'Leg',word+'Knee',f'lowerleg.{s}'),
            f'Foot_{side}':find(f'foot_{s}',f'Foot_{side}',word+'Foot',word+'Ankle'),
        })
    return result

def target_world(target,desired,hip):
    order,local,parents,rest = target
    count = len(hip); world = {}; frames = {}
    for name in order:
        parent = world[parents[name]] if parents[name] else np.broadcast_to(np.eye(4),(count,4,4))
        base = parent@local[name]
        rot = np.broadcast_to(np.eye(3),(count,3,3)).copy()
        loc = np.zeros((count,3))
        if name == 'Root':
            loc = np.einsum('nji,nj->ni',base[:,:3,:3],hip-base[:,:3,3])
        if name in desired:
            rot = np.swapaxes(base[:,:3,:3],1,2)@desired[name]
        if name.startswith(('Knee_','Elbow_')):
            related = ('Leg_' if name.startswith('Knee_') else 'Hand_')+name[-1]
            rot = Rotation.from_rotvec(Rotation.from_matrix(frames[related][1]).as_rotvec()*.5).as_matrix()
        delta = np.broadcast_to(np.eye(4),(count,4,4)).copy()
        delta[:,:3,:3] = rot; delta[:,:3,3] = loc
        world[name] = base@delta; frames[name] = (loc,rot)
    return world,frames

def foot_positions(world,target,side):
    length = np.linalg.norm(target[1]['Leg_'+side][:3,3])
    shin = world['Leg_'+side]
    return shin[:,:3,3]+shin[:,:3,1]*length

def lock_feet(motion,source_world,mp,desired,hip,travel,target,ratio):
    """Contact-gated two-bone IK; no time warp, smoothing or respeeding.

    Contacts must be low and slow in source WORLD space. Ramp the correction
    over 0.1 s to avoid snapping. Large/unreachable corrections are reported.
    """
    world,_ = target_world(target,desired,hip)
    dt = np.diff(motion.times)
    stats = {'contact_frames':0,'max_foot_lock_error':0.,'max_ik_adjustment_degrees':0.,'unreachable_contact_frames':0}
    for side in ('L','R'):
        src = source_world[:,mp['Foot_'+side],:3,3]*ratio
        floor = float(np.quantile(src[:,1],.02))
        speed = np.r_[np.inf,np.linalg.norm(np.diff(src,axis=0),axis=1)/dt]
        contact = (src[:,1] < floor+.045)&(speed<.22)
        # Require 3 consecutive samples; isolated low-velocity apexes are not feet planted on ground.
        starts = np.flatnonzero(contact&~np.r_[False,contact[:-1]])
        ends = np.flatnonzero(contact&~np.r_[contact[1:],False])+1
        ankle = foot_positions(world,target,side); root_world = ankle+travel
        goals = ankle.copy(); core = np.zeros(len(contact),bool)
        for start,end in zip(starts,ends):
            if end-start < 3:
                continue
            anchor = root_world[start].copy()
            for i in range(start,end):
                weight = min(1.,(motion.times[i]-motion.times[start])/.1,(motion.times[end-1]-motion.times[i])/.1)
                weight = max(0.,weight); weight = weight*weight*(3-2*weight)
                goals[i] += weight*(anchor-travel[i]-ankle[i])
                core[i] = weight>.99
        stats['contact_frames'] += int(core.sum())
        thigh,shin = 'Thigh_'+side,'Leg_'+side
        a = world[thigh][:,:3,3]; old_b = world[shin][:,:3,3]
        ab = old_b-a; bc = ankle-old_b
        l1,l2 = np.linalg.norm(target[1][shin][:3,3]),np.linalg.norm(target[1][shin][:3,3])
        direction = goals-a; distance = np.linalg.norm(direction,axis=1)
        over = (distance > l1+l2+.002)&core
        stats['unreachable_contact_frames'] += int(over.sum())
        direction = direction/np.maximum(distance[:,None],1e-8)
        bend = ab - np.sum(ab*direction,axis=1)[:,None]*direction
        degenerate = np.linalg.norm(bend,axis=1)<1e-7
        # Current source knee plane is preferred; the reference forward axis
        # gives a deterministic bend for a fully straight leg.
        bend[degenerate] = np.cross(direction[degenerate],np.array([1.,0,0]))
        bend = unit(bend)
        d = np.clip(distance,abs(l1-l2)+1e-5,l1+l2-1e-5)
        cosine = np.clip((l1*l1+d*d-l2*l2)/(2*l1*d),-1,1)
        new_b = a+direction*(l1*cosine)[:,None]+bend*(l1*np.sqrt(1-cosine*cosine))[:,None]
        adjust1 = between(ab,new_b-a); adjust2 = between(bc,goals-new_b)
        desired[thigh] = adjust1@desired[thigh]
        desired[shin] = adjust2@desired[shin]
        if core.any():
            degrees = np.rad2deg(Rotation.from_matrix(adjust1[core]).magnitude())
            stats['max_ik_adjustment_degrees'] = max(stats['max_ik_adjustment_degrees'],float(degrees.max()))
        updated,_ = target_world(target,desired,hip)
        if core.any():
            error = np.linalg.norm(foot_positions(updated,target,side)[core]-goals[core],axis=1)
            stats['max_foot_lock_error'] = max(stats['max_foot_lock_error'],float(error.max()))
        world = updated
    return stats

def attributes(times,frames,travel):
    tracks = []
    for name,(loc,rot) in frames.items():
        quat = Rotation.from_matrix(rot).as_quat()[:,[3,0,1,2]]
        # Sign continuity keeps interpolation on the short quaternion arc.
        sign = np.r_[1,np.cumprod(np.where(np.sum(quat[1:]*quat[:-1],axis=1)<0,-1,1))]
        quat *= sign[:,None]
        tracks.append({'name':name,'time':np.round(times,8).tolist(),
            'transform':[{'loc':p,'rot':q,'sca':[1,1,1]} for p,q in zip(np.round(loc,7).tolist(),np.round(quat,7).tolist())]})
    tracks.append({'name':'Coord','time':np.round(times,8).tolist(),
        'transform':[{'loc':p,'rot':[1,0,0,0],'sca':[1,1,1]} for p in np.round(travel,7).tolist()]})
    return {'format':'attributes','animation':tracks}

def convert(motion,ef_jar,profile,foot_lock=True):
    target = REFERENCE.open_target(str(ef_jar))
    source_world = motion.world(); src_rest = motion.world(rest=True)[0]
    count = len(motion.times); mp = mapping(motion)
    source_world[:,:,:3,:3] = orthogonal(source_world[:,:,:3,:3])
    src_rest[:,:3,:3] = orthogonal(src_rest[:,:3,:3])
    if profile == 'ual':
        # Keep the working source-native UAL mapping, wrist grip, pelvis
        # correction and helper rotations exactly as in retarget-ual2.py.
        source_rest = {n:src_rest[i] for i,n in enumerate(motion.names)}
        root_index = motion.names.index('root'); origin = source_world[0,root_index,:3,3]
        frame_lists = {n:([],[]) for n in target[0]}; coords = []
        for i in range(count):
            source = {n:source_world[i,j] for j,n in enumerate(motion.names)}
            frame,coord = REFERENCE.retarget(source_rest,source,target,origin)
            coords.append(coord)
            for name,f in frame.items():
                frame_lists[name][0].append(f['loc'])
                frame_lists[name][1].append(Rotation.from_quat(np.array(f['rot'])[[1,2,3,0]]).as_matrix())
        frames = {n:(np.array(t),np.array(r)) for n,(t,r) in frame_lists.items()}
        stats = {'mapping':'existing-ual-reference','foot_lock_applied':False,'weapon_calibration':'existing-ual-hand-plane'}
        return attributes(motion.times,frames,np.array(coords)),stats
    hips = source_world[:,mp['Root'],:3,3]
    right = source_world[:,mp['Thigh_R'],:3,3]-source_world[:,mp['Thigh_L'],:3,3]
    forward_right = unit(np.array([right[0,0],0,right[0,2]]))
    basis = Rotation.from_euler('y',np.arctan2(forward_right[2],forward_right[0])).as_matrix()
    leg = sum(np.linalg.norm(source_world[0,mp[b],:3,3]-source_world[0,mp[a],:3,3]) for a,b in [('Thigh_R','Leg_R'),('Leg_R','Foot_R')])
    target_leg = 2*np.linalg.norm(target[1]['Leg_R'][:3,3]); ratio = target_leg/leg
    if not .0001 < ratio < 100:
        raise ValueError('Implausible source/target unit scale')
    feet = source_world[:,[mp['Foot_L'],mp['Foot_R']],1,3]
    floor = float(np.quantile(feet,.02))
    hip = np.zeros((count,3)); hip[:,1] = (hips[:,1]-floor)*ratio
    travel = ((hips-hips[0])@basis.T)*ratio; travel[:,1] = 0
    desired = {}
    root_up = source_world[:,mp['Chest'],:3,3]-hips
    up = unit(root_up); right = unit(right-np.sum(right*up,axis=1)[:,None]*up)
    anatomy = np.stack([right,up,unit(np.cross(right,up))],axis=-1)
    desired['Root'] = basis@anatomy@target[3]['Root'][:3,:3]
    aims = {'Torso':'Chest','Chest':'Head'}
    for side in ('L','R'):
        aims.update({f'Thigh_{side}':f'Leg_{side}',f'Leg_{side}':f'Foot_{side}',
                     f'Arm_{side}':f'Hand_{side}',f'Hand_{side}':f'Tool_{side}',f'Shoulder_{side}':f'Arm_{side}'})
    for name,next_name in aims.items():
        if mp[name] is None:
            continue
        source_idx = mp[name]
        direction = source_world[0,mp[next_name],:3,3]-source_world[0,source_idx,:3,3]
        target_bind = target[3][name][:3,:3]
        initial = between(target_bind[None,:,1],(basis@unit(direction))[None])[0]@target_bind
        delta = basis@source_world[:,source_idx,:3,:3]@source_world[0,source_idx,:3,:3].T@basis.T
        desired[name] = delta@initial
    # Neck/head and wrist axial rotations remain captured. Their initial
    # absolute grip/face frames need per-profile visual calibration.
    for name,parent in [('Head','Chest'),('Tool_L','Hand_L'),('Tool_R','Hand_R')]:
        idx = mp[name]; delta = basis@source_world[:,idx,:3,:3]@source_world[0,idx,:3,:3].T@basis.T
        desired[name] = delta@target[3][name][:3,:3]
    stats = {'mapping':'anatomical-reference-with-captured-twist','scale':ratio,'source_floor':floor,
             'weapon_calibration':'required','head_calibration':'required','foot_lock_applied':foot_lock}
    if foot_lock:
        stats.update(lock_feet(motion,source_world,mp,desired,hip,travel,target,ratio))
    _,frames = target_world(target,desired,hip)
    return attributes(motion.times,frames,travel),stats

def validate(payload):
    tracks = payload['animation']; required = {'Root','Torso','Chest','Head','Coord'}
    required |= {p+'_'+s for p in ['Thigh','Leg','Knee','Shoulder','Arm','Hand','Tool','Elbow'] for s in 'LR'}
    if {t['name'] for t in tracks} != required:
        raise ValueError('Target does not contain exactly 20 biped joints and Coord')
    times = np.array(tracks[0]['time'])
    if len(times)<2 or times[0] != 0 or np.any(np.diff(times)<=0):
        raise ValueError('Invalid converted timestamps')
    max_angular = 0
    for track in tracks:
        if track['time'] != tracks[0]['time'] or len(track['transform']) != len(times):
            raise ValueError('Unaligned target tracks')
        quats = np.array([v['rot'] for v in track['transform']])
        pos = np.array([v['loc'] for v in track['transform']])
        if not np.isfinite(quats).all() or not np.isfinite(pos).all() or np.max(np.abs(np.linalg.norm(quats,axis=1)-1))>1e-5:
            raise ValueError('Invalid target quaternion/position')
        rotations = Rotation.from_quat(quats[:,[1,2,3,0]])
        angles = (rotations[:-1].inv()*rotations[1:]).magnitude()/np.diff(times)
        max_angular = max(max_angular,float(np.rad2deg(angles).max()))
    coord = np.array([v['loc'] for v in tracks[-1]['transform']])
    speed = np.linalg.norm(np.diff(coord,axis=0),axis=1)/np.diff(times)
    return {'duration':float(times[-1]),'samples':len(times),'max_angular_degrees_per_second':max_angular,
            'max_root_blocks_per_second':float(speed.max()),'travel_bounds_min':coord.min(axis=0).tolist(),
            'travel_bounds_max':coord.max(axis=0).tolist(),'end_travel':coord[-1].tolist()}
