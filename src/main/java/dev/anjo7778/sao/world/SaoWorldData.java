package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.FloorContentCatalog;
import dev.anjo7778.sao.simulation.FloorProgress;
import dev.anjo7778.sao.simulation.FloorLayout;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** One progression record per world save, including installed range identities. */
public final class SaoWorldData extends SavedData {
    private static final int SCHEMA=3;
    private static final Factory<SaoWorldData> FACTORY=new Factory<>(SaoWorldData::new,SaoWorldData::load,null);
    private final FloorProgress progress;
    private final boolean npcUnlocks;
    private FloorContentCatalog catalog;
    private UUID activeGuardian;

    public SaoWorldData(){this(1,true,FloorContentCatalog.base(),false);}
    private SaoWorldData(long highestUnlocked,boolean npcUnlocks,FloorContentCatalog catalog,boolean frontierCleared){
        if(!FloorLayout.supported(highestUnlocked))throw new IllegalArgumentException("Invalid saved floor");
        this.npcUnlocks=npcUnlocks;
        this.catalog=catalog;
        // Grandfather already unlocked prototype floors beyond the new campaign boundary.
        this.progress=new FloorProgress(highestUnlocked,npcUnlocks,Math.max(highestUnlocked,catalog.lastFloor()),frontierCleared);
    }
    public static SaoWorldData get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_world");
    }
    public static SaoWorldData load(CompoundTag tag,HolderLookup.Provider registries){
        int schema=tag.getInt("schema");
        if(schema<1||schema>SCHEMA)throw new IllegalArgumentException("Unsupported SAO world data schema");
        long highest=tag.getLong("highest_unlocked");
        if(!FloorLayout.supported(highest)||!tag.contains("npc_unlocks",Tag.TAG_BYTE))
            throw new IllegalArgumentException("Invalid SAO progression data");
        var catalog=FloorContentCatalog.base();
        boolean cleared=false;
        if(schema>=3){
            if(!tag.contains("floor_ranges",Tag.TAG_LIST)||!tag.contains("frontier_cleared",Tag.TAG_BYTE))
                throw new IllegalArgumentException("Missing saved floor content metadata");
            var list=tag.getList("floor_ranges",Tag.TAG_COMPOUND);
            if(list.isEmpty()||list.size()>FloorContentCatalog.MAX_RANGES)throw new IllegalArgumentException("Invalid saved range count");
            var ranges=new ArrayList<FloorContentCatalog.Range>();
            for(int i=0;i<list.size();i++){
                var r=list.getCompound(i);
                ranges.add(new FloorContentCatalog.Range(r.getString("id"),r.getLong("first"),r.getLong("last")));
            }
            catalog=new FloorContentCatalog(ranges);
            cleared=tag.getBoolean("frontier_cleared");
        }
        var data=new SaoWorldData(highest,tag.getBoolean("npc_unlocks"),catalog,cleared);
        if(schema>=2&&tag.hasUUID("active_guardian")){
            if(cleared)throw new IllegalArgumentException("Completed frontier cannot have an active guardian");
            data.activeGuardian=tag.getUUID("active_guardian");
        }
        if(schema<SCHEMA)data.setDirty();
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        tag.putInt("schema",SCHEMA);
        tag.putLong("highest_unlocked",progress.highestUnlocked());
        tag.putBoolean("npc_unlocks",npcUnlocks);
        tag.putBoolean("frontier_cleared",progress.contentComplete());
        var ranges=new ListTag();
        for(var range:catalog.ranges()){
            var r=new CompoundTag();r.putString("id",range.id());r.putLong("first",range.first());r.putLong("last",range.last());ranges.add(r);
        }
        tag.put("floor_ranges",ranges);
        if(activeGuardian!=null)tag.putUUID("active_guardian",activeGuardian);
        else tag.remove("active_guardian");
        return tag;
    }
    /** Validate before mutating. Apply on world start, not during an encounter. */
    public void installContent(FloorContentCatalog next){
        next.requireExtensionOf(catalog);
        if(next.equals(catalog))return;
        progress.extend(Math.max(progress.availableLimit(),next.lastFloor()));
        catalog=next;setDirty();
    }
    public long highestUnlocked(){return progress.highestUnlocked();}
    public long availableLimit(){return progress.availableLimit();}
    public boolean contentComplete(){return progress.contentComplete();}
    public boolean canChallenge(long floor){return progress.canChallenge(floor);}
    public boolean isUnlocked(long floor){return progress.isUnlocked(floor);}
    public boolean recordVictory(long floor,FloorProgress.Victor victor){
        if(!FloorLayout.supported(floor)||!progress.recordVictory(floor,victor))return false;
        activeGuardian=null;setDirty();return true;
    }
    public UUID activeGuardian(){return activeGuardian;}
    public boolean beginGuardian(long floor,UUID id){
        if(id==null||activeGuardian!=null||!canChallenge(floor))return false;
        activeGuardian=id;setDirty();return true;
    }
    public boolean clearGuardian(UUID id){
        if(id==null||!id.equals(activeGuardian))return false;
        activeGuardian=null;setDirty();return true;
    }
    public boolean completeGuardian(long floor,UUID id){
        if(id==null||!id.equals(activeGuardian))return false;
        return recordVictory(floor,FloorProgress.Victor.PLAYER);
    }
}
