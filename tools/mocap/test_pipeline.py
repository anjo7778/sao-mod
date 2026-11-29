import hashlib, json, tempfile, unittest, zipfile
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation
from acquire import extract
from motion import bvh, Motion
from import_library import bundle, categorize, write, records_for_source, record_review, fingerprint
from retarget import mapping
from types import SimpleNamespace

TEST_ROOT=Path(__file__).resolve().parents[2]/'build'/'mocap-tests'
TEST_ROOT.mkdir(parents=True,exist_ok=True)

def temporary_directory():
    return tempfile.TemporaryDirectory(dir=TEST_ROOT)

BVH = '''HIERARCHY
ROOT Hips
{
 OFFSET 0 90 0
 CHANNELS 6 Xposition Yposition Zposition Zrotation Xrotation Yrotation
 JOINT Head
 {
  OFFSET 0 10 0
  CHANNELS 6 Xposition Yposition Zposition Zrotation Xrotation Yrotation
  End Site { OFFSET 0 1 0 }
 }
}
MOTION
Frames: 2
Frame Time: 0.033333333333
0 90 0 0 0 0 0 10 0 0 0 0
1 90 0 30 20 10 0 10 0 0 0 0
'''

class PipelineChecks(unittest.TestCase):
    def test_bundle_rejects_changed_review_evidence(self):
        with temporary_directory() as folder:
            cache=Path(folder)
            (cache/'clip.json').write_text('{}')
            (cache/'observation.json').write_text('changed after approval')
            sha=hashlib.sha256((cache/'clip.json').read_bytes()).hexdigest()
            record={'id':'source/clip','status':'validated','in_game_validated':True,
                    'converted':'clip.json','converted_sha256':sha,'license':'CC0-1.0',
                    'redistribution':'unrestricted','review':{'id':'source/clip',
                    'converted_sha256':sha,'validation_scope':'player_body_motion_preview'},
                    'evidence':[{'file':str(cache/'observation.json'),'sha256':'0'*64}]}
            write(cache/'catalog.json',{'animations':[record]})
            with self.assertRaisesRegex(ValueError,'changed review evidence'):
                bundle(cache,[record['id']],cache/'public.zip')
            self.assertFalse((cache/'public.zip').exists())

    def test_public_bundle_rejects_unreviewed_license_terms(self):
        with temporary_directory() as folder:
            cache=Path(folder)
            write(cache/'catalog.json',{'sources':[],'animations':[{'id':'source/clip',
                'status':'validated','in_game_validated':True,'converted':'clip.json',
                'license':'Unknown proprietary license','redistribution':'unknown'}]})
            with self.assertRaisesRegex(ValueError,'terms'):
                bundle(cache,['source/clip'],cache/'public.zip')

    def test_action_words_do_not_match_unrelated_substrings(self):
        self.assertNotEqual(categorize('ReadyToTaunt1ToReady')['activity'],'reading')
        self.assertEqual(categorize('QuickRetreat')['activity'],'dodge')
        self.assertEqual(categorize('StandToSkip')['activity'],'jump_land')
        self.assertEqual(categorize('Push_Ups')['activity'],'training')
        self.assertEqual(categorize('Read_Book')['activity'],'reading')
        self.assertEqual(categorize('Eating')['activity'],'cooking_eating')

    def test_duplicate_detection_normalizes_origin_but_preserves_wrist_twist(self):
        names=['Hips','Spine','Chest','Head']+[side+bone for side in ('Left','Right') for bone in ('Shoulder','Arm','ForeArm','Hand','UpLeg','Leg','Foot')]
        count=len(names); parents=[-1]+[0]*(count-1)
        positions=np.zeros((2,count,3));positions[1,0,0]=1
        rotations=np.zeros((2,count,4));rotations[:,:,3]=1
        rest=np.zeros((count,3));rest_rot=rotations[0].copy()
        original=Motion(names,parents,np.array([0.,.1]),positions,rotations,rest,rest_rot)
        shifted=Motion(names,parents,np.array([0.,.1]),positions.copy(),rotations.copy(),rest,rest_rot)
        shifted.position[:,0,0]+=100
        self.assertEqual(fingerprint(original),fingerprint(shifted))
        shifted.rotation[1,names.index('RightHand')]=Rotation.from_euler('y',20,degrees=True).as_quat()
        self.assertNotEqual(fingerprint(original),fingerprint(shifted))

    def test_author_frame_cuts_exclude_setup_and_preserve_native_timing(self):
        with temporary_directory() as folder:
            cache=Path(folder); data=cache/'extracted'/'100style'/'pack';data.mkdir(parents=True)
            clip=BVH.replace('Frames: 2','Frames: 4')+'2 90 0 30 20 10 0 10 0 0 0 0\n3 90 0 30 20 10 0 10 0 0 0 0\n'
            (data/'Neutral_ID.bvh').write_text(clip)
            (data/'Frame_Cuts.csv').write_text('STYLE_NAME,ID_START,ID_STOP\nNeutral,1,3\n')
            source={'id':'100style','folder':'unused','profile':'100style','method':'http',
                    'license':'CC-BY-4.0','credit':'Ian Mason','url':'https://www.ianxmason.com/100style/','redistribution':'attribution'}
            row=list(records_for_source(source,cache))[0]
            self.assertEqual(row['source_frames'],[1,3]);self.assertEqual(row['frames'],2)
            self.assertEqual(row['source_total_frames'],4)
            self.assertAlmostEqual(row['duration'],1/30,places=10)

    def test_review_requires_actual_runtime_observation(self):
        with temporary_directory() as folder:
            cache=Path(folder); candidate=cache/'candidate.json';candidate.write_text('{}')
            from acquire import digest
            sha=digest(candidate)
            write(cache/'catalog.json',{'animations':[{'id':'source/idle','status':'converted_candidate',
                'converted':'candidate.json','converted_sha256':sha}]})
            review={'id':'source/idle','converted_sha256':sha,'validation_scope':'player_body_motion_preview',
                    'runtime_evidence':'missing-runtime.json','resource_pack':'missing-pack.zip','tests':{}}
            write(cache/'review.json',review)
            with self.assertRaises(ValueError): record_review(cache,cache/'review.json')

    def test_100style_spine_and_collar_mapping_do_not_collapse(self):
        names=['Hips','Chest','Chest2','Chest3','Chest4','Neck','Head']
        names += [side+bone for side in ('Left','Right') for bone in ('Collar','Shoulder','Elbow','Wrist','Hip','Knee','Ankle','Toe')]
        mapped=mapping(SimpleNamespace(names=names))
        self.assertNotEqual(mapped['Torso'],mapped['Chest'])
        self.assertNotEqual(mapped['Shoulder_R'],mapped['Arm_R'])
        self.assertEqual(names[mapped['Chest']],'Chest4')
    def test_declared_intrinsic_rotation_order_and_absolute_channels(self):
        with temporary_directory() as folder:
            path=Path(folder)/'clip.bvh'; path.write_text(BVH)
            motion=bvh(path); world=motion.world()
            np.testing.assert_allclose(motion.position[0,1],[0,10,0])
            np.testing.assert_allclose(world[0,1,:3,3],[0,100,0])
            expected=Rotation.from_euler('ZXY',[30,20,10],degrees=True).as_matrix()
            np.testing.assert_allclose(world[1,0,:3,:3],expected,atol=1e-12)
            self.assertAlmostEqual(motion.times[-1],1/30,places=10)

    def test_truncated_and_nonfinite_bvh_rejected(self):
        with temporary_directory() as folder:
            path=Path(folder)/'clip.bvh'
            for text in (BVH.replace('Frames: 2','Frames: 3'),BVH.replace('1 90 0','nan 90 0')):
                path.write_text(text)
                with self.assertRaises(ValueError): bvh(path)

    def test_pointer_is_not_data(self):
        with temporary_directory() as folder:
            path=Path(folder)/'clip.bvh'; path.write_text('version https://git-lfs.github.com/spec/v1\noid sha256:abc\nsize 1234\n')
            with self.assertRaises(ValueError): bvh(path)

    def test_zip_traversal_and_case_aliases_are_rejected(self):
        with temporary_directory() as folder:
            root=Path(folder); path=root/'source.zip'
            for names in (['../escaped.bvh'],['Clip.bvh','clip.bvh']):
                with zipfile.ZipFile(path,'w') as z:
                    for name in names: z.writestr(name,BVH)
                with self.assertRaises(ValueError): extract(path,root/'raw')
                self.assertFalse((root/'escaped.bvh').exists())

    def test_no_unvalidated_or_nd_asset_can_enter_distribution(self):
        with temporary_directory() as folder:
            cache=Path(folder)
            record={'id':'lafan1/fight','status':'converted_candidate','converted':'candidate.json',
                    'in_game_validated':False,'redistribution':'no-adapted-material'}
            write(cache/'catalog.json',{'animations':[record]})
            with self.assertRaises(ValueError): bundle(cache,[record['id']],cache/'out.zip')
            record.update(status='validated',in_game_validated=True)
            write(cache/'catalog.json',{'animations':[record]})
            with self.assertRaises(ValueError): bundle(cache,[record['id']],cache/'out.zip',personal=True)
            self.assertFalse((cache/'out.zip').exists())

    def test_taxonomy_keeps_crafting_and_combat_separate(self):
        self.assertEqual(categorize('Hammering')['activity'],'crafting')
        self.assertEqual(categorize('Sword_Heavy_Combo')['activity'],'sword')
        self.assertEqual(categorize('Fishing_Cast')['activity'],'fishing')
        self.assertEqual(categorize('dataset-1_bow_normal_001')['activity'],'conversation_gesture')
        self.assertEqual(categorize('Ranged_Bow_Aiming')['activity'],'bow')

if __name__=='__main__': unittest.main()
