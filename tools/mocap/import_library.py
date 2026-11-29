#!/usr/bin/env python3
"""Reusable acquisition, cataloguing, retargeting and evidence-gated packaging.

Original data and candidates live in --cache, outside all mod resource roots.
Nothing is promoted by scan/convert/review-pack. See docs/MOCAP_LIBRARY.md.
"""
from __future__ import annotations
import argparse, collections, csv, hashlib, html, json, re, sys, time, zipfile
from pathlib import Path
import numpy as np
from acquire import acquire, digest, extract
from motion import bvh, gltf
from retarget import convert, mapping, validate
from scipy.signal import find_peaks

HERE = Path(__file__).resolve().parent

def read(path,default=None):
    return json.loads(Path(path).read_text(encoding='utf-8')) if Path(path).exists() else default

def write(path,value):
    path = Path(path); path.parent.mkdir(parents=True,exist_ok=True)
    temp = path.with_name(path.name+'.tmp')
    temp.write_text(json.dumps(value,indent=2,ensure_ascii=False,allow_nan=False)+'\n',encoding='utf-8')
    temp.replace(path)

def slug(value):
    return re.sub(r'[^a-z0-9]+','_',value.lower()).strip('_')[:78]

def categorize(name):
    text = re.sub(r'([a-z])([A-Z])',r'\1 \2',name).lower().replace('_',' ').replace('-',' ')
    groups = [
        ('combat','bow',r'crossbow|archer|bow.*(aim|shoot|attack|draw|idle)|ranged.*bow'),('combat','shield',r'shield'),
        ('combat','dual_swords',r'dual|two swords'),('combat','greatsword',r'greatsword|two.?hand.*(melee|sword)|2h.*melee'),
        ('combat','sword',r'sword|slash'),('combat','one_handed',r'melee.*1h|one.?hand.*melee'),('combat','spear',r'spear|polearm|lance'),
        ('combat','axe_hammer',r'axe.*attack|hammer.*attack'),('combat','unarmed',r'punch|kick|jab|hook|uppercut|martial|fight|boxing|sparr'),
        ('combat','magic',r'magic|spell|cast.*spell'),('combat','draw_sheathe',r'sheath|draw.*weapon|equip'),
        ('combat','defense',r'block|parry|counter|guard'),('combat','dodge',r'dodge|evad|retreat|roll|dash.*(back|left|right)'),
        ('npc','training',r'push\s*ups|sit\s*ups|exercis|training'),
        ('reactions','death',r'death|dying|die\b|dead'),('reactions','stagger_fall_recovery',r'stagger|stumble|knock|fall|get.?up|recover|pain|hit|damage|push'),
        ('npc','crafting',r'hammer|chop|pickax|saw|dig|work|craft|blacksmith|lockpick'),
        ('npc','fishing',r'fish'),('npc','cooking_eating',r'\b(?:cook(?:ing)?|eat(?:ing)?|drink(?:ing)?)\b'),('npc','reading',r'\bread(?:ing)?\b|book'),
        ('npc','rest',r'sit|sitting|sleep|lying|laying|rest'),('npc','celebration',r'cheer|victory|celebr|dance|clap'),
        ('npc','conversation_gesture',r'wave|hands|raise|bow|bye|guide|respond|call|talk|greet|interact|emote|point|gesture'),
        ('movement','jump_land',r'jump|landing|hop|\bskip(?:ping)?\b'),('movement','climb_parkour',r'climb|parkour|vault|obstacle'),
        ('movement','swim',r'swim'),('movement','crouch_sneak',r'crouch|sneak|crawl|ground'),
        ('movement','sprint',r'sprint|dash'),('movement','run',r'run|jog|\bfr\b|\bbr\b|\bsr\b'),
        ('movement','walk_turn',r'walk|turn|\bfw\b|\bbw\b|\bsw\b'),('npc','idle',r'idle|stand|\bid\b')
    ]
    tags = []
    for group,activity,pattern in groups:
        if re.search(pattern,text): tags.append((group,activity))
    group,activity = tags[0] if tags else ('other','review')
    return {'category':group,'activity':activity,'tags':[g+'/'+a for g,a in tags],
            'category_confidence':'filename_inferred','semantic_review_required':True}

