package dev.anjo7778.sao.simulation;

import java.util.*;

/** Small field dungeon, independent of world seed and chunk loading. */
public final class DungeonEncounter {
    public enum Status { SEALED, CLEARED, LOST }
    public record Site(UUID id,long floor, int gate,int x,int y,int z,UUID guardian,Status status,List<UUID> contributors){
        public Site {
            Objects.requireNonNull(id);Objects.requireNonNull(guardian);Objects.requireNonNull(status);
            contributors=List.copyOf(contributors);
            if(floor<1||gate<0||gate>3||contributors.size()>4||new HashSet<>(contributors).size()!=contributors.size()
                ||status!=Status.CLEARED&&!contributors.isEmpty())throw new IllegalArgumentException("Invalid dungeon site");
        }
        public Site clear(UUID defeated,Collection<UUID> actors){
            if(status!=Status.SEALED||!guardian.equals(defeated)||actors==null||actors.isEmpty()||actors.size()>4)return this;
            var ids=actors.stream().distinct().sorted().toList();
            return new Site(id,floor,gate,x,y,z,guardian,Status.CLEARED,ids);
        }
        public Site lost(UUID defeated){
            return status==Status.SEALED&&guardian.equals(defeated)?new Site(id,floor,gate,x,y,z,guardian,Status.LOST,List.of()):this;
        }
        public boolean permits(UUID actor){return status==Status.CLEARED&&contributors.contains(actor);}
    }
    public record Cell(int x,int y,int z){}
    private DungeonEncounter(){}
    /** Corner columns, broken wall segments; center and four entrances unobstructed. */
    public static List<Cell> masonry(){
        var result=new ArrayList<Cell>();
        for(int x:new int[]{-3,3})for(int z:new int[]{-3,3})for(int y=0;y<3;y++)result.add(new Cell(x,y,z));
        for(int x:new int[]{-3,3})for(int z:new int[]{-2,2})result.add(new Cell(x,0,z));
        for(int z:new int[]{-3,3})for(int x:new int[]{-2,2})result.add(new Cell(x,0,z));
        return List.copyOf(result);
    }
}
