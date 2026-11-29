package dev.anjo7778.sao.simulation;

/** Cooperative melee openings and positions. Never applies damage, extends
 * reach, changes invulnerability or refunds costs. */
public final class PartyCombatTactics {
    public static final int RECOVER_TICKS=12,TURN_TICKS=100;
    public static final int COVER_HEALTH=55,PROTECTOR_HEALTH=65;
    public record Turn(int member,long readyAt,long expiresAt){
        public Turn{
            if(member<0||member>=NpcPartyBook.CAPACITY||readyAt<0||expiresAt<readyAt)
                throw new IllegalArgumentException("Invalid melee opening");
        }
        public boolean permits(int slot,long now){return member==slot&&now>=readyAt&&now<expiresAt;}
    }
    public record Offset(double x,double z){}
    private PartyCombatTactics(){}
    public static Turn first(long now){return new Turn(0,now,now+TURN_TICKS);}
    private static Turn next(int member,int count,long now,int delay){
        if(count<2||count>NpcPartyBook.CAPACITY||member<0||member>=count)throw new IllegalArgumentException("Party size");
        return new Turn((member+1)%count,now+delay,now+delay+TURN_TICKS);
    }
    public static Turn expire(Turn turn,int count,long now){
        return now>=turn.expiresAt()?next(turn.member(),count,now,0):turn;
    }
    public static Turn hit(Turn turn,int actor,int count,long now){
        return actor==turn.member()?next(actor,count,now,RECOVER_TICKS):turn;
    }
    public static Turn yield(Turn turn,int count,long now){return next(turn.member(),count,now,0);}
    public static boolean needsCover(int health){return health>=35&&health<=COVER_HEALTH;}
    public static boolean canCover(int health){return health>=PROTECTOR_HEALTH;}
    /** Fan out along the approach side, with direction toward town. */
    public static java.util.List<Offset> candidates(int slot,int count,double dx,double dz){
        Offset base=flank(slot,count,dx,dz);
        var out=new java.util.ArrayList<Offset>();
        // Prefer the assigned sector; small angular variations try other
        // blocks instead of rounding three radii onto the same column.
        for(double shift:new double[]{0,-18,18,-36,36})for(double scale:new double[]{1,.8,1.18}){
            double a=Math.toRadians(shift);
            out.add(new Offset((base.x()*Math.cos(a)-base.z()*Math.sin(a))*scale,
                (base.z()*Math.cos(a)+base.x()*Math.sin(a))*scale));
        }
        return java.util.List.copyOf(out);
    }
    public static Offset flank(int slot,int count,double dx,double dz){
        if(count<2||count>NpcPartyBook.CAPACITY||slot<0||slot>=count)throw new IllegalArgumentException("Formation slot");
        double n=Math.hypot(dx,dz);if(!Double.isFinite(n)||n<.001)throw new IllegalArgumentException("Formation direction");
        dx/=n;dz/=n;
        double theta=Math.toRadians((slot-(count-1)/2.0)*Math.min(110,210.0/(count-1)));
        double radius=1.85;
        return new Offset(radius*(dx*Math.cos(theta)-dz*Math.sin(theta)),radius*(dz*Math.cos(theta)+dx*Math.sin(theta)));
    }
}