def records_for_source(source,cache):
    sid = source['id']; root = cache/source['folder']
    cuts={}
    if sid=='100style':
        metadata=next((p for p in (cache/'extracted'/sid).rglob('Frame_Cuts.csv') if '__MACOSX' not in p.parts),None)
        if metadata is None: raise ValueError('100STYLE author-provided Frame_Cuts.csv is required')
        with metadata.open(encoding='utf-8-sig',newline='') as f:
            cuts={row['STYLE_NAME'].casefold():row for row in csv.DictReader(f)}
    if sid == 'bandai':
        files = sorted((root/'dataset').rglob('*.bvh'))
    elif source['method'] == 'git':
        files = sorted((cache/'extracted'/sid).rglob('*.bvh'))
    elif source['profile'] in ('ual','kaykit'):
        files = sorted((cache/'extracted'/sid).rglob('*.glb'))
        files = [p for p in files if ('_Standard_RM' in p.stem if source['profile']=='ual' else p.stem.startswith('Rig_'))]
    else:
        files = sorted((cache/'extracted'/sid).rglob('*.bvh'))
    for path in files:
        if '__MACOSX' in path.parts or path.name.startswith('._'):
            continue
        rel = path.relative_to(cache).as_posix(); sha = digest(path)
        if path.suffix.lower() == '.bvh':
            with path.open(encoding='utf-8-sig') as f:
                header = ''
                for line in f:
                    header += line
                    if line.strip().startswith('Frame Time:'): break
            n = re.search(r'Frames:\s*(\d+)',header); dt = re.search(r'Frame\s+Time:\s*([\d.eE+\-]+)',header)
            clips = [(path.stem,(int(n[1])-1)*float(dt[1]) if n and dt else None,int(n[1]) if n else None)]
        else:
            doc = gltf(str(path)); clips = [(name,doc.duration(name),None) for name in doc.animations]
        for name,duration,frames in clips:
            identity = sid+'\0'+rel+'\0'+name
            cid = sid+'/'+slug(name)+'_'+hashlib.sha256(identity.encode()).hexdigest()[:10]
            record = {'id':cid,'source':sid,'file':rel,'clip':name,'format':path.suffix[1:].lower(),
                'source_sha256':sha,'source_revision':source.get('revision'),'duration':duration,'frames':frames,
                'license':source['license'],'credit':source['credit'],'source_url':source['url'],
                'redistribution':source['redistribution'],'status':'acquired','in_game_validated':False,
                **categorize(name)}
            if cuts:
                style,take=path.stem.rsplit('_',1); row=cuts.get(style.casefold())
                if not row or row.get(take+'_START','N/A')=='N/A':
                    record.update(status='rejected',reason='Missing author-provided calibration cuts')
                else:
                    start,stop=int(row[take+'_START']),int(row[take+'_STOP'])
                    if frames is None or duration is None or not 0<=start<stop<=frames:
                        record.update(status='rejected',reason='Invalid author-provided frame cuts for this source file')
                    else:
                        step=duration/(frames-1)
                        record.update(source_total_frames=frames,source_frames=[start,stop],available_source_frames=[start,stop],
                            source_time_range=[start*step,(stop-1)*step],duration=(stop-start-1)*step,frames=stop-start,
                            trim_metadata='100STYLE/Frame_Cuts.csv; stop treated as exclusive')
            if re.search(r'(^|[^a-z])(t.?pose|bind.?pose|calibration|reference)([^a-z]|$)',name.lower()):
                record.update(status='rejected',reason='Reference/calibration pose, not a playable RPG action')
            yield record

