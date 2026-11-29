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
        var slots=new TreeSet<Integer>(List.of(0,19,2047));
        var random=new Random(97);
        var covered=new HashSet<Integer>();
        var distribution=new HashMap<Integer,Integer>();
        var small=new TreeSet<Integer>(List.of(0,1,2,3,4,5,6,7));
        var smallDistribution=new int[small.size()];
        for(int i=0;i<20000;i++){
            var id=new UUID(random.nextLong(),random.nextLong());
            int slot=NpcAvatarDefaults.sharedSkinSlot(id);
            require(slot>=0&&slot<2048);covered.add(slot);
            int chosen=NpcAvatarDefaults.availableSharedSlot(id,slots);
            require(slots.contains(chosen));
            require(chosen==NpcAvatarDefaults.availableSharedSlot(id,new TreeSet<>(slots)));
            distribution.merge(chosen,1,Integer::sum);
            smallDistribution[NpcAvatarDefaults.availableSharedSlot(id,small)]++;
            require(NpcAvatarDefaults.availableSharedSlot(id,new TreeSet<Integer>())==null);
        }
        require(covered.size()>2000);
        // Sparse and short libraries must use every installed skin with comparable frequency.
        require(distribution.size()==3);
        for(int frequency:distribution.values())require(frequency>6000&&frequency<7300);
        for(int frequency:smallDistribution)require(frequency>2200&&frequency<2800);
        var sequential=new int[8];
        for(int i=0;i<20000;i++)sequential[NpcAvatarDefaults.sharedSkinIndex(new UUID(37,i),8)]++;
        for(int frequency:sequential)require(frequency>2200&&frequency<2800);
        require(outfits.equals(EnumSet.allOf(Outfit.class)));
        require(AvatarProfileCodec.renderFallback("2;sao:future;sao:missing;STANDARD;SKIN;SKIN;GOLD;GOLD;NORMAL").equals(AvatarAppearance.DEFAULT));
        require(AvatarProfileCodec.renderFallback("x".repeat(257)).equals(AvatarAppearance.DEFAULT));
        System.out.println("PASS: "+count+" avatar combinations, 4096 deterministic NPC defaults, legacy migration, wire compatibility and rejection");
    }
}
