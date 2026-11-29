package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Skill-specific, bounded ground footwork, independent of Minecraft.
 * Coordinates are relative to the current authorized opponent: forward
 * is toward it and lateral is actor-right. The physical controller may
 * shorten or omit a step when the target or the terrain is too close.
 * Never changes reach, hit windows, damage, or invulnerability. */
public final class SaoSwordMotion {
    public static final double MIN_GAP=1.05, MAX_STEP=.55, MAX_SPEED=.18, MAX_DRIFT=.12;
    private SaoSwordMotion(){}
    public record Profile(double forward,double lateral,int ticks){
        public Profile{
            if(!Double.isFinite(forward)||!Double.isFinite(lateral)||forward<0||
                Math.hypot(forward,lateral)>MAX_STEP||ticks<0||ticks>7)
                throw new IllegalArgumentException("Invalid skill footwork profile");
        }
    }
    public record Offset(double forward,double lateral){}
    public static Profile profile(Skill skill,int strike){
        if(skill==null||strike<0||strike>=skill.move.hits)throw new IllegalArgumentException("Invalid strike");
        return switch(skill){
            case HORIZONTAL->new Profile(.18,.16,5); // matches the authored full-body asset
            case SLANT->new Profile(.20,-.14,5); // original left-leading diagonal cut
            case VERTICAL->new Profile(.19,.10,6); // original right-leading overhead cut
            case SONIC_LEAP->new Profile(0,0,0); // existing measured rush, separately controlled
            case HORIZONTAL_SQUARE->switch(strike){
                case 0->new Profile(.24,.18,5);
                case 1->new Profile(.10,-.22,5);
                case 2->new Profile(.13,-.18,5);
                default->new Profile(.30,.22,6);
            };
            case VERTICAL_SQUARE->switch(strike){
                case 0->new Profile(.28,.10,5);
                case 1->new Profile(.09,-.17,5);
                case 2->new Profile(.14,.17,5);
                default->new Profile(.38,-.12,6);
            };
            case TWIN_FANG->new Profile(strike==0?.26:.30,strike==0?.17:-.19,5);
            case CROSS_SLASH->new Profile(strike==0?.24:.31,strike==0?-.18:.20,5);
            case TEMPEST->new Profile(strike==2?.31:.15,strike==1?-.25:.24,5);
            case RISING_ARC->new Profile(strike==3?.34:.16,strike%2==0?-.15:.15,6);
            case STARFALL->new Profile(strike==4?.43:.20,strike%2==0?.13:-.16,6);
            case ECLIPSE->new Profile(strike==5?.44:.18,strike%2==0?.22:-.22,6);
        };
    }
    public static Offset plan(Profile p,double gap){
        if(p==null||!Double.isFinite(gap)||gap<.65||gap>4.1||p.ticks()==0)return new Offset(0,0);
        return new Offset(Math.min(p.forward(),Math.max(0,gap-MIN_GAP)),p.lateral());
    }
    /** Feedback on real displacement. Negative or excessive observed
     * progress and transverse knockback stop the motion rather than
     * pulling the character back to an animation root. */
    public static double speed(double budget,double advanced,double sideways,int elapsed,int ticks){
        if(!Double.isFinite(budget)||!Double.isFinite(advanced)||!Double.isFinite(sideways)||
            budget<=0||budget>MAX_STEP||elapsed<0||elapsed>=ticks||ticks>7||
            advanced<-.035||advanced>budget+.035||Math.abs(sideways)>MAX_DRIFT)return 0;
        double remaining=budget-Math.max(0,advanced);
        if(remaining<=.02)return 0;
        return Math.min(MAX_SPEED,remaining*.72);
    }
    public static boolean hasNativeClip(Skill skill){
        return skill==Skill.HORIZONTAL||skill==Skill.SLANT||skill==Skill.VERTICAL
            ||skill==Skill.SONIC_LEAP||skill==Skill.HORIZONTAL_SQUARE||skill==Skill.VERTICAL_SQUARE;
    }
    /** Sonic Leap keeps its separately validated ground-rush driver. */
    public static boolean usesNativeStep(Skill skill){
        return hasNativeClip(skill)&&skill!=Skill.SONIC_LEAP;
    }
    public static String nativeAssetPath(Skill skill,int strike){
        if(!hasNativeClip(skill)||strike<0||strike>=skill.move.hits)
            throw new IllegalArgumentException("No native asset for strike");
        return "sao:biped/combat/"+skill.name().toLowerCase(java.util.Locale.ROOT)
            +(strike==0?"":"_strike_"+(strike+1))+"_authored";
    }
    public static double nativeWindup(Skill skill){return nativeWindup(skill,0);}
    public static double nativeWindup(Skill skill,int strike){
        if(!usesNativeStep(skill))return 0;
        var path=SaoSwordPath.get(skill,strike);
        if(path==null)return 0;
        return SaoAnimationTimeline.strike(path).windup()/(double)SaoAnimationTimeline.AUTHORING_RATE;
    }
    /** Normalized displacement from the original native asset's
     * preparation timeline. The actual actor is driven only by the
     * server, and the remaining nominal curve never grants a hit. */
    public static double horizontalProgress(double phase){

        return nativeProgress(Skill.HORIZONTAL,phase);
    }
    public static double nativeProgress(Skill skill,double phase){return nativeProgress(skill,0,phase);}
    public static double nativeProgress(Skill skill,int strike,double phase){
        double windup=nativeWindup(skill,strike);
        if(!Double.isFinite(phase)||windup<=0)return 0;
        double u=Math.max(0,Math.min(1,phase/windup));
        return u*u*(3-2*u);
    }
    public static double horizontalSpeed(double budget,double advanced,double sideways,double phase){
        return nativeSpeed(Skill.HORIZONTAL,budget,advanced,sideways,phase);
    }
    public static double nativeSpeed(Skill skill,double budget,double advanced,double sideways,double phase){
        return nativeSpeed(skill,0,budget,advanced,sideways,phase);
    }
    public static double nativeSpeed(Skill skill,int strike,double budget,double advanced,double sideways,double phase){
        double windup=nativeWindup(skill,strike);
        if(!Double.isFinite(budget)||!Double.isFinite(advanced)||!Double.isFinite(sideways)||
            !Double.isFinite(phase)||windup<=0||phase<0||phase>=windup||budget<=0||budget>MAX_STEP||
            advanced<-.035||advanced>budget+.035||Math.abs(sideways)>MAX_DRIFT)return 0;
        // At .90 animation speed each server tick advances .045 seconds.
        double desired=budget*nativeProgress(skill,strike,phase+.045);
        return Math.min(MAX_SPEED,Math.max(0,Math.min(budget-advanced,desired-advanced)));
    }
    public static boolean safeGap(double before,double after){
        return Double.isFinite(before)&&Double.isFinite(after)&&after>=Math.min(before,MIN_GAP)-.015;
    }
}
