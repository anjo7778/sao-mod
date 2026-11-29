#!/usr/bin/env python3
"""Slice the approved native UAL2 lab clips into paid attacks, preserving all poses."""
import argparse,copy,hashlib,json,zipfile
from pathlib import Path
P='assets/sao/animmodels/animations/preview/ual2/'
C='assets/sao/animmodels/animations/biped/combat/ual2/'
CAT='assets/sao/preview/ual2/combat_catalog.json'
# source clip, inclusive start/end sample, original contact window, impact sample.
A=('attack_a',0,42,5,10,7); B=('attack_b',0,47,5,10,7)
C1=('heavy_cut',0,14,3,9,6); C2=('heavy_cut',14,60,18,24,21)
D=('dash',0,47,7,12,9)
R1=('regular_combo',0,14,5,10,7);R2=('regular_combo',14,30,19,24,21);R3=('regular_combo',30,42,34,39,36);R4=('regular_combo',42,90,45,51,48)
H1=('heavy_combo',0,24,12,17,14);H2=('heavy_combo',24,45,30,36,34);H3=('heavy_combo',45,66,51,56,53);H4=('heavy_combo',66,130,76,81,78)
PLANS={
 'horizontal':([A],30),'slant':([B],30),'vertical':([C2],30),'sonic_leap':([D],30),
 'horizontal_square':([R1,R2,R3,R4],80),'vertical_square':([H1,H2,H3,H4],80),
 'twin_fang':([R1,B],80),'cross_slash':([C1,C2],80),
 'tempest':([R1,R2,C2],80),'rising_arc':([C1,C2,H3,H4],80),
 'starfall':([R1,R2,R3,R4,C2],130),'eclipse':([H1,H2,H3,H4,C1,C2],156),
}
def build(lab,output):
    with zipfile.ZipFile(lab) as z:
        blobs={n:z.read(n) for n in z.namelist() if not n.endswith('/')}
    source={n:json.loads(blobs[P+n+'.json']) for n in ('attack_a','attack_b','heavy_cut','dash','regular_combo','heavy_combo','block')}
    entries=[];files={};handoffs=0
    for skill,(segments,reserve) in PLANS.items():
        rawtime=sum((end-start)/30 for _,start,end,*_ in segments)
        scale=min(1.,(reserve-3*len(segments)-2)/20/rawtime)
        previous=None
        for i,(name,start,end,hit0,hit1,impact) in enumerate(segments):
            assert start<hit0<impact<hit1<end
            data=source[name];times=[round((j-start)/30*scale,7) for j in range(start,end+1)];duration=times[-1]
            tracks=[];root=None
            for track in data['animation']:
                frames=copy.deepcopy(track['transform'][start:end+1]);assert len(frames)==len(times)
                if track['name']=='Coord':
                    initial=frames[0]['loc'][2]
                    for f in frames:f['loc']=[0,0,round(f['loc'][2]-initial,7)]
                    root=[-f['loc'][2] for f in frames]
                tracks.append({'name':track['name'],'time':times,'transform':frames})
            assert root is not None and len(tracks)==21
            stem=skill+(f'_strike_{i+1}' if i else '')
            path=C+stem+'.json';raw=json.dumps({'format':'attributes','animation':tracks},separators=(',',':')).encode();files[path]=raw
            pre=times[hit0-start];contact=times[hit1-start];recovery=max(contact+.005,duration-.015)
            assert 0<pre<contact<recovery<duration
            if previous and previous[0]==name and previous[1]==start:
                for a,b in zip(previous[2],tracks):
                    if a['name']=='Coord':continue
                    f,g=a['transform'][-1],b['transform'][0]
                    assert f['loc']==g['loc'] and abs(1-abs(sum(x*y for x,y in zip(f['rot'],g['rot']))))<2e-6
                handoffs+=1
            previous=(name,end,tracks)
            entries.append(dict(skill=skill.upper(),strike=i,path='sao:biped/combat/ual2/'+stem,source=name,source_first=start,source_last=end,
              pre=pre,contact=contact,recovery=round(recovery,7),duration=duration,minForward=min(root),maxForward=max(root),impactForward=max(.0,root[impact-start]),
              speedScale=round(scale,6),sha256=hashlib.sha256(raw).hexdigest()))
    assert len(entries)==34 and len(files)==34
    files[CAT]=json.dumps({'schema':1,'source':'Quaternius UAL2 Standard root motion CC0','entries':entries},indent=2).encode()
    blobs.update(files)
    with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
        for name,data in sorted(blobs.items()):z.writestr(name,data)
    print('PASS: 12 techniques, 34 native strike clips,',handoffs,'identical adjacent source handoffs; seven full lab clips retained')
    return entries
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('lab',type=Path);p.add_argument('output',type=Path);a=p.parse_args();build(a.lab,a.output)
