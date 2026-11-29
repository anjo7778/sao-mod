"""Explicit classic legacy / modern slim UV conversion. No rig guessing."""
from PIL import Image, ImageOps


def modern_classic(image):
    if image.size != (64, 32):
        raise ValueError("Bundled sources must be legacy classic 64x32")
    image = image.convert("RGBA")
    result = Image.new("RGBA", (64, 64))
    result.paste(image, (0, 0))
    # Mirror individual faces, including swapping inner/outer limb sides.
    copies = [(4,16,16,32,4,4),(8,16,16,32,4,4),(0,20,24,32,4,12),
              (4,20,16,32,4,12),(8,20,8,32,4,12),(12,20,16,32,4,12),
              (44,16,-8,32,4,4),(48,16,-8,32,4,4),(40,20,0,32,4,12),
              (44,20,-8,32,4,12),(48,20,-16,32,4,12),(52,20,-8,32,4,12)]
    for x,y,dx,dy,w,h in copies:
        result.paste(ImageOps.mirror(image.crop((x,y,x+w,y+h))), (x+dx,y+dy))
    if image.getchannel("A").crop((32,0,64,32)).getextrema()[0] >= 128:
        result.paste((0,0,0,0), (32,0,64,32))
    for box in [(0,0,32,16),(0,16,64,32),(16,48,48,64)]:
        region = result.crop(box)
        region.putalpha(255)
        result.paste(region, box[:2])
    return result


def slim_arms(image):
    if image.size != (64,64):
        raise ValueError("Slim adaptation requires modern 64x64 classic UVs")
    result = image.copy()
    for u,v in [(40,16),(32,48),(40,32),(48,48)]:
        result.paste((0,0,0,0), (u,v,u+16,v+16))
        faces = [((u+4,v,u+8,v+4),(u+4,v),(3,4)),
                 ((u+8,v,u+12,v+4),(u+7,v),(3,4)),
                 ((u,v+4,u+4,v+16),(u,v+4),(4,12)),
                 ((u+4,v+4,u+8,v+16),(u+4,v+4),(3,12)),
                 ((u+8,v+4,u+12,v+16),(u+7,v+4),(4,12)),
                 ((u+12,v+4,u+16,v+16),(u+11,v+4),(3,12))]
        for box,destination,size in faces:
            result.paste(image.crop(box).resize(size,Image.Resampling.NEAREST), destination)
    return result
