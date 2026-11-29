package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;

/** Shared versioned cosmetic identity for the existing HD player rig. */
public final class AvatarProfileCodec {
    public static final String HUMAN="sao:human", BEASTKIN="sao:beastkin";
    public record Entry(String raceId,String ancestryId,Ancestry geometry) {}
    // Stable IDs, independent of translated names or enum order. Only shipped geometry is listed.
    private static final List<Entry> ENTRIES=List.of(
        new Entry(HUMAN,"sao:human",Ancestry.HUMAN),
        new Entry(BEASTKIN,"sao:wolfkin",Ancestry.WOLF),
        new Entry(BEASTKIN,"sao:catkin",Ancestry.CAT),
        new Entry(BEASTKIN,"sao:foxkin",Ancestry.FOX),
        new Entry(BEASTKIN,"sao:rabbitkin",Ancestry.RABBIT),
        new Entry(BEASTKIN,"sao:lionkin",Ancestry.LION),
        new Entry(BEASTKIN,"sao:deerkin",Ancestry.DEER),
        new Entry(BEASTKIN,"sao:bearkin",Ancestry.BEAR),
        new Entry(BEASTKIN,"sao:tigerkin",Ancestry.TIGER),
        new Entry(BEASTKIN,"sao:avian",Ancestry.AVIAN));
    private AvatarProfileCodec(){}
    public static List<Entry> entries(){return ENTRIES;}
    public static Entry entry(Ancestry a){return ENTRIES.stream().filter(e->e.geometry()==a).findFirst().orElseThrow();}
    public static List<Entry> ancestries(String raceId){return ENTRIES.stream().filter(e->e.raceId().equals(raceId)).toList();}
    public static AvatarAppearance decode(Properties p){
        String schema=p.getProperty("schema","");
        Ancestry a=switch(schema){
            case "1"->Ancestry.valueOf(p.getProperty("ancestry"));
            case "2"->ENTRIES.stream().filter(e->e.raceId().equals(p.getProperty("raceId"))&&
                e.ancestryId().equals(p.getProperty("ancestryId"))).findFirst()
                .orElseThrow(()->new IllegalArgumentException("Unknown or incompatible race/ancestry")).geometry();
            default->throw new IllegalArgumentException("Unknown cosmetic schema");
        };
        return new AvatarAppearance(Body.valueOf(p.getProperty("body")),Hair.valueOf(p.getProperty("hair")),a,
            Outfit.valueOf(p.getProperty("outfit")),Tone.valueOf(p.getProperty("hairTone")),
            Tone.valueOf(p.getProperty("accessoryTone")),Relief.valueOf(p.getProperty("relief","NORMAL")),StudioStyle.read(p));
    }
    /** Bounded stable representation for NBT and entity synchronization. Studio settings are intentionally local-only. */
    public static final int MAX_WIRE=256;
    public static String toWire(AvatarAppearance a){
        var p=encode(a);
        return String.join(";",p.getProperty("schema"),p.getProperty("raceId"),p.getProperty("ancestryId"),
            p.getProperty("body"),p.getProperty("hair"),p.getProperty("outfit"),p.getProperty("hairTone"),
            p.getProperty("accessoryTone"),p.getProperty("relief"));
    }
    public static AvatarAppearance fromWire(String value){
        if(value==null||value.length()>MAX_WIRE)throw new IllegalArgumentException("Invalid appearance length");
        String[] fields=value.split(";",-1);
        if(fields.length!=9||!"2".equals(fields[0]))throw new IllegalArgumentException("Invalid appearance format");
        var p=new Properties();String[] keys={"schema","raceId","ancestryId","body","hair","outfit","hairTone","accessoryTone","relief"};
        for(int i=0;i<keys.length;i++)p.setProperty(keys[i],fields[i]);
        return decode(p);
    }
    public static AvatarAppearance renderFallback(String value){
        try{return fromWire(value);}catch(IllegalArgumentException ex){return AvatarAppearance.DEFAULT;}
    }
    public static Properties encode(AvatarAppearance a){
        Objects.requireNonNull(a);var p=new Properties();var e=entry(a.ancestry());
        p.setProperty("schema","2");p.setProperty("raceId",e.raceId());p.setProperty("ancestryId",e.ancestryId());
        p.setProperty("body",a.body().name());p.setProperty("hair",a.hair().name());p.setProperty("outfit",a.outfit().name());
        p.setProperty("hairTone",a.hairTone().name());p.setProperty("accessoryTone",a.accessoryTone().name());
        p.setProperty("relief",a.relief().name());a.studio().write(p);return p;
    }
}
