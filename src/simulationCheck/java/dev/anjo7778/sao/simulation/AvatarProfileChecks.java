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
