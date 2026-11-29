package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;

public final class AvatarProfileChecks {
    private static void require(boolean ok){if(!ok)throw new AssertionError("Avatar profile check failed");}
    private static void rejects(Properties p){try{AvatarProfileCodec.decode(p);}catch(IllegalArgumentException expected){return;}throw new AssertionError("Invalid profile accepted");}
    public static void main(String[] args){
        var ids=new HashSet<String>();var geometries=EnumSet.noneOf(Ancestry.class);
        for(var e:AvatarProfileCodec.entries()){
            require(ids.add(e.ancestryId()));require(geometries.add(e.geometry()));
            require(AvatarProfileCodec.ancestries(e.raceId()).contains(e));
        }
        require(geometries.equals(EnumSet.allOf(Ancestry.class)));
        int count=0;
        for(var a:Ancestry.values())for(var b:Body.values())for(var h:Hair.values())for(var o:Outfit.values())for(var r:Relief.values()){
            var original=new AvatarAppearance(b,h,a,o,Tone.SILVER,Tone.TEAL,r);
            var p=AvatarProfileCodec.encode(original);require(original.equals(AvatarProfileCodec.decode(p)));
            require(original.equals(AvatarProfileCodec.fromWire(AvatarProfileCodec.toWire(original))));
            p.setProperty("schema","1");p.setProperty("ancestry",a.name());p.remove("raceId");p.remove("ancestryId");
            require(original.equals(AvatarProfileCodec.decode(p)));count++;
        }
        var p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("raceId",AvatarProfileCodec.BEASTKIN);rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("ancestryId","test:missing");rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("schema","999");rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("schema","1");p.setProperty("ancestry","HUMAN");p.remove("relief");
        require(AvatarAppearance.DEFAULT.equals(AvatarProfileCodec.decode(p)));
        var style=new StudioStyle(StudioStyle.DEFAULT_SHAPE.toggle(),
            new StudioStyle.Eyes(true,StudioStyle.EyeLayer.BOTH,new StudioStyle.Box(.12f,.4f,.22f,.19f),new StudioStyle.Box(.60f,.4f,.22f,.19f),new StudioStyle.Sample(.2f,.8f),null),
            new StudioStyle.Grade(true,1.1f,1.2f,.1f),new StudioStyle.Motion(true,1.2f,.9f,.5f,0x223344,0x445566,0x778899,17));
        var studio=AvatarAppearance.DEFAULT.withStudio(style).withRelief(Relief.CONNECTED);
        require(AvatarProfileCodec.decode(AvatarProfileCodec.encode(studio)).equals(studio));
        require(studio.withHair(Hair.LONG).studio().equals(style));
        require(AvatarProfileCodec.fromWire(AvatarProfileCodec.toWire(studio)).studio().equals(StudioStyle.DEFAULT));
        var malformed=AvatarProfileCodec.encode(studio);malformed.setProperty("studioShape","true,NaN,1,7.8,0,1,1,0");rejects(malformed);
        // HD eye detector: two multicolored eyes, a dark hair band, blank face.
        int n=64;int[] eyeArt=new int[n*n];Arrays.fill(eyeArt,0xffb7c9e9);
        for(int y=0;y<20;y++)for(int x=0;x<n;x++)eyeArt[y*n+x]=0xff161616;
        for(int side:new int[]{12,40})for(int y=31;y<43;y++)for(int x=side;x<side+13;x++)
            eyeArt[y*n+x]=x<side+3?0xfff8f8f8:x<side+9?0xffb31a20:0xff111111;
        var detected=StudioEyeArt.detect(eyeArt,n,128);require(detected!=null);
        require(detected[0].cx()<.5f&&detected[1].cx()>.5f&&detected[0].cy()>.45f);
        int[] blank=new int[n*n];Arrays.fill(blank,0xffb7c9e9);require(StudioEyeArt.detect(blank,n,128)==null);
        int eye=0xff111111,tone=0xffb7c9e9;
        var box=detected[0];require(StudioEyeArt.lid(eye,tone,box,box.cx(),box.cy(),0,n)==eye);
        require(StudioEyeArt.lid(eye,tone,box,box.cx(),box.y()+box.h()*.3f,1,n)!=eye);
        require(StudioEyeArt.lid(0,tone,box,box.cx(),box.cy(),1,n)==0);
        require(StudioEyeArt.a(StudioEyeArt.grade(0x80b7c9e9,style.grade()))==128);
        var shape=style.shape();
        var chest=StudioShape.point(shape,StudioShape.Kind.TORSO,1.6f,12-shape.height(),-2);
        require(chest.z()< -2.5f);
        require(StudioShape.point(shape,StudioShape.Kind.TORSO,4,0,2).equals(new StudioShape.Point(4,0,2)));
        require(StudioShape.point(shape,StudioShape.Kind.TORSO,4,12,2).equals(new StudioShape.Point(4,12,2)));
        require(StudioShape.epicChest(shape,false,(24+1.6f)/64,(20+12-shape.height())/64)>.5f);
        var v=new LimbMesh.Vertex(1.6f,12-shape.height(),-2,.34f,.38f,0,0,-1);
        var deformed=StudioShape.deform(v,shape,StudioShape.Kind.TORSO);
        require(deformed.u()==v.u()&&deformed.v()==v.v()&&Float.isFinite(deformed.nz()));
        require(Math.abs(deformed.nx()*deformed.nx()+deformed.ny()*deformed.ny()+deformed.nz()*deformed.nz()-1)<.001f);
        var grid=SkinReliefMesh.torsoGrid(false);require(grid.size()==384&&grid.getFirst().u0()==20/64f&&grid.getLast().v1()==32/64f);
        var spring=new StudioMotion();var f=spring.update(1,1,1,1);
        require(f.side()>0&&f.back()>0);
        require(f.equals(spring.update(1,-1,0,1)));
        for(int i=2;i<100;i++){var next=spring.update(i,0,0,1);require(Math.abs(next.side())<=1&&next.back()>=0&&next.back()<=1);}
        require(Math.abs(spring.update(100,0,0,1).side())<.001f);
        require(spring.update(500,0,0,1).equals(new StudioMotion.Frame(0,0)));
        var frame=new StudioSurface.Frame(0,1.5f,0,0,StudioShape.Kind.TORSO);
        var delta=frame.delta(shape,1.6f/16,1.5f-(12-shape.height())/16,-2f/16);
        require(delta.z()<-.5f/16);
        require(frame.delta(shape,0,1.5f,-.125f).equals(new StudioShape.Point(0,0,0)));
        for(int subdivision=1;subdivision<=8;subdivision++){
            var triangles=StudioSurface.grid(subdivision);require(triangles.size()==subdivision*subdivision);
            float sum=0;
            for(var tri:triangles){
                for(var q:List.of(tri.a(),tri.b(),tri.c()))require(q.a()>=0&&q.b()>=0&&q.c()>=0&&Math.abs(q.a()+q.b()+q.c()-1)<1e-5f);
                float area=(tri.b().b()-tri.a().b())*(tri.c().c()-tri.a().c())-(tri.b().c()-tri.a().c())*(tri.c().b()-tri.a().b());
                require(area>0);sum+=area;
            }
            require(Math.abs(sum-1)<1e-5f);
        }
        var fitted=style.withArmorFit(true);
        require(StudioStyle.read(new java.util.Properties()).equals(StudioStyle.DEFAULT));
        var armorProps=new java.util.Properties();fitted.write(armorProps);
        require(StudioStyle.read(armorProps).equals(fitted)&&fitted.withEyes(style.eyes()).armorFit());
        armorProps.remove("studioArmorFit");require(!StudioStyle.read(armorProps).armorFit());
        // Two disconnected leg shells overlap across the centerline;
        // their inner faces must still follow their own leg's frame.
        float[] bootPositions={-.007f,-.05f,-.14f,.28f,-.05f,.14f,.28f,.80f,-.14f,.007f,-.05f,-.14f,-.28f,-.05f,.14f,-.28f,.80f,-.14f};
        var bootRegions=StudioArmorTopology.classify(bootPositions,new int[]{0,1,2,3,4,5},true);
        require(bootRegions.equals(List.of(StudioArmorTopology.Region.RIGHT_LEG,StudioArmorTopology.Region.LEFT_LEG)));
        float[] leggings=java.util.Arrays.copyOf(bootPositions,27);
        float[] torso={-.26f,.73f,-.13f,.26f,.73f,.13f,0,1.53f,-.13f};
        System.arraycopy(torso,0,leggings,18,9);
        require(StudioArmorTopology.classify(leggings,new int[]{0,1,2,3,4,5,6,7,8},false).getLast()==StudioArmorTopology.Region.TORSO);
        boolean topologyRejected=false;try{StudioArmorTopology.classify(bootPositions,new int[]{0,1,2,2,3,4,3,4,5},true);}catch(IllegalArgumentException e){topologyRejected=true;}
        require(topologyRejected);
        var surface=new StudioMaterial.Settings(true,1,.5f,-.1f,.7f);
        var surfaceStyle=style.withSurface(surface);var surfaceProps=new Properties();surfaceStyle.write(surfaceProps);
        require(StudioStyle.read(surfaceProps).equals(surfaceStyle));
        var rect=StudioMaterial.faceAt(false,22/64f,25/64f);require(rect!=null&&!rect.face());
        require(StudioMaterial.faceAt(true,12/64f,12/64f).face());
        int[] source=new int[64*64],normal=new int[64*64];Arrays.fill(source,0xff707070);Arrays.fill(normal,0xffff8080);
        var map=new StudioMaterial.Maps(new StudioMaterial.Atlas(64,source),new StudioMaterial.Atlas(64,normal),null);
        require(map.at(surface,rect,22/64f,25/64f).flat());
        Arrays.fill(normal,0xffeb80b8);map=new StudioMaterial.Maps(new StudioMaterial.Atlas(64,source),new StudioMaterial.Atlas(64,normal),null);
        var norm=map.at(surface,rect,22/64f,25/64f);require(norm.x()>.2f&&norm.z()>.5f&&!norm.flat());
        require(map.at(surface.toggle(),rect,22/64f,25/64f).flat());
        // Studio XYZ normal and roughness/metal/micro map conversion to
        // real LabPBR 1.3 channel assignments, without invented AO/height.
        int[] material=new int[64*64];Arrays.fill(material,0xff80ff40);
        var labMaps=new StudioMaterial.Maps(new StudioMaterial.Atlas(64,source),new StudioMaterial.Atlas(64,normal),new StudioMaterial.Atlas(64,material));
        var labSettings=new StudioMaterial.Settings(true,1,.5f,0,1);
        var lab=StudioMaterial.labPbr(labMaps,labSettings,false,true);
        int ln=lab.normal(22,25),ls=lab.specular(22,25);
        require((ln&255)>128&&(ln>>>16&255)==255&&(ln>>>24)==255);
        require((ls>>>8&255)==255&&(ls&255)>=126&&(ls&255)<=128&&(ls>>>24)==255);
        require(lab.normal(12,12)==0xffff8080&&lab.specular(12,12)==0xff000a00);
        require(lab.normal(63,0)==0xffff8080&&lab.rgbaBytes()==32768);
        var disabledLab=StudioMaterial.labPbr(labMaps,labSettings.toggle(),false,false);
        require(disabledLab.normal(22,25)==0xffff8080&&disabledLab.specular(22,25)==0xff000a00);
        var posed=StudioDrape.hair(new StudioShape.Point(4,-7.6f,2),1.4f,1.2f,new StudioMotion.Frame(1,1));
        require(Math.abs(posed.y()+7.6f)<.00001f&&Math.abs(posed.z()-2)<.00001f);
        var hairRest=new StudioShape.Point(-4,0,4);var hairStill=new StudioMotion.Frame(0,0);
        require(StudioDrape.hair(hairRest,1,.6f,hairStill).x()>hairRest.x());
        require(StudioDrape.hair(hairRest,1,1.4f,hairStill).x()<hairRest.x());
        var inside=new StudioShape.Point(0,5,1);
        var outside=StudioDrape.clearTorso(inside,new StudioShape.Point(0,5,4),shape,.35f,true);
        require(outside.z()>=2.34f);
        require(StudioDrape.clearTorso(new StudioShape.Point(0,-6,0),inside,shape,.35f,true).equals(new StudioShape.Point(0,-6,0)));
        var advancedMotion=new StudioStyle.Motion(true,1.2f,.9f,.5f,-1,0x445566,0x778899,17,false,true);
        var motionProps=new Properties();style.withMotion(advancedMotion).write(motionProps);
        require(StudioStyle.read(motionProps).motion().equals(advancedMotion));
        require(!advancedMotion.withPaletteHair().sampleHair()&&!advancedMotion.toggle().hairPhysics());
        var crown=new int[64*64];for(int y=0;y<8;y++)for(int x=8;x<16;x++)crown[y*64+x]=0xff2458a8;
        require(new StudioMaterial.Atlas(64,crown).hairColor()==0xa85824);
        var blinkActor=new UUID(18,210);int period=StudioBlinkClock.period(blinkActor),opened=0,halfTicks=0,closedTicks=0;
        for(int tick=-period;tick<0;tick++)switch(StudioBlinkClock.phase(blinkActor,tick)){
            case OPEN->opened++;case HALF->halfTicks++;case CLOSED->closedTicks++;
        }
        require(opened==period-3&&halfTicks==2&&closedTicks==1);
        require(StudioBlinkClock.phase(blinkActor,Integer.MIN_VALUE)!=null&&StudioBlinkClock.phase(blinkActor,Integer.MAX_VALUE)!=null);
        var speaker=new UUID(0,1);var listener=new UUID(0,2);long speechStart=0x00fffffeL;
        int firstTurn=NpcSpeechClock.conversationTurn(speechStart,speaker,listener),secondTurn=NpcSpeechClock.conversationTurn(speechStart,listener,speaker);
        require(NpcSpeechClock.age(firstTurn,speechStart)==0&&NpcSpeechClock.age(secondTurn,speechStart)==-1);
        require(NpcSpeechClock.age(firstTurn,speechStart+32)==-1&&NpcSpeechClock.age(secondTurn,speechStart+32)==0);
        int greeting=NpcSpeechClock.greeting(speechStart,160);require(!NpcSpeechClock.conversation(greeting)&&NpcSpeechClock.age(greeting,speechStart+79)==79);
        require(NpcSpeechClock.age(greeting,speechStart+80)==-1&&!NpcSpeechClock.mouthOpen(greeting,speechStart+80,speaker));
        int mouthFrames=0;for(int tick=0;tick<80;tick++)if(NpcSpeechClock.mouthOpen(greeting,speechStart+tick,speaker))mouthFrames++;
        require(mouthFrames>10&&mouthFrames<60);
        var art=AvatarAppearance.DEFAULT.withHair(Hair.LONG).withOutfit(Outfit.COAT).withStudio(style).artwork();
        require(art.hair()==Hair.SKIN&&art.outfit()==Outfit.SKIN&&art.relief()==Relief.ARTWORK&&art.studio().motion().accessories()==0);
        require(art.studio().shape().equals(style.shape())&&art.studio().eyes().equals(style.eyes()));
        require(AvatarProfileCodec.decode(AvatarProfileCodec.encode(art)).equals(art));
        require(Relief.ARTWORK.connected()&&SkinReliefMesh.reliefDepth(SkinReliefMesh.Part.HAT,Relief.ARTWORK)<.1f);
        require(SkinReliefMesh.reliefOffset(SkinReliefMesh.Part.JACKET,true,0,.16f)<-.25f);
        var crownShape=StudioStyle.DEFAULT_SHAPE.toggle();
        require(StudioShape.point(crownShape,StudioShape.Kind.CROWN,0,-2,-4).equals(new StudioShape.Point(0,-2,-4)));
        var upperCorner=StudioShape.point(crownShape,StudioShape.Kind.CROWN,4,-8,4);
        require(upperCorner.x()<4&&upperCorner.z()<4&&upperCorner.y()>-8);
        require(StudioShape.point(crownShape,StudioShape.Kind.CROWN,4,0,4).equals(new StudioShape.Point(4,0,4)));
        var closeHat=StudioShape.point(crownShape,StudioShape.Kind.CROWN_HAT,0,-4,-4.5f);
        require(Math.abs(closeHat.z()+4.2f)<.0001f);
        require(SkinReliefMesh.reliefOffset(SkinReliefMesh.Part.HAT,Relief.ARTWORK,0)<-.20f);
        require(Math.abs(SkinReliefMesh.reliefOffset(SkinReliefMesh.Part.HAT,Relief.ARTWORK,1)-.08f)<.0001f);
        var identity=new CharacterIdentity("  Aincrad Hero  ",CharacterIdentity.Starter.SWORD);
        require(identity.name().equals("Aincrad Hero"));
        for(var starter:CharacterIdentity.Starter.values())require(CharacterIdentity.Starter.byId(starter.id)==starter);
        for(String bad:List.of("","  ","ab","<hero>","hero\nname","a".repeat(25),"---")){
            boolean rejected=false;try{new CharacterIdentity(bad,CharacterIdentity.Starter.AXE);}catch(IllegalArgumentException expected){rejected=true;}
            require(rejected);
        }
        var outfits=EnumSet.noneOf(Outfit.class);
        for(int i=0;i<4096;i++){
            var id=new UUID(37,i);var a=NpcAvatarDefaults.v1(id);
            require(a.equals(NpcAvatarDefaults.v1(id))&&a.ancestry()==Ancestry.HUMAN);
            require(NpcAvatarDefaults.skinSlot(id)>=0&&NpcAvatarDefaults.skinSlot(id)<NpcAvatarDefaults.SKIN_POOL_SIZE);
            require(a.equals(AvatarProfileCodec.fromWire(AvatarProfileCodec.toWire(a))));outfits.add(a.outfit());
        }
        require(outfits.equals(EnumSet.allOf(Outfit.class)));
        require(AvatarProfileCodec.renderFallback("2;sao:future;sao:missing;STANDARD;SKIN;SKIN;GOLD;GOLD;NORMAL").equals(AvatarAppearance.DEFAULT));
        require(AvatarProfileCodec.renderFallback("x".repeat(257)).equals(AvatarAppearance.DEFAULT));
        System.out.println("PASS: "+count+" avatar combinations, 4096 deterministic NPC defaults, legacy migration, wire compatibility and rejection");
    }
}