def scan(sources,cache):
    previous = {r['id']:r for r in read(cache/'catalog.json',{'animations':[]})['animations']}
    records = []; errors = []; seen = {}
    for source in sources:
        count = 0
        try:
            for record in records_for_source(source,cache):
                old = previous.get(record['id'])
                if old and old['source_sha256']==record['source_sha256']:
                    if old.get('source_frames')==record.get('source_frames') or old['status']=='segmented_source':
                        fresh=record; record=old.copy()
                        for key in ('category','activity','tags','category_confidence','semantic_review_required','duration','frames',
                                    'source_frames','source_total_frames','available_source_frames','source_time_range','trim_metadata'):
                            if key in fresh: record[key]=fresh[key]
                key = (record['source_sha256'],record['clip'])
                if key in seen:
                    record.update(status='duplicate',duplicate_of=seen[key],reason='Byte-identical source and clip')
                seen[key] = record['id']; records.append(record); count += 1
        except Exception as exc:
            errors.append({'source':source['id'],'error':str(exc)})
        print(f'{source["id"]}: {count} animation records',flush=True)
    catalog = {'schema':1,'created_utc':time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime()),
               'sources':sources,'animations':records,'source_errors':errors,
               'discovered_not_downloaded':read(HERE/'sources.json')['discovered_not_downloaded']}
    parents = {r['id']:r for r in records}
    for child in previous.values():
        if child.get('parent_id') not in parents or child['source_sha256']!=parents[child['parent_id']]['source_sha256']:
            continue
        bounds=parents[child['parent_id']].get('available_source_frames')
        if bounds and (child['source_frames'][0]<bounds[0] or child['source_frames'][1]>bounds[1]):
            child.update(status='rejected',reason='Segment crosses author-provided calibration/setup frame cuts',in_game_validated=False)
        catalog['animations'].append(child)
    write(cache/'catalog.json',catalog)
    return catalog

def fingerprint(motion):
    # Decoded exact-motion duplicates only: preserve twist, timing, root
    # height and heading. Similar movements are not deleted automatically.
    mp = mapping(motion); indices = [v for _,v in sorted(mp.items()) if v is not None]
    world = motion.world(); pos = world[:,indices,:3,3].copy()
    pos -= world[0,mp['Root'],:3,3]
    quat = motion.rotation[:,indices].copy()
    quat *= np.where(quat[:,:,-1:]<0,-1,1)
    h = hashlib.sha256()
    for arr in (motion.times,pos,quat):
        h.update(np.round(arr,5).astype('<f8').tobytes())
    return h.hexdigest()

