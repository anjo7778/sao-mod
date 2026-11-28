package dev.anjo7778.sao.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.anjo7778.sao.simulation.FloorContentCatalog;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/** Data packs declare contiguous extra floor ranges. Startup applies them;
 * /reload intentionally cannot change availability during an encounter. */
public final class FloorContentLoader {
    public static final String DIRECTORY="sao/floor_ranges";
    private FloorContentLoader(){}
    public static FloorContentCatalog read(ResourceManager resources){
        var all=resources.listResourceStacks(DIRECTORY,id->id.getPath().endsWith(".json"));
        if(all.size()>=FloorContentCatalog.MAX_RANGES)throw new IllegalArgumentException("Too many floor expansion manifests");
        var ranges=new ArrayList<FloorContentCatalog.Range>();
        ranges.add(FloorContentCatalog.BASE);
        for(var entry:all.entrySet()){
            var path=entry.getKey();
            var stack=entry.getValue();
            if(stack.size()!=1)throw new IllegalArgumentException("Duplicate floor expansion manifest "+path);
            String id=path.getNamespace()+":"+path.getPath().substring(DIRECTORY.length()+1,path.getPath().length()-5);
            try(var reader=stack.getFirst().openAsReader()){
                ranges.add(parse(id,reader));
            }catch(Exception ex){throw new IllegalArgumentException("Invalid floor expansion manifest "+path,ex);}
        }
        return new FloorContentCatalog(ranges);
    }
    public static FloorContentCatalog.Range parse(String id,Reader reader){
        var json=JsonParser.parseReader(reader).getAsJsonObject();
        if(!json.keySet().equals(Set.of("schema","first","last"))||integer(json,"schema")!=1)
            throw new IllegalArgumentException("Unknown floor manifest fields or schema");
        return new FloorContentCatalog.Range(id,integer(json,"first"),integer(json,"last"));
    }
    private static long integer(JsonObject json,String field){
        var value=json.get(field);
        if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected integer "+field);
        try{return value.getAsBigDecimal().longValueExact();}
        catch(ArithmeticException ex){throw new IllegalArgumentException("Expected exact integer "+field,ex);}
    }
    public static void start(ServerStartingEvent event){
        var server=event.getServer();
        if(FloorTravel.isAincrad(server))SaoWorldData.get(server).installContent(read(server.getResourceManager()));
    }
}
