"""BVH and glTF readers. Every rotation follows the declared source order."""
from __future__ import annotations
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
import base64, json, re, struct
import numpy as np
from scipy.spatial.transform import Rotation, Slerp

@dataclass
class Motion:
    names: list[str]
    parents: list[int]
    times: np.ndarray
    position: np.ndarray
    rotation: np.ndarray  # scipy / glTF xyzw
    rest_position: np.ndarray
    rest_rotation: np.ndarray
    scale: np.ndarray | None = None
    rest_scale: np.ndarray | None = None

    def slice(self,start,end):
        if not 0<=start<end<=len(self.times) or end-start<2:
            raise ValueError('Invalid source frame range')
        return Motion(self.names,self.parents,self.times[start:end]-self.times[start],
                      self.position[start:end],self.rotation[start:end],self.rest_position,self.rest_rotation,
                      self.scale[start:end] if self.scale is not None else None,self.rest_scale)

    def world(self, rest=False):
        pos = self.rest_position[None] if rest else self.position
        quat = self.rest_rotation[None] if rest else self.rotation
        shape = pos.shape[:2]
        out = np.broadcast_to(np.eye(4), (*shape,4,4)).copy()
        out[:,:,:3,:3] = Rotation.from_quat(quat.reshape(-1,4)).as_matrix().reshape(*shape,3,3)
        scale = self.rest_scale[None] if rest and self.rest_scale is not None else self.scale if not rest else None
        if scale is not None:
            out[:,:,:3,:3] *= scale[:,:,None,:]
        out[:,:,:3,3] = pos
        done = set()
        def visit(i):
            if i in done:
                return
            p = self.parents[i]
            if p >= 0:
                visit(p)
                out[:,i] = out[:,p] @ out[:,i]
            done.add(i)
        for i in range(len(self.names)):
            visit(i)
        if not np.isfinite(out).all():
            raise ValueError('Non-finite skeleton transform')
        return out

@lru_cache(maxsize=2)
def _bvh_cached(path,size,modified_ns):
    text = Path(path).read_text(encoding='utf-8-sig')
    if text.startswith('version https://git-lfs.github.com/spec/v1'):
        raise ValueError('Unresolved Git LFS pointer')
    header, data = re.split(r'\bMOTION\b',text,maxsplit=1)
    tokens = re.findall(r'[^\s{}]+|[{}]',header)
    names, parents, offsets, channels = [], [], [], []
    pos = 0
    def take(expected=None):
        nonlocal pos
        if pos >= len(tokens):
            raise ValueError('Truncated BVH hierarchy')
        word = tokens[pos]; pos += 1
        if expected is not None and word != expected:
            raise ValueError(f'Expected {expected}, got {word}')
        return word
    def node(parent):
        nonlocal pos
        kind = take()
        if kind == 'End':
            take('Site'); take('{'); take('OFFSET')
            for _ in range(3): float(take())
            take('}'); return
        if kind not in ('ROOT','JOINT'):
            raise ValueError(f'Unexpected BVH joint: {kind}')
        name = take(); idx = len(names)
        if name in names:
            raise ValueError('Ambiguous duplicate bone name')
        names.append(name); parents.append(parent)
        take('{'); take('OFFSET'); offsets.append([float(take()) for _ in range(3)])
        take('CHANNELS'); count = int(take()); ch = [take() for _ in range(count)]
        valid = {a + b for a in 'XYZ' for b in ('position','rotation')}
        if not set(ch) <= valid or len(ch) != len(set(ch)):
            raise ValueError(f'Unsupported BVH channels: {ch}')
        channels.append(ch)
        while tokens[pos] != '}':
            node(idx)
        take('}')
    take('HIERARCHY'); node(-1)
    if pos != len(tokens):
        raise ValueError('Trailing BVH hierarchy data')
    match = re.match(r'\s*Frames:\s*(\d+)\s*Frame\s+Time:\s*([\d.eE+\-]+)\s*(.*)', data, re.S)
    if not match:
        raise ValueError('Missing BVH frame count/time')
    frames, dt = int(match[1]), float(match[2])
    if frames < 2 or not np.isfinite(dt) or not .001 <= dt <= 1:
        raise ValueError('Invalid BVH frame count/time')
    width = sum(map(len,channels))
    values = np.fromstring(match[3],sep=' ',dtype=np.float64)
    if values.size != frames * width or not np.isfinite(values).all():
        raise ValueError(f'BVH frame data mismatch: {values.size} values, expected {frames*width}')
    values = values.reshape(frames,width)
    offsets = np.asarray(offsets,dtype=float)
    translations = np.broadcast_to(offsets,(frames,len(names),3)).copy()
    rotations = np.zeros((frames,len(names),4)); rotations[:,:,3] = 1
    cursor = 0
    for i,ch in enumerate(channels):
        block = values[:,cursor:cursor+len(ch)]; cursor += len(ch)
        axes, columns = [], []
        for j,label in enumerate(ch):
            if label.endswith('position'):
                # Six-channel exports (including Bandai) store the local
                # translation itself, not a second copy of the OFFSET.
                translations[:,i,'XYZ'.index(label[0])] = block[:,j]
            else:
                axes.append(label[0]); columns.append(j)
        if axes:
            if len(axes) != 3:
                raise ValueError('Partial BVH rotation channels are unsupported')
            rotations[:,i] = Rotation.from_euler(''.join(axes),block[:,columns],degrees=True).as_quat()
    rest_rot = np.zeros((len(names),4)); rest_rot[:,3] = 1
    return Motion(names,parents,np.arange(frames)*dt,translations,rotations,offsets,rest_rot)

