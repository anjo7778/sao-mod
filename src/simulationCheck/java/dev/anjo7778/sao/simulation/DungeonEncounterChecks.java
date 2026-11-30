package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.DungeonEncounter.*;

public final class DungeonEncounterChecks {
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        var dungeon=new UUID(0,1);var guardian=new UUID(0,2);var a=new UUID(0,3);var b=new UUID(0,4);
        var sealed=new Site(dungeon,1,0,30,96,6,guardian,Status.SEALED,List.of());
        require(!sealed.permits(a),"Sealed site grants no ownership");
        require(sealed.clear(new UUID(0,9),List.of(a))==sealed,"Wrong guardian rejected");
        require(sealed.clear(guardian,List.of())==sealed,"No contributors rejected");
        var cleared=sealed.clear(guardian,List.of(b,a,b));
        require(cleared.status()==Status.CLEARED&&cleared.contributors().equals(List.of(a,b)),"Distinct actual contributors");
        require(cleared.permits(a)&&cleared.permits(b)&&!cleared.permits(guardian),"Contributor access only");
        require(cleared.clear(guardian,List.of(guardian))==cleared&&cleared.lost(guardian)==cleared,"No replay or state rollback");
        var lost=sealed.lost(guardian);
        require(lost.status()==Status.LOST&&!lost.permits(a)&&lost.clear(guardian,List.of(a))==lost,"Lost shrine cannot produce loot");
        var blocks=DungeonEncounter.masonry();
        require(blocks.size()==20&&new HashSet<>(blocks).size()==20,"Exactly 20 distinct masonry cells");
        for(var cell:blocks)require(Math.abs(cell.x())<=3&&Math.abs(cell.z())<=3&&cell.y()>=0&&cell.y()<=2,"Bounded footprint");
        for(int i=-3;i<=3;i++)for(int y=0;y<3;y++){
            require(!blocks.contains(new Cell(0,y,i))&&!blocks.contains(new Cell(i,y,0)),"Open cross-shaped entrance routes");
        }
        System.out.println("SAO_DUNGEON_ENCOUNTER_CHECKS_PASS");
    }
}