def segment_long_takes(cache,only=None,max_per_take=4):
    """Extract review candidates at observed rest/stance boundaries.

    No arbitrary fixed-length chopping. Segments keep native samples and are
    explicitly awaiting semantic and transition review. Whole takes survive.
    """
    catalog=read(cache/'catalog.json'); existing={r['id'] for r in catalog['animations']}; children=[]
    for record in catalog['animations']:
        if record['status']!='needs_segmentation' or record['format']!='bvh' or (only and record['source'] not in only):
            continue
        try:
            motion=bvh(cache/record['file']); mp=mapping(motion); world=motion.world(); dt=float(np.median(np.diff(motion.times)))
            leg=sum(np.linalg.norm(world[0,mp[b],:3,3]-world[0,mp[a],:3,3]) for a,b in [('Thigh_R','Leg_R'),('Leg_R','Foot_R')])
            hips=world[:,mp['Root'],:3,3]; root_speed=np.r_[0,np.linalg.norm(np.diff(hips,axis=0),axis=1)/dt]/leg
            indices=[mp[n] for n in ('Arm_L','Arm_R','Hand_L','Hand_R','Thigh_L','Thigh_R','Leg_L','Leg_R')]
            rotations=motion.rotation[:,indices]; from scipy.spatial.transform import Rotation
            q=Rotation.from_quat(rotations.reshape(-1,4)).as_matrix().reshape(len(motion.times),len(indices),3,3)
            dot=np.einsum('njab,njab->nj',q[1:],q[:-1]); angular=np.arccos(np.clip((dot-1)/2,-1,1)).mean(axis=1)/dt
            energy=root_speed+np.r_[0,angular]*.15
            kernel=max(3,round(.18/dt)); energy=np.convolve(energy,np.ones(kernel)/kernel,mode='same')
            points,_=find_peaks(-energy,distance=max(2,round(.55/dt)),prominence=.03)
            locomotion=record['category']=='movement' or record['source']=='100style'
            if locomotion:
                foot=world[:,mp['Foot_R'],:3,3]; height=foot[:,1]; floor=np.quantile(height,.03)
                speed=np.r_[np.inf,np.linalg.norm(np.diff(foot,axis=0),axis=1)/dt]/leg
                contact=(height<floor+leg*.065)&(speed<.45)
                points=np.flatnonzero(contact&~np.r_[False,contact[:-1]])
                points=points[np.r_[True,np.diff(points)>round(.45/dt)]]
            # Boundaries near recording setup/end poses are withheld. The
            # 100STYLE supplied cuts can be added as explicit frame overrides.
            points=points[(points>round(1/dt))&(points<len(motion.times)-round(1/dt))]
            if record.get('available_source_frames'):
                first,last=record['available_source_frames']
                points=points[(points>=first)&(points<last)]
            ranges=[]; cursor=0
            while cursor<len(points)-1:
                start=int(points[cursor]); candidates=points[(points>start+round(1.2/dt))&(points<=start+round(8/dt))]
                if len(candidates):
                    end=int(candidates[min(len(candidates)-1,2)])+1
                    ranges.append((start,end)); cursor=int(np.searchsorted(points,end))
                else: cursor+=1
            if len(ranges)>max_per_take:
                ranges=[ranges[i] for i in np.linspace(0,len(ranges)-1,max_per_take,dtype=int)]
            child_ids=[]
            for start,end in ranges:
                suffix=hashlib.sha256(f'{record["id"]}:{start}:{end}'.encode()).hexdigest()[:10]
                cid=record['source']+'/'+slug(record['clip'])+'_segment_'+suffix
                child_ids.append(cid)
                if cid in existing: continue
                child={k:v for k,v in record.items() if k not in ('reason','metrics','converted','converted_sha256','motion_sha256')}
                child.update(id=cid,parent_id=record['id'],clip=record['clip']+f' [frames {start}:{end}]',source_clip=record['clip'],
                    source_frames=[start,end],source_time_range=[float(motion.times[start]),float(motion.times[end-1])],
                    duration=float(motion.times[end-1]-motion.times[start]),frames=end-start,status='acquired',
                    segmentation='source stance/rest minima; semantic and transition review required')
                children.append(child);existing.add(cid)
            if child_ids:
                record.update(status='segmented_source',segments=child_ids,reason='Original retained; native-frame candidate segments extracted at observed motion boundaries')
        except Exception as exc:
            record['segmentation_error']=str(exc)
    catalog['animations'].extend(children);write(cache/'catalog.json',catalog)
    print(f'{len(children)} native-frame candidate segments extracted; none approved',flush=True)