def bvh(path):
    path=Path(path).resolve(); stat=path.stat()
    return _bvh_cached(str(path),stat.st_size,stat.st_mtime_ns)

class Gltf:
    def __init__(self,path):
        self.path = Path(path)
        raw = self.path.read_bytes()
        binary = None
        if self.path.suffix.lower() == '.glb':
            magic,version,total = struct.unpack_from('<III',raw)
            if magic != 0x46546c67 or version != 2 or total != len(raw):
                raise ValueError('Invalid GLB header')
            offset = 12; doc = None
            while offset < len(raw):
                size,kind = struct.unpack_from('<II',raw,offset); offset += 8
                if offset+size > len(raw):
                    raise ValueError('Truncated GLB chunk')
                chunk = raw[offset:offset+size]; offset += size
                if kind == 0x4e4f534a: doc = json.loads(chunk)
                elif kind == 0x004e4942: binary = chunk
            if doc is None:
                raise ValueError('GLB has no JSON chunk')
            self.doc = doc
        else:
            self.doc = json.loads(raw)
        self.buffers = []
        for info in self.doc.get('buffers',[]):
            uri = info.get('uri')
            if uri is None:
                payload = binary
            elif uri.startswith('data:'):
                payload = base64.b64decode(uri.split(',',1)[1],validate=True)
            else:
                external = (self.path.parent / uri).resolve()
                if not external.is_relative_to(self.path.parent.resolve()):
                    raise ValueError('glTF external buffer escapes its directory')
                payload = external.read_bytes()
            if payload is None or len(payload) < info['byteLength']:
                raise ValueError('Missing/truncated glTF buffer')
            self.buffers.append(payload)
        self.nodes = self.doc.get('nodes',[])
        self.names = [n.get('name',f'node_{i}') for i,n in enumerate(self.nodes)]
        if len(set(self.names)) != len(self.names):
            raise ValueError('Ambiguous glTF node names')
        self.parents = [-1]*len(self.nodes)
        for i,node in enumerate(self.nodes):
            for child in node.get('children',[]):
                if self.parents[child] >= 0:
                    raise ValueError('glTF node has multiple parents')
                self.parents[child] = i
        for i in range(len(self.nodes)):
            visited = set(); current = i
            while current >= 0:
                if current in visited:
                    raise ValueError('Cyclic glTF hierarchy')
                visited.add(current); current = self.parents[current]
        self.trans = np.array([n.get('translation',[0,0,0]) for n in self.nodes],float)
        self.quat = np.array([n.get('rotation',[0,0,0,1]) for n in self.nodes],float)
        self.scale = np.array([n.get('scale',[1,1,1]) for n in self.nodes],float)
        for i,node in enumerate(self.nodes):
            if 'matrix' in node:
                m = np.array(node['matrix']).reshape(4,4).T
                self.trans[i] = m[:3,3]; self.scale[i] = np.linalg.norm(m[:3,:3],axis=0)
                self.quat[i] = Rotation.from_matrix(m[:3,:3]/self.scale[i]).as_quat()
        self.animations = {a.get('name',f'clip_{i}'):a for i,a in enumerate(self.doc.get('animations',[]))}

    @lru_cache(maxsize=1024)
    def array(self,index):
        a = self.doc['accessors'][index]
        if a.get('sparse') or a.get('normalized'):
            raise ValueError('Sparse/normalized animation accessors are unsupported')
        view = self.doc['bufferViews'][a['bufferView']]
        dtype = {5120:'i1',5121:'u1',5122:'<i2',5123:'<u2',5125:'<u4',5126:'<f4'}[a['componentType']]
        width = {'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}[a['type']]
        item = np.dtype(dtype).itemsize
        stride = view.get('byteStride',item*width)
        offset = view.get('byteOffset',0)+a.get('byteOffset',0)
        if stride < item*width or a.get('byteOffset',0) + (max(0,a['count']-1))*stride + item*width > view['byteLength']:
            raise ValueError('glTF accessor is outside its buffer view')
        result = np.ndarray((a['count'],width),dtype=dtype,buffer=self.buffers[view['buffer']],offset=offset,strides=(stride,item)).astype(float)
        if not np.isfinite(result).all():
            raise ValueError('Non-finite glTF animation values')
        return result

    def duration(self,name):
        return max(float(self.array(s['input'])[-1,0]) for s in self.animations[name]['samplers'])

    def motion(self,name,fps=30):
        animation = self.animations[name]; duration = self.duration(name)
        if duration <= 0:
            raise ValueError('Zero-duration glTF clip')
        # Include original keys as well as the regular sampling grid, retaining
        # exact authored contacts/endpoints and speed without time-warping.
        times = np.unique(np.r_[np.arange(int(duration*fps)+1)/fps,duration,
                              np.concatenate([self.array(s['input']).ravel() for s in animation['samplers']])])
        # Float32 source keys and the float64 sampling grid differ by a few
        # nanoseconds. Merge those aliases before rounding serialized times.
        times = times[np.r_[True,np.diff(times)>1e-5]]
        if duration-times[-1]<1e-5: times[-1]=duration
        t = np.broadcast_to(self.trans,(len(times),*self.trans.shape)).copy()
        q = np.broadcast_to(self.quat,(len(times),*self.quat.shape)).copy()
        scale = np.broadcast_to(self.scale,(len(times),*self.scale.shape)).copy()
        for channel in animation['channels']:
            sampler = animation['samplers'][channel['sampler']]
            ts = self.array(sampler['input']).ravel(); vals = self.array(sampler['output'])
            if not len(ts) or np.any(np.diff(ts) <= 0):
                raise ValueError('Non-increasing glTF key times')
            mode = sampler.get('interpolation','LINEAR'); idx = channel['target']['node']; prop = channel['target']['path']
            if prop == 'weights':
                raise ValueError('Morph/facial animation needs a supported target face rig')
            if mode not in ('LINEAR','STEP'):
                raise ValueError(f'Unsupported interpolation {mode}; needs baking')
            if len(vals) != len(ts):
                raise ValueError('Animation input/output length mismatch')
            x = np.clip(times,ts[0],ts[-1])
            if mode == 'STEP' or len(ts) == 1:
                evaluated = vals[np.maximum(0,np.searchsorted(ts,x,side='right')-1)]
            elif prop == 'rotation':
                evaluated = Slerp(ts,Rotation.from_quat(vals))(x).as_quat()
            else:
                evaluated = np.stack([np.interp(x,ts,vals[:,j]) for j in range(vals.shape[1])],axis=-1)
            if prop == 'translation': t[:,idx] = evaluated
            elif prop == 'rotation': q[:,idx] = evaluated
            elif prop == 'scale':
                if np.max(np.abs(evaluated-self.scale[idx])) > 1e-4:
                    raise ValueError('Animated bone scale needs a dedicated retarget profile')
                scale[:,idx] = evaluated
            else:
                raise ValueError(f'Unsupported glTF animation path {prop}')
        return Motion(self.names,self.parents,times,t,q,self.trans,self.quat,scale,self.scale)

@lru_cache(maxsize=2)
def _gltf_cached(path,size,modified_ns):
    return Gltf(path)

def gltf(path):
    path=Path(path).resolve();stat=path.stat()
    return _gltf_cached(str(path),stat.st_size,stat.st_mtime_ns)
