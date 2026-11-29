package dev.anjo7778.sao.simulation;
public final class AdventureGuideChecks{
    public static void main(String[] args){
        var step=AdventureGuideProgress.MOVE;int count=0;
        while(step.active()){step=step.next();if(++count>5)throw new AssertionError("Unbounded guide");}
        if(count!=5||step!=AdventureGuideProgress.COMPLETE||step.next()!=step
            ||AdventureGuideProgress.SKIPPED.active()||AdventureGuideProgress.SKIPPED.next()!=AdventureGuideProgress.SKIPPED)
            throw new AssertionError("Invalid guide sequence");
        System.out.println("SAO_GUIDE_PROGRESS_PASS");
    }
}