def convert_catalog(sources,cache,ef,ids=None,max_seconds=60,limit=None,foot_lock=True,retry=False):
    catalog = read(cache/'catalog.json'); profiles = {s['id']:s['profile'] for s in sources}
    target_sha = digest(ef); seen = {r['motion_sha256']:r['id'] for r in catalog['animations'] if r.get('motion_sha256') and r['status']!='duplicate'}
    done = 0; started = time.monotonic(); source_hashes={}
    for record in catalog['animations']:
        if ids and record['id'] not in ids and record['source'] not in ids:
            continue
        if record['status']!='acquired' and not (retry and record['status'] in ('rejected','needs_segmentation','converted_candidate')):
            continue
        if limit is not None and done>=limit:
            break
        if record['duration'] is not None and record['duration']>max_seconds:
            record.update(status='needs_segmentation',reason=f'Long take exceeds {max_seconds:g}s; needs semantic clip boundaries before runtime use')
            continue
        try:
            source = cache/record['file']
            stat=source.stat(); hash_key=(str(source),stat.st_size,stat.st_mtime_ns)
            if hash_key not in source_hashes: source_hashes[hash_key]=digest(source)
            if source_hashes[hash_key]!=record['source_sha256']:
                raise ValueError('Source changed since scan; rescan first')
            motion = bvh(source) if record['format']=='bvh' else gltf(str(source)).motion(record['clip'])
            if record.get('source_frames'):
                motion=motion.slice(*record['source_frames'])
            content = fingerprint(motion)
            if content in seen and seen[content]!=record['id']:
                record.update(status='duplicate',duplicate_of=seen[content],reason='Identical decoded motion, root and timing')
                continue
            payload,stats = convert(motion,ef,profiles[record['source']],foot_lock=foot_lock)
            quality = validate(payload)
            expected = motion.times[-1]-motion.times[0]
            if abs(quality['duration']-expected)>1e-6:
                raise ValueError('Retarget changed source duration')
            issues = []
            if quality['max_angular_degrees_per_second']>1800: issues.append('rotation discontinuity above 1800 degrees/s')
            if quality['max_root_blocks_per_second']>15: issues.append('root travel exceeds 15 blocks/s')
            if stats.get('max_foot_lock_error',0)>.03: issues.append('unreachable planted-foot correction above .03 blocks')
            if stats.get('max_ik_adjustment_degrees',0)>35: issues.append('foot IK changes the pose by over 35 degrees')
            record.update(metrics={**quality,**stats},target_sha256=target_sha,motion_sha256=content)
            if issues:
                record.update(status='rejected',reason='; '.join(issues)); continue
            dest = cache/'converted'/(record['id']+'.json')
            dest.parent.mkdir(parents=True,exist_ok=True)
            data = json.dumps(payload,separators=(',',':'),allow_nan=False).encode()
            dest.write_bytes(data)
            record.update(status='converted_candidate',converted=dest.relative_to(cache).as_posix(),
                          converted_sha256=hashlib.sha256(data).hexdigest(),converted_bytes=len(data),
                          transition_seconds=.15,reason='Awaiting in-game and visual validation; no gameplay assignment')
            seen[content] = record['id']
        except Exception as exc:
            record.update(status='rejected',reason=f'{type(exc).__name__}: {exc}')
        finally:
            done += 1
            if done%50==0:
                write(cache/'catalog.json',catalog)
                print(f'{done} processed in {time.monotonic()-started:.1f}s; {record["id"]}: {record["status"]}',flush=True)
    write(cache/'catalog.json',catalog)
    print(json.dumps(dict(collections.Counter(r['status'] for r in catalog['animations']))),flush=True)
    return catalog

def catalog_entry(record):
    return {k:record[k] for k in ('id','source','category','activity','license','converted_sha256','duration','transition_seconds') } | {
        'path':'mocap/'+record['id'],'metrics':record['metrics'],'in_game_validated':record['in_game_validated'],
        'validation_scope':record.get('validation_scope','unvalidated')}

