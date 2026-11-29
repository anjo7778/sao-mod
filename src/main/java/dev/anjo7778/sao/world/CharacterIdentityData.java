package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.CharacterIdentity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** An optional, once-confirmed RPG identity, separate from progress and actual items. */
public final class CharacterIdentityData extends SavedData {
    private static final Factory<CharacterIdentityData> FACTORY=new Factory<>(CharacterIdentityData::new,CharacterIdentityData::load,null);
    private final Map<UUID,CharacterIdentity> records=new LinkedHashMap<>();
    public static CharacterIdentityData get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_character_identity");
    }
    public CharacterIdentity identity(UUID id){return records.get(id);}
    public boolean confirm(UUID id,CharacterIdentity proposed){
        Objects.requireNonNull(id);Objects.requireNonNull(proposed);
        var old=records.get(id);
        if(old!=null)return old.equals(proposed);
        records.put(id,proposed);setDirty();return true;
    }
    public static CharacterIdentityData load(CompoundTag tag,HolderLookup.Provider regs){
        if(tag.getInt("schema")!=1||!tag.contains("identities",Tag.TAG_LIST))throw new IllegalArgumentException("Invalid identity schema");
        var data=new CharacterIdentityData();var list=tag.getList("identities",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){
            var n=list.getCompound(i);
            var identity=new CharacterIdentity(n.getString("name"),CharacterIdentity.Starter.byId(n.getString("starter")));
            if(data.records.put(n.getUUID("id"),identity)!=null)throw new IllegalArgumentException("Duplicate character identity");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider regs){
        tag.putInt("schema",1);var list=new ListTag();
        records.forEach((id,value)->{
            var n=new CompoundTag();n.putUUID("id",id);n.putString("name",value.name());n.putString("starter",value.starter().id);list.add(n);
        });
        tag.put("identities",list);return tag;
    }
}
