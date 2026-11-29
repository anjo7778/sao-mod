package dev.anjo7778.sao.simulation;

/** Shared tick-driven one-handed sword actions. No world queries or client authority. */
public final class SwordActions {
    public static final int MAX_STAMINA=100, ATTACK_COST=12, GUARD_COST=8, DODGE_COST=24;
    public static final int HORIZONTAL_MASTERY=3, HORIZONTAL_COOLDOWN=100;
    public static final int MAX_SKILL_COOLDOWN=480, GLOBAL_SKILL_DELAY=30;
    /** Mastery unlocks are independent of character level. Single-target skills only. */
    public enum Skill {
        HORIZONTAL(Move.HORIZONTAL,3,100),
        SLANT(Move.SLANT,4,90),
        VERTICAL(Move.VERTICAL,5,120),
        SONIC_LEAP(Move.SONIC_LEAP,7,160),
        HORIZONTAL_SQUARE(Move.HORIZONTAL_SQUARE,9,220),
        VERTICAL_SQUARE(Move.VERTICAL_SQUARE,11,260),
        // Append only: existing skill ordinals are durable save and network IDs.
        TWIN_FANG(Move.TWIN_FANG,14,180), CROSS_SLASH(Move.CROSS_SLASH,16,200),
        TEMPEST(Move.TEMPEST,22,280), RISING_ARC(Move.RISING_ARC,28,320),
        STARFALL(Move.STARFALL,38,400), ECLIPSE(Move.ECLIPSE,45,480);
        public final Move move;
        public final int mastery,cooldown;
        Skill(Move move,int mastery,int cooldown){this.move=move;this.mastery=mastery;this.cooldown=cooldown;}
        public boolean unlocked(long level){return level>=mastery;}
        public static Skill fromIndex(int index){return index>=0&&index<values().length?values()[index]:null;}
    }
    public enum Phase { IDLE, WINDUP, RECOVERY, GUARD, DODGE }
    public enum Defense { NONE, BLOCK, PARRY, EVADE }
    public enum Move {
        BASIC(12,4,10,1.0), FOLLOW_UP(14,4,10,1.10),
        FINISHER(18,5,13,1.25), COUNTER(8,2,10,1.0), HORIZONTAL(26,7,16,1.60), SLANT(20,5,13,1.40), VERTICAL(32,10,18,1.85), SONIC_LEAP(34,9,20,1.55),
        HORIZONTAL_SQUARE(52,8,18,.85,4,14,1.05),
        VERTICAL_SQUARE(60,10,20,.95,4,14,1.20),
        TWIN_FANG(36,8,18,.95,2,16,1.20),
        CROSS_SLASH(42,10,20,1.10,2,16,1.35),
        TEMPEST(54,9,22,1.02,3,16,1.42),
        RISING_ARC(65,12,22,1.02,4,16,1.45),
        STARFALL(78,12,24,1.0,5,16,1.65),
        ECLIPSE(90,12,28,1.05,6,16,1.75);
        public final int cost,windup,recovery,hits,spacing;
        public final double damage,finalDamage;
        Move(int cost,int windup,int recovery,double damage){this(cost,windup,recovery,damage,1,0,damage);}
        Move(int cost,int windup,int recovery,double damage,int hits,int spacing,double finalDamage){
            this.cost=cost;this.windup=windup;this.recovery=recovery;this.damage=damage;
            this.hits=hits;this.spacing=spacing;this.finalDamage=finalDamage;
        }
        public int duration(){return windup+(hits-1)*spacing+recovery;}
        public boolean extended(){return ordinal()>=TWIN_FANG.ordinal();}
        /** Reuse the established 4-bit pose vocabulary per strike; do not alter packed stamps. */
        public SwordPose.Kind nativePose(int strike){
            if(strike<0||strike>=hits)throw new IllegalArgumentException("Invalid strike index");
            return switch(this){
                case TWIN_FANG->strike==0?SwordPose.Kind.HORIZONTAL:SwordPose.Kind.SLANT;
                case CROSS_SLASH->strike==0?SwordPose.Kind.SLANT:SwordPose.Kind.VERTICAL;
                case TEMPEST->strike%2==0?SwordPose.Kind.HORIZONTAL:SwordPose.Kind.SLANT;
                case RISING_ARC->strike%2==0?SwordPose.Kind.VERTICAL:SwordPose.Kind.SLANT;
                case STARFALL->strike==hits-1||strike%2==0?SwordPose.Kind.VERTICAL:SwordPose.Kind.HORIZONTAL;
                case ECLIPSE->strike==hits-1?SwordPose.Kind.VERTICAL:strike%2==0?SwordPose.Kind.HORIZONTAL:SwordPose.Kind.SLANT;
                default->SwordPose.Kind.valueOf(name());
            };
        }
        public double hitDamage(int index){
            if(index<0||index>=hits)throw new IllegalArgumentException("Invalid hit index");
            return index==hits-1?finalDamage:damage;
        }
    }
    private int stamina=MAX_STAMINA,nextCombo,hitIndex,landedHits;
    private boolean heldGuard;
    private Phase phase=Phase.IDLE;
    private Move move=Move.BASIC;
    private SwordPose.Kind pose;
    private long last=-1,start,activeAt,end,counterUntil=-1,comboUntil=-1,globalSkillReady,claimTick=-1;
    private final long[] skillReady=new long[Skill.values().length];
    public int stamina(){return stamina;}
    public Phase phase(){return phase;}
    public boolean heldGuard(){return heldGuard&&phase==Phase.GUARD;}
    public Move move(){return move;}
    public int landedHits(){return landedHits;}
    public double claimedDamage(){if(claimTick<0)throw new IllegalStateException("No claimed hit");return move.hitDamage(hitIndex);}
    public int visualCode(long clockNow,long levelTime){
        if(pose==null||phase==Phase.IDLE||clockNow<start||clockNow>=end)return 0;
        if(heldGuard()&&pose==SwordPose.Kind.GUARD)return SwordPose.encode(pose,levelTime-Math.min(3,clockNow-start));
        if(move.extended()&&pose==move.nativePose(0)){
            int strike=(int)Math.min(move.hits-1,(clockNow-start)/move.spacing);
            var kind=move.nativePose(strike);
            long visualStart=start+(long)strike*move.spacing+move.windup-kind.impact;
            if(clockNow<visualStart)return 0;
            return SwordPose.encode(kind,levelTime-(clockNow-visualStart));
        }
        return SwordPose.encode(pose,levelTime-(clockNow-start));
    }
    /** Number of successfully chained ordinary strikes, not client input count. */
    public int combo(){return nextCombo;}
    public int skillCooldown(long now){return skillCooldown(Skill.HORIZONTAL,now);}
    public int skillCooldown(Skill skill,long now){
        return (int)Math.max(0,Math.min(MAX_SKILL_COOLDOWN,Math.max(globalSkillReady,skillReady[skill.ordinal()])-now));
    }
    public void advance(long now){
        if(now<0||now<last)throw new IllegalArgumentException("Non-monotonic combat clock");
        if(claimTick>=0&&now>claimTick){claimTick=-1;abortHits();}
        if(nextCombo!=0&&now>=comboUntil)breakCombo();
        if(phase==Phase.WINDUP&&now>=activeAt+2)abortHits();
        if((phase==Phase.GUARD||phase==Phase.DODGE)&&now>=activeAt){phase=Phase.RECOVERY;heldGuard=false;}
        if(phase!=Phase.IDLE&&now>=end){phase=Phase.IDLE;pose=null;landedHits=0;heldGuard=false;}
        if(now>last&&phase==Phase.IDLE&&last>=0)stamina=Math.min(MAX_STAMINA,stamina+2);
        last=now;
    }
    public boolean attack(long now){
        advance(now);
        Move selected=now<counterUntil?Move.COUNTER:nextCombo==1?Move.FOLLOW_UP:nextCombo==2?Move.FINISHER:Move.BASIC;
        return begin(now,selected);
    }
    public boolean horizontal(long now,long swordMastery){
        return skill(now,swordMastery,Skill.HORIZONTAL);
    }
    public boolean skill(long now,long swordMastery,Skill skill){
        advance(now);
        if(skill==null||!skill.unlocked(swordMastery)||skillCooldown(skill,now)>0||!begin(now,skill.move))return false;
        skillReady[skill.ordinal()]=now+skill.cooldown;
        globalSkillReady=now+GLOBAL_SKILL_DELAY;return true;
    }
    private boolean begin(long now,Move selected){
        if(phase!=Phase.IDLE||stamina<selected.cost)return false;
        stamina-=selected.cost;move=selected;pose=selected.nativePose(0);phase=Phase.WINDUP;start=now;
        activeAt=now+selected.windup;end=now+selected.duration();hitIndex=0;landedHits=0;
        counterUntil=-1;claimTick=-1;breakCombo();return true;
    }
    /** Each scheduled strike is claimed once. No next window exists until the current hit is confirmed. */
    public boolean claimHit(long now){
        advance(now);
        if(phase!=Phase.WINDUP||claimTick>=0||now<activeAt||now>=activeAt+2)return false;
        if(hitIndex==move.hits-1)phase=Phase.RECOVERY;
        claimTick=now;return true;
    }
    private void abortHits(){
        phase=Phase.RECOVERY;claimTick=-1;breakCombo();
        if(move.hits>1)pose=null;
    }
    /** Only the authoritative damage resolver may confirm a claimed hit, on that same tick. */
    public boolean confirmHit(long now,boolean landed){
        advance(now);
        if(claimTick!=now)return false;
        claimTick=-1;
        if(landed)landedHits++;
        if(hitIndex+1<move.hits){
            if(!landed){abortHits();return true;}
            hitIndex++;
            activeAt=start+move.windup+(long)hitIndex*move.spacing;
            return true;
        }
        nextCombo=landed?(move==Move.BASIC?1:move==Move.FOLLOW_UP?2:0):0;
        comboUntil=nextCombo>0?end+12:-1;
        return true;
    }
    public void breakCombo(){nextCombo=0;comboUntil=-1;}
    public boolean guard(long now){
        advance(now);
        if(phase!=Phase.IDLE||stamina<GUARD_COST)return false;
        heldGuard=false;stamina-=GUARD_COST;landedHits=0;pose=SwordPose.Kind.GUARD;phase=Phase.GUARD;start=now;activeAt=now+8;end=activeAt+6;
        counterUntil=-1;breakCombo();return true;
    }
    /** Short renewable lease. A renewal is not a fresh parry window. */
    public boolean startHeldGuard(long now){
        if(!guard(now))return false;
        heldGuard=true;activeAt=now+7;end=activeAt+6;return true;
    }
    public boolean renewHeldGuard(long now){
        advance(now);
        if(!heldGuard())return false;
        activeAt=now+7;end=activeAt+6;return true;
    }
    public void releaseGuard(long now){
        advance(now);if(!heldGuard())return;
        heldGuard=false;phase=Phase.RECOVERY;pose=null;end=now+6;
    }
    public boolean dodge(long now){return dodge(now,0);}
    public boolean dodge(long now,int direction){
        advance(now);
        var d=DefensiveMotion.direction(direction);
        if(d==null||phase!=Phase.IDLE||stamina<DODGE_COST)return false;
        stamina-=DODGE_COST;landedHits=0;pose=DefensiveMotion.dodgeKind(d);phase=Phase.DODGE;start=now;activeAt=now+5;end=activeAt+13;
        counterUntil=-1;breakCombo();return true;
    }
    /** Caller validates source type, direction, equipment and real dodge displacement. */
    public Defense defend(long now,boolean frontal,boolean moved){
        advance(now);
        if(phase==Phase.DODGE&&moved){phase=Phase.RECOVERY;return Defense.EVADE;}
        if(phase!=Phase.GUARD||!frontal)return Defense.NONE;
        if(now-start<3){
            heldGuard=false;phase=Phase.IDLE;pose=null;end=now;counterUntil=now+12;return Defense.PARRY;
        }
        if(stamina<8){heldGuard=false;phase=Phase.RECOVERY;pose=null;return Defense.NONE;}
        stamina-=8;if(!heldGuard())phase=Phase.RECOVERY;return Defense.BLOCK;
    }
    /** Durable recovery-only checkpoint. No pending hit, counter, combo, or pose survives reload. */
    public record Saved(int stamina,long tick,int recovery,int globalCooldown,java.util.List<Integer> cooldowns){
        public Saved{
            cooldowns=java.util.List.copyOf(cooldowns);
            if(stamina<0||stamina>MAX_STAMINA||tick<0||recovery<0||recovery>MAX_SKILL_COOLDOWN
                ||globalCooldown<0||globalCooldown>GLOBAL_SKILL_DELAY||cooldowns.size()!=Skill.values().length)
                throw new IllegalArgumentException("Invalid combat checkpoint");
            for(int i=0;i<cooldowns.size();i++)if(cooldowns.get(i)<0||cooldowns.get(i)>Skill.values()[i].cooldown)
                throw new IllegalArgumentException("Invalid saved skill cooldown");
        }
        public boolean rested(){return stamina==MAX_STAMINA&&recovery==0&&globalCooldown==0&&cooldowns.stream().allMatch(n->n==0);}
    }
    public Saved save(long now){
        advance(now);
        var cooldowns=new java.util.ArrayList<Integer>(Skill.values().length);
        for(var skill:Skill.values())cooldowns.add((int)Math.max(0,Math.min(skill.cooldown,skillReady[skill.ordinal()]-now)));
        int recovery=phase==Phase.IDLE?0:(int)Math.max(0,Math.min(MAX_SKILL_COOLDOWN,end-now));
        return new Saved(stamina,now,recovery,(int)Math.max(0,Math.min(GLOBAL_SKILL_DELAY,globalSkillReady-now)),cooldowns);
    }
    public static SwordActions restore(Saved saved,long now){
        if(now<0)throw new IllegalArgumentException("Invalid combat clock");
        var clock=new SwordActions();
        if(saved==null){clock.advance(now);return clock;}
        long elapsed=Math.max(0,now-saved.tick());
        clock.stamina=Math.min(MAX_STAMINA,saved.stamina()+2*(int)Math.min(MAX_STAMINA,Math.max(0,elapsed-saved.recovery())));
        clock.last=now;
        long remaining=Math.max(0,saved.recovery()-elapsed);
        if(remaining>0){clock.phase=Phase.RECOVERY;clock.end=now+remaining;}
        clock.globalSkillReady=now+Math.max(0,saved.globalCooldown()-elapsed);
        for(var skill:Skill.values())clock.skillReady[skill.ordinal()]=now+Math.max(0,saved.cooldowns().get(skill.ordinal())-elapsed);
        return clock;
    }
    /** A confirmed heavy hit interrupts unfinished strikes; never refunds cost or cooldown. */
    public void stagger(long now){
        advance(now);
        heldGuard=false;phase=Phase.RECOVERY;end=Math.max(end,now+12);
        claimTick=-1;counterUntil=-1;pose=null;breakCombo();landedHits=0;
    }
    /** Cancel without refunding the cost or resetting recovery or skill cooldowns. */
    public void cancel(long now){
        advance(now);
        heldGuard=false;if(phase!=Phase.IDLE){phase=Phase.RECOVERY;end=Math.max(end,now+6);}
        claimTick=-1;counterUntil=-1;pose=null;breakCombo();
    }
}
