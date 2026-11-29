package dev.anjo7778.sao.compat;

import com.google.gson.JsonParser;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Optional build-time CC0 catalog. No user-selected arbitrary asset paths.
 * A missing bundle retains the old backend. A partial bundle fails loudly. */
public final class ImportedSwordPlan {
    private static final String CATALOG="/assets/sao/preview/ual2/combat_catalog.json";
    public record Clip(String path,String source,float pre,float contact,float recovery,float duration,
                       double minForward,double maxForward,double impactForward){
        public Clip{
            if(path==null||!path.startsWith("sao:biped/combat/ual2/")||source==null
                ||!Float.isFinite(pre)||!Float.isFinite(contact)||!Float.isFinite(recovery)||!Float.isFinite(duration)
                ||pre<=0||pre>=contact||contact>=recovery||recovery>=duration||duration>3
                ||!Double.isFinite(minForward)||!Double.isFinite(maxForward)||!Double.isFinite(impactForward)
                ||minForward>0||maxForward<0||minForward<-.8||maxForward>5||impactForward<0||impactForward>maxForward+.00001)
                throw new IllegalArgumentException("Invalid imported strike descriptor "+path);
        }
    }
    private static final Map<Skill,List<Clip>> CLIPS=load();
    private ImportedSwordPlan(){}
    public static boolean available(){return !CLIPS.isEmpty();}
    public static Clip get(Skill skill,int strike){
        var list=CLIPS.get(skill);return list==null||strike<0||strike>=list.size()?null:list.get(strike);
    }
    private static Map<Skill,List<Clip>> load(){
        var stream=ImportedSwordPlan.class.getResourceAsStream(CATALOG);
        if(stream==null)return Map.of();
        try(var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            var root=JsonParser.parseReader(reader).getAsJsonObject();
            if(root.get("schema").getAsInt()!=1)throw new IllegalArgumentException("Unsupported imported combat schema");
            var map=new EnumMap<Skill,List<Clip>>(Skill.class);
            int count=0;
            for(var item:root.getAsJsonArray("entries")){
                var e=item.getAsJsonObject();var skill=Skill.valueOf(e.get("skill").getAsString());
                int strike=e.get("strike").getAsInt();
                var list=map.computeIfAbsent(skill,k->new ArrayList<>());
                if(strike!=list.size()||strike>=skill.move.hits)throw new IllegalArgumentException("Out of order imported strike");
                String stem=skill.name().toLowerCase(java.util.Locale.ROOT)+(strike==0?"":"_strike_"+(strike+1));
                String path="sao:biped/combat/ual2/"+stem;
                if(!path.equals(e.get("path").getAsString())
                    ||ImportedSwordPlan.class.getResource("/assets/sao/animmodels/animations/biped/combat/ual2/"+stem+".json")==null)
                    throw new IllegalArgumentException("Missing imported strike resource "+path);
                list.add(new Clip(path,e.get("source").getAsString(),
                    e.get("pre").getAsFloat(),e.get("contact").getAsFloat(),e.get("recovery").getAsFloat(),e.get("duration").getAsFloat(),
                    e.get("minForward").getAsDouble(),e.get("maxForward").getAsDouble(),e.get("impactForward").getAsDouble()));
                count++;
            }
            for(var skill:Skill.values())if(!map.containsKey(skill)||map.get(skill).size()!=skill.move.hits)
                throw new IllegalArgumentException("Incomplete imported technique "+skill);
            if(count!=34)throw new IllegalArgumentException("Wrong imported strike count");
            map.replaceAll((k,v)->List.copyOf(v));return Map.copyOf(map);
        }catch(Exception e){throw new IllegalStateException("Invalid imported combat bundle",e);}
    }
}
