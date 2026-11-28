package dev.anjo7778.sao.simulation;

import java.util.*;

public final class FloorContentChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void rejects(Runnable action){
        try{action.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("Invalid content accepted");
    }
    public static void main(String[] args){
        var base=FloorContentCatalog.base();
        var expansion=new FloorContentCatalog(List.of(
            new FloorContentCatalog.Range("expansion:two",5001,10000),FloorContentCatalog.BASE,
            new FloorContentCatalog.Range("expansion:one",1001,5000)));
        expansion.requireExtensionOf(base);
        check(expansion.lastFloor()==10000,"10k floors");
        rejects(()->base.requireExtensionOf(expansion));
        rejects(()->new FloorContentCatalog(List.of(FloorContentCatalog.BASE,new FloorContentCatalog.Range("expansion:gap",1002,2000))));
        rejects(()->new FloorContentCatalog(List.of(FloorContentCatalog.BASE,new FloorContentCatalog.Range("expansion:overlap",1000,2000))));
        rejects(()->new FloorContentCatalog(List.of(FloorContentCatalog.BASE,new FloorContentCatalog.Range("sao:base",1001,2000))));
        rejects(()->new FloorContentCatalog.Range("invalid",1,100));
        rejects(()->new FloorContentCatalog.Range("expansion:overflow",1001,FloorLayout.MAX_FLOOR+1));
        var changed=new FloorContentCatalog(List.of(FloorContentCatalog.BASE,new FloorContentCatalog.Range("expansion:replacement",1001,10000)));
        rejects(()->changed.requireExtensionOf(expansion));
        var progress=new FloorProgress(1,true,base.lastFloor(),false);
        for(long floor=1;floor<=1000;floor++){
            check(progress.recordVictory(floor,FloorProgress.Victor.PLAYER),"Sequential clear "+floor);
            check(!progress.recordVictory(floor,FloorProgress.Victor.PLAYER),"Duplicate victory "+floor);
        }
        check(progress.contentComplete()&&progress.highestUnlocked()==1000&&!progress.isUnlocked(1001),"Terminal clear");
        progress.extend(expansion.lastFloor());
        check(!progress.contentComplete()&&progress.highestUnlocked()==1001&&!progress.isUnlocked(1002),"Expansion resumes once");
        progress.extend(expansion.lastFloor());
        check(progress.highestUnlocked()==1001,"Idempotent expansion");
        rejects(()->progress.extend(1000));
        for(long floor=1001;floor<=10000;floor++)check(progress.recordVictory(floor,FloorProgress.Victor.NPC_PARTY),"Expansion sequence");
        check(progress.contentComplete()&&!progress.isUnlocked(10001),"Second terminal clear");
        var early=new FloorProgress(31,false,1000,false);
        early.extend(10000);
        check(early.highestUnlocked()==31&&!early.recordVictory(31,FloorProgress.Victor.NPC_PARTY),"No free early unlock or NPC policy change");
        var max=new FloorProgress(FloorLayout.MAX_FLOOR,true,FloorLayout.MAX_FLOOR,false);
        check(max.recordVictory(FloorLayout.MAX_FLOOR,FloorProgress.Victor.PLAYER)&&max.contentComplete(),"Last physical address can be completed");
        System.out.println("PASS: append-only floor ranges and 10,000 sequential completion/expansion cases");
    }
}
