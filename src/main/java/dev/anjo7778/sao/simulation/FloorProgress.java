package dev.anjo7778.sao.simulation;

/** Sequential unlock policy; only an authoritative boss victory can clear a floor. */
public final class FloorProgress {
    public enum Victor { PLAYER, NPC_PARTY }
    private long highestUnlocked, availableLimit;
    private boolean frontierCleared;
    private final boolean npcUnlocks;

    public FloorProgress(long highestUnlocked, boolean npcUnlocks) {
        this(highestUnlocked,npcUnlocks,Long.MAX_VALUE,false);
    }
    public FloorProgress(long highestUnlocked,boolean npcUnlocks,long availableLimit,boolean frontierCleared){
        if(highestUnlocked<1||availableLimit<highestUnlocked||(frontierCleared&&highestUnlocked!=availableLimit))
            throw new IllegalArgumentException("Invalid progress");
        this.highestUnlocked=highestUnlocked;
        this.npcUnlocks=npcUnlocks;
        this.availableLimit=availableLimit;
        this.frontierCleared=frontierCleared;
    }
    public long highestUnlocked(){return highestUnlocked;}
    public long availableLimit(){return availableLimit;}
    public boolean contentComplete(){return frontierCleared;}
    public boolean isUnlocked(long floor){return floor>0&&floor<=highestUnlocked;}
    public boolean canChallenge(long floor){return floor==highestUnlocked&&!frontierCleared;}
    public boolean recordVictory(long floor,Victor victor){
        java.util.Objects.requireNonNull(victor);
        if(!canChallenge(floor)||floor==Long.MAX_VALUE||(victor==Victor.NPC_PARTY&&!npcUnlocks))return false;
        if(floor==availableLimit)frontierCleared=true;
        else highestUnlocked++;
        return true;
    }
    /** A completed frontier resumes exactly once, on the next available floor. */
    public void extend(long limit){
        if(limit<availableLimit)throw new IllegalArgumentException("Cannot shrink available content");
        if(limit==availableLimit)return;
        availableLimit=limit;
        if(frontierCleared){highestUnlocked++;frontierCleared=false;}
    }
}
