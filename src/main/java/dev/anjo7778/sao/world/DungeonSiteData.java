package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.DungeonEncounter;
import dev.anjo7778.sao.simulation.DungeonEncounter.Site;
import dev.anjo7778.sao.simulation.FloorLayout;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

final class DungeonSiteData extends SavedData {
    private static final int MAX=8192;
    private static final Factory<DungeonSiteData> FACTORY=new Factory<>(DungeonSiteData::new,DungeonSiteData::load,null);
    private record Key(long floor,int gate){}
    private final Map<Key,Site> sites=new HashMap<>();
    static DungeonSiteData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_field_dungeons");}
    Site site(long floor,int gate){return sites.get(new Key(floor,gate));}
    boolean room(){return sites.size()<MAX;}
    boolean register(Site s){
        if(!room()||!FloorLayout.supported(s.floor())||s.status()!=DungeonEncounter.Status.SEALED||sites.putIfAbsent(new Key(s.floor(),s.gate()),s)!=null)return false;
        setDirty();return true;
    }
    boolean resolve(Site before,Site after){
        if(before==after||before.status()!=DungeonEncounter.Status.SEALED||after.status()==DungeonEncounter.Status.SEALED||!before.id().equals(after.id())
            ||before.floor()!=after.floor()||before.gate()!=after.gate()||before.x()!=after.x()||before.y()!=after.y()||before.z()!=after.z()
            ||!before.guardian().equals(after.guardian())||!sites.replace(new Key(before.floor(),before.gate()),before,after))return false;
        setDirty();return true;
    }
    static DungeonSiteData load(CompoundTag root,HolderLookup.Provider registries){
        if(root.getInt("schema")!=1)throw new IllegalArgumentException("Unsupported dungeon schema");
        var list=root.getList("sites",Tag.TAG_COMPOUND);if(list.size()>MAX)throw new IllegalArgumentException("Too many dungeon sites");
        var data=new DungeonSiteData();
        for(int i=0;i<list.size();i++){
            var n=list.getCompound(i);var ids=n.getList("contributors",Tag.TAG_STRING);var actors=new ArrayList<UUID>();
            if(ids.size()>4)throw new IllegalArgumentException("Too many dungeon contributors");
            for(int j=0;j<ids.size();j++)actors.add(UUID.fromString(ids.getString(j)));
            var site=new Site(n.getUUID("id"),n.getLong("floor"),n.getInt("gate"),n.getInt("x"),n.getInt("y"),n.getInt("z"),n.getUUID("guardian"),
                DungeonEncounter.Status.valueOf(n.getString("status")),actors);
            if(!FloorLayout.supported(site.floor())||Math.abs((long)site.x()-FloorLayout.center(site.floor()).x())>512||Math.abs((long)site.z()-FloorLayout.center(site.floor()).z())>512||(site.floor()>1&&FloorLayout.floorAt(site.x(),site.z())!=site.floor())||data.sites.putIfAbsent(new Key(site.floor(),site.gate()),site)!=null)
                throw new IllegalArgumentException("Invalid or repeated dungeon site");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider registries){
        root.putInt("schema",1);var list=new ListTag();
        sites.values().stream().sorted(Comparator.comparingLong(Site::floor).thenComparingInt(Site::gate)).forEach(site->{
            var n=new CompoundTag();n.putUUID("id",site.id());n.putLong("floor",site.floor());n.putInt("gate",site.gate());n.putInt("x",site.x());n.putInt("y",site.y());n.putInt("z",site.z());
            n.putUUID("guardian",site.guardian());n.putString("status",site.status().name());
            var actors=new ListTag();site.contributors().forEach(id->actors.add(StringTag.valueOf(id.toString())));n.put("contributors",actors);list.add(n);
        });
        root.put("sites",list);return root;
    }
}
