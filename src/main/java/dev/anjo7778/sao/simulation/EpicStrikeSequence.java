package dev.anjo7778.sao.simulation;

/** A transient, paid sequence. No time-based damage, no replay after reload.
 * The real animation must finish naturally and its exact strike must be confirmed
 * before the next distinct clip can start. */
public final class EpicStrikeSequence {
    private final int count;
    private int index,landed;
    private boolean attempted,ended,aborted;
    public EpicStrikeSequence(int count){
        if(count<1||count>4)throw new IllegalArgumentException("Invalid strike count");
        this.count=count;
    }
    public int index(){return index;}
    public int landed(){return landed;}
    public boolean attempted(){return attempted;}
    public boolean confirmed(){return landed==index+1;}
    public boolean aborted(){return aborted;}
    public boolean complete(){return !aborted&&ended&&confirmed()&&index==count-1;}
    public boolean readyNext(){return !aborted&&ended&&confirmed()&&index+1<count;}
    public boolean canAttempt(int strike){return !aborted&&!ended&&!attempted&&strike==index;}
    public boolean attempt(int strike){
        if(!canAttempt(strike))return false;attempted=true;return true;
    }
    public boolean confirm(int strike){
        if(aborted||ended||strike!=index||!attempted||confirmed())return false;
        landed++;return true;
    }
    public void end(int strike,boolean natural){
        if(aborted||ended||strike!=index)return;
        if(!natural||!confirmed()){aborted=true;return;}
        ended=true;
    }
    public boolean advance(){
        if(!readyNext())return false;
        index++;attempted=false;ended=false;return true;
    }
    public void abort(){aborted=true;}
}
