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
            p.setProperty("schema","1");p.setProperty("ancestry",a.name());p.remove("raceId");p.remove("ancestryId");
            require(original.equals(AvatarProfileCodec.decode(p)));count++;
        }
        var p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("raceId",AvatarProfileCodec.BEASTKIN);rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("ancestryId","test:missing");rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("schema","999");rejects(p);
        p=AvatarProfileCodec.encode(AvatarAppearance.DEFAULT);p.setProperty("schema","1");p.setProperty("ancestry","HUMAN");p.remove("relief");
        require(AvatarAppearance.DEFAULT.equals(AvatarProfileCodec.decode(p)));
        System.out.println("PASS: "+count+" avatar combinations, legacy migration, race compatibility and rejection");
    }
}