def bundle(cache,ids,destination,review=False,personal=False):
    catalog = read(cache/'catalog.json'); records = [r for r in catalog['animations'] if r['id'] in ids]
    if set(ids)!={r['id'] for r in records}:
        raise ValueError('Unknown animation IDs')
    if len(records)>64 or sum(r.get('converted_bytes',0) for r in records)>32*1024*1024:
        raise ValueError('Active bundle exceeds the 64-clip / 32 MiB budget; select a smaller validated set')
    for r in records:
        if not r.get('converted') or r['status'] not in ('converted_candidate','validated'):
            raise ValueError(f'{r["id"]}: not a convertible candidate')
        if not review and (not r['in_game_validated'] or r['status']!='validated'):
            raise ValueError(f'{r["id"]}: missing actual in-game validation')
        if r['redistribution']=='no-adapted-material' and not (review and personal):
            raise ValueError('Ubisoft adapted animations cannot enter distributable packages')
        if r['license']=='CC-BY-NC-4.0' and not personal:
            raise ValueError('Bandai output requires the explicitly noncommercial personal profile')
        permitted = {'CC0-1.0','CC-BY-3.0','CC-BY-4.0'}
        if personal:
            permitted.add('CC-BY-NC-4.0')
        if not review and r['license'] not in permitted:
            raise ValueError('Dataset terms have not been admitted for this distribution profile')
        if digest(cache/r['converted'])!=r['converted_sha256']:
            raise ValueError('Candidate changed after conversion/review')
        if not review:
            approval=r.get('review',{})
            if (approval.get('id')!=r['id'] or approval.get('converted_sha256')!=r['converted_sha256']
                    or approval.get('validation_scope')!='player_body_motion_preview' or not r.get('evidence')):
                raise ValueError('Missing matching review evidence')
            for evidence in r['evidence']:
                path=Path(evidence['file'])
                if not path.is_file() or digest(path)!=evidence['sha256']:
                    raise ValueError('Missing or changed review evidence: '+str(path))
    destination = Path(destination); destination.parent.mkdir(parents=True,exist_ok=True)
    source_map = {s['id']:s for s in catalog['sources']}
    with zipfile.ZipFile(destination,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
        z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':34,'description':'SAO '+('PRIVATE UNVALIDATED mocap review' if review else 'validated animation library')}}))
        z.writestr('assets/sao/mocap/catalog.json',json.dumps({'schema':1,'review_only':review,'animations':[catalog_entry(r) for r in records]},indent=2))
        for r in records:
            z.write(cache/r['converted'],'assets/sao/animmodels/animations/mocap/'+r['id']+'.json')
        for sid in sorted({r['source'] for r in records}):
            s = source_map[sid]
            z.writestr('assets/sao/mocap/licenses/'+sid+'.txt',s['name']+'\n'+s['credit']+'\n'+s['url']+'\n'+s['license']+'\n'+s['license_url']+'\nChanges: skeleton retargeting, unit/facing conversion, root extraction, contact-gated foot IK where reported.\n')
            # Preserve original license documents as well as credit notices.
            folders = [cache/s['folder'],cache/'extracted'/sid]
            for folder in folders:
                candidates = [p for p in folder.rglob('*') if p.is_file() and p.name.lower() in ('license','license.txt','license.md') and '.git' not in p.parts]
                for i,p in enumerate(candidates[:4]):
                    z.write(p,f'assets/sao/mocap/licenses/{sid}-original-{i}.txt')
    if review:
        with zipfile.ZipFile(destination) as z:
            (destination.parent/'review-catalog.json').write_bytes(z.read('assets/sao/mocap/catalog.json'))
    return len(records)

TESTS = ('skeleton','visual','root_motion','foot_contact','transitions','performance','weapon_alignment','combat_responsiveness')

def record_review(cache,path):
    review = read(path); catalog = read(cache/'catalog.json')
    record = next(r for r in catalog['animations'] if r['id']==review['id'])
    if record['status']!='converted_candidate' or review['converted_sha256']!=record['converted_sha256'] or digest(cache/record['converted'])!=record['converted_sha256']:
        raise ValueError('Review does not match the current converted candidate')
    tests = review['tests']; evidence = []
    if review.get('validation_scope')!='player_body_motion_preview':
        raise ValueError('This pipeline currently certifies player body-motion previews only; NPC/combat routing needs its own implemented test')
    runtime_path=(Path(path).parent/review['runtime_evidence']).resolve()
    runtime=read(runtime_path)
    if not runtime or runtime.get('schema')!=1 or not runtime.get('complete') or runtime.get('evidence_kind')!='actual Minecraft framebuffer and animator':
        raise ValueError('Missing complete real Minecraft runtime evidence')
    observed=next((r for r in runtime.get('animations',[]) if r['id']==record['id']),None)
    if not observed or observed.get('result')!='playback_observed' or observed.get('captured_frames',0)<3 or observed.get('distinct_pose_samples',0)<3 or not observed.get('root_endpoint_within_tolerance'):
        raise ValueError('Candidate did not pass actual playback, capture and root synchronization checks')
    pack_path=(Path(path).parent/review['resource_pack']).resolve()
    with zipfile.ZipFile(pack_path) as z:
        asset=z.read('assets/sao/animmodels/animations/mocap/'+record['id']+'.json')
        if hashlib.sha256(asset).hexdigest()!=record['converted_sha256']:
            raise ValueError('Observed resource pack does not match this candidate')
    evidence.extend({'file':str(p),'sha256':digest(p)} for p in (runtime_path,pack_path))
    for name in TESTS:
        test = tests.get(name,{})
        if test.get('result') not in ('passed','not_applicable') or not test.get('reason'):
            raise ValueError(f'Missing completed review: {name}')
        if name in ('skeleton','visual','transitions','performance') and test['result']!='passed':
            raise ValueError(f'{name} cannot be skipped')
        if test['result']=='passed' and not test.get('evidence'):
            raise ValueError(f'{name} needs actual evidence files')
        for filename in test.get('evidence',[]):
            p = (Path(path).parent/filename).resolve()
            if not p.is_file() or p.stat().st_size==0:
                raise ValueError(f'Missing evidence: {p}')
            evidence.append({'file':str(p),'sha256':digest(p)})
    if record['category']=='combat' and any(tests[n]['result']!='passed' for n in ('weapon_alignment','combat_responsiveness')):
        raise ValueError('Combat requires actual weapon and responsiveness acceptance')
    if record['category']=='combat' and not observed.get('combat_tested'):
        raise ValueError('A playback-only probe cannot certify a combat animation')
    record.update(status='validated',in_game_validated=True,validation_scope=review['validation_scope'],review=review,evidence=evidence,
                  reason='Passed actual Minecraft body-preview review; no gameplay assignment')
    write(cache/'catalog.json',catalog)

def report(cache,destination):
    catalog = read(cache/'catalog.json'); destination = Path(destination); destination.mkdir(parents=True,exist_ok=True)
    rows = catalog['animations']; counts = dict(collections.Counter(r['status'] for r in rows))
    summary = {'total_acquired':sum(not r.get('parent_id') for r in rows),'candidate_segments':sum(bool(r.get('parent_id')) for r in rows),'libraries_downloaded':len({r['source'] for r in rows}),
        'libraries_evaluated':len(catalog['sources'])+len(catalog['discovered_not_downloaded']),
        'status_counts':counts,'converted':sum(bool(r.get('converted')) and r['status'] in ('converted_candidate','validated') for r in rows),
        'in_game_validated':sum(r['in_game_validated'] for r in rows),
        'verification':read(cache/'run-verification.json',{}),
        'libraries':[{'source':s['id'],'name':s['name'],'license':s['license'],
            'acquired':sum(r['source']==s['id'] and not r.get('parent_id') for r in rows),'segments':sum(r['source']==s['id'] and bool(r.get('parent_id')) for r in rows),'counts':dict(collections.Counter(r['status'] for r in rows if r['source']==s['id']))} for s in catalog['sources']],
        'remaining_categories':['weapon-specific katana, rapier, dagger, spear, axe, scythe and crossbow calibration',
          'weapon draw/sheathing and executions','swimming/climbing terrain synchronization','facial expressions require a face rig',
          'eating, drinking, cooking, reading and trading with prop contacts','all candidates without actual in-game review'],
        'source_errors':catalog['source_errors'],'discovered_not_downloaded':catalog['discovered_not_downloaded']}
    write(destination/'summary.json',summary); write(destination/'catalog.json',catalog)
    with (destination/'animations.csv').open('w',encoding='utf-8-sig',newline='') as f:
        fields = ['id','source','clip','category','activity','duration','status','reason','license','in_game_validated','source_sha256','converted_sha256']
        writer = csv.DictWriter(f,fields,extrasaction='ignore'); writer.writeheader(); writer.writerows(rows)
    def esc(x): return html.escape(str(x))
    library_rows = ''.join('<tr>'+''.join('<td>'+esc(s[k])+'</td>' for k in ('name','license','acquired','counts'))+'</tr>' for s in summary['libraries'])
    animation_rows = ''.join('<tr>'+''.join('<td>'+esc(r.get(k,''))+'</td>' for k in ('id','category','activity','duration','status','reason'))+'</tr>' for r in rows)
    body = '<!doctype html><html lang="en"><meta charset="utf-8"><title>SAO Animation Import Report</title><style>body{font:15px system-ui;margin:32px;color:#17212d}table{border-collapse:collapse;width:100%;margin:20px 0}td,th{text-align:left;padding:8px;border-bottom:1px solid #ddd}input{padding:10px;width:50%}.stats{background:#eef3f7;padding:18px}tr[hidden]{display:none}</style><h1>SAO animation import report</h1>'
    body += '<p class="stats">'+esc(summary['total_acquired'])+' acquired · '+esc(summary['converted'])+' converted candidates · '+esc(counts.get('rejected',0))+' rejected · '+esc(summary['in_game_validated'])+' in-game validated</p>'
    body += '<p>Converted candidates have passed numerical checks only. Visual quality, weapon grip, transitions, responsiveness and performance require real Minecraft evidence. Existing working animation assets remain protected. Ubisoft derivatives are excluded from distributable bundles.</p>'
    body += '<h2>Sources</h2><table><tr><th>Library</th><th>License</th><th>Acquired</th><th>Status</th></tr>'+library_rows+'</table>'
    body += '<h2>Outstanding work</h2><ul>'+''.join('<li>'+esc(x)+'</li>' for x in summary['remaining_categories'])+'</ul>'
    body += '<h2>Animation catalog</h2><input id="filter" placeholder="Filter by activity, weapon, source or status"><table id="clips"><thead><tr><th>ID</th><th>Category</th><th>Activity</th><th>Seconds</th><th>Status</th><th>Reason</th></tr></thead><tbody>'+animation_rows+'</tbody></table><script>document.querySelector("#filter").addEventListener("input",e=>{let q=e.target.value.toLowerCase();document.querySelectorAll("#clips tbody tr").forEach(r=>r.hidden=!r.textContent.toLowerCase().includes(q))})</script></html>'
    (destination/'report.html').write_text(body,encoding='utf-8')
    print(json.dumps(summary,indent=2),flush=True)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--cache',type=Path,required=True); p.add_argument('--sources',type=Path,default=HERE/'sources.json')
    sub = p.add_subparsers(dest='command',required=True)
    a = sub.add_parser('acquire'); a.add_argument('--only',nargs='*'); a.add_argument('--git',default='git')
    sub.add_parser('scan')
    s=sub.add_parser('segment');s.add_argument('--only',nargs='*');s.add_argument('--max-per-take',type=int,default=4)
    c = sub.add_parser('convert'); c.add_argument('--ef-jar',type=Path,required=True); c.add_argument('--only',nargs='*'); c.add_argument('--limit',type=int); c.add_argument('--max-seconds',type=float,default=60); c.add_argument('--no-foot-lock',action='store_true'); c.add_argument('--retry',action='store_true')
    for command in ('package','review-pack'):
        b = sub.add_parser(command); b.add_argument('--ids',nargs='+',required=True); b.add_argument('--output',type=Path,required=True); b.add_argument('--personal',action='store_true')
    r = sub.add_parser('record-review'); r.add_argument('review',type=Path)
    r = sub.add_parser('report'); r.add_argument('--output',type=Path,required=True)
    args = p.parse_args(); cache = args.cache.resolve(); sources = read(args.sources)['sources']
    repo = HERE.parents[1].resolve()
    if cache.is_relative_to(repo/'src') or cache==repo:
        p.error('Original datasets must live outside the mod source/resource tree')
    cache.mkdir(parents=True,exist_ok=True)
    if args.command=='acquire':
        result = acquire(sources,cache,args.git,args.only); write(cache/'acquisition.json',result)
        if any(r['status']=='failed' for r in result): sys.exit(1)
    elif args.command=='scan': scan(sources,cache)
    elif args.command=='segment': segment_long_takes(cache,args.only,args.max_per_take)
    elif args.command=='convert': convert_catalog(sources,cache,args.ef_jar,args.only,args.max_seconds,args.limit,not args.no_foot_lock,args.retry)
    elif args.command in ('package','review-pack'): print(bundle(cache,args.ids,args.output,args.command=='review-pack',args.personal))
    elif args.command=='record-review': record_review(cache,args.review)
    elif args.command=='report': report(cache,args.output)

if __name__=='__main__':
    main()
