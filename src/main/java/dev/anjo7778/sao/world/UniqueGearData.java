package dev.anjo7778.sao.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

final class UniqueGearData extends SavedData {
    private static final int MAX=8192;
    private static final Factory<UniqueGearData> FACTORY=new Factory<>(UniqueGearData::new,UniqueGearData::load,null);
    private final Set<ResourceLocation> issued=new HashSet<>();
    static UniqueGearData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_unique_gear");}
    boolean issued(ResourceLocation id){return issued.contains(id);}
    boolean claim(ResourceLocation id){
        if(id==null||issued.size()>=MAX||!issued.add(id))return false;
        setDirty();return true;
    }
    static UniqueGearData load(CompoundTag root,HolderLookup.Provider registries){
        if(root.getInt("schema")!=1)throw new IllegalArgumentException("Unsupported unique gear schema");
        var list=root.getList("issued",Tag.TAG_STRING);
        if(list.size()>MAX)throw new IllegalArgumentException("Unique gear ledger exceeds limit");
        var data=new UniqueGearData();
        for(int i=0;i<list.size();i++){
            var id=ResourceLocation.tryParse(list.getString(i));
            if(id==null||!data.issued.add(id))throw new IllegalArgumentException("Invalid unique gear ID");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider registries){
        root.putInt("schema",1);var list=new ListTag();
        issued.stream().sorted().forEach(id->list.add(StringTag.valueOf(id.toString())));
        root.put("issued",list);return root;
    }
}
