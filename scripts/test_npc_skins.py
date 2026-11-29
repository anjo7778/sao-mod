import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from PIL import Image
from npc_skin_uv import modern_classic, slim_arms

SCRIPTS = Path(__file__).resolve().parent


class NpcSkinPipelineTests(unittest.TestCase):
    def test_legacy_left_limbs_and_hat(self):
        image = Image.new("RGBA", (64,32), (40,50,60,255))
        image.putpixel((47,20),(255,0,0,255))
        image.putpixel((7,20),(0,255,0,255))
        result = modern_classic(image)
        self.assertEqual(result.size,(64,64))
        self.assertEqual(result.getpixel((36,52)),(255,0,0,255))
        self.assertEqual(result.getpixel((20,52)),(0,255,0,255))
        self.assertEqual(result.getpixel((40,8))[3],0)
        self.assertEqual(result.getpixel((20,20)),image.getpixel((20,20)))

    def test_explicit_slim_mapping_keeps_body(self):
        image = Image.new("RGBA",(64,64),(10,20,30,255))
        image.putpixel((47,20),(230,20,50,255))
        result = slim_arms(image)
        self.assertEqual(result.getpixel((46,20)),(230,20,50,255))
        self.assertEqual(result.getpixel((54,20))[3],0)
        self.assertEqual(result.crop((16,16,40,32)).tobytes(),image.crop((16,16,40,32)).tobytes())
        with self.assertRaises(ValueError): modern_classic(image)

    def test_import_preserves_ids_deduplicates_and_carries_credits(self):
        temporary_root=(SCRIPTS.parent/"build/npc-skin-tests").resolve()
        assert temporary_root.is_relative_to((SCRIPTS.parent/"build").resolve())
        temporary_root.mkdir(parents=True,exist_ok=True)
        with tempfile.TemporaryDirectory(dir=temporary_root) as directory:
            root=Path(directory);source=root/"source";folder=source/"classic";folder.mkdir(parents=True)
            image=Image.new("RGBA",(64,64),(40,80,90,255));image.save(folder/"mosaicary-abcdefghijkl.png")
            image.save(folder/"duplicate.png")
            (folder/"broken.png").write_bytes(b"not a png")
            (source/"mosaicary-credits.json").write_text(json.dumps([dict(id="abcdefghijkl",name="Sample",author="Artist",license="cc0",source="https://example.org/skin")]))
            pack=root/"pack"
            args=[sys.executable,str(SCRIPTS/"import_npc_skins.py"),str(source),str(pack)]
            # Sort the attributed provider file first, then present the duplicate.
            (folder/"duplicate.png").rename(folder/"z-duplicate.png")
            subprocess.run(args,check=True,capture_output=True)
            index=json.loads((pack/"skin-import-index.json").read_text())
            self.assertEqual(len(index),1);self.assertEqual(index[0]["attribution"]["author"],"Artist")
            self.assertIn("https://example.org/skin",(pack/"NPC_SKIN_CREDITS.txt").read_text())
            first=pack/"assets/sao/textures/npc/shared/0000.png";before=first.read_bytes()
            image.putpixel((0,0),(255,0,0,255));image.save(folder/"new.png")
            subprocess.run(args,check=True,capture_output=True)
            self.assertEqual(first.read_bytes(),before)
            index=json.loads((pack/"skin-import-index.json").read_text())
            self.assertEqual([x["slot"] for x in index],[0,1])
            self.assertTrue(index[1]["license_review_required"])


if __name__=="__main__":unittest.main()
