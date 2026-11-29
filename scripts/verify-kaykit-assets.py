#!/usr/bin/env python3
"""Validate the separately generated KayKit preview resource bundle."""
import hashlib,json,math,sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
 catalog=json.loads(z.read('assets/sao/preview/kaykit/catalog.json'))
 assert catalog['schema']==1 and len(catalog['entries'])==34
 seen=set();frames=0
 for e in catalog['entries']:
  assert e['name'] not in seen;seen.add(e['name'])
  raw=z.read('assets/sao/animmodels/animations/preview/kaykit/'+e['name']+'.json')
  assert hashlib.sha256(raw).hexdigest()==e['sha256']
  d=json.loads(raw);t=d['animation'][0]['time']
  assert d['format']=='attributes' and len(t)==e['samples'] and all(b>a for a,b in zip(t,t[1:]))
  assert len(d['animation'])==21 and len({x['name'] for x in d['animation']})==21
  for track in d['animation']:
   assert track['time']==t and len(track['transform'])==len(t)
   for f in track['transform']:
    assert len(f['rot'])==4 and len(f['loc'])==3 and math.isclose(math.hypot(*f['rot']),1,abs_tol=2e-6)
    assert all(math.isfinite(x) for x in f['loc']) and f['sca']==[1,1,1]
  co=d['animation'][-1];assert co['name']=='Coord'
  assert all(f['loc'][1]==0 for f in co['transform'])
  assert max(math.dist(a['loc'],b['loc']) for a,b in zip(co['transform'],co['transform'][1:]))<=1.2
  frames+=20*len(t)
 assert frames==29280
 print('PASS: 34 native resources, 29,280 body joint keyframes, all hashes and phase tracks valid')
