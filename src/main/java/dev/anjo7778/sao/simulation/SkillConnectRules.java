package dev.anjo7778.sao.simulation;

/** Late recovery input buffer. This does not shorten either cooldown. */
public final class SkillConnectRules {
    public static final int WINDOW=12;
    private SkillConnectRules(){}
    public static boolean canQueue(boolean priorConfirmed,boolean alreadyQueued,int recovery,int cooldown){
        return priorConfirmed&&!alreadyQueued&&recovery>=0&&cooldown>=0&&Math.max(recovery,cooldown)<=WINDOW;
    }
    public static boolean live(long requested,long now){return requested>=0&&now>=requested&&now-requested<=WINDOW;}
}
