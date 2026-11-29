package dev.anjo7778.sao.simulation;
public final class PartyCombatTacticsChecks{
    private static void require(boolean condition,String why){if(!condition)throw new AssertionError(why);}
    public static void main(String[] args){
        for(int n=2;n<=4;n++){
            var t=PartyCombatTactics.first(100);
            require(t.permits(0,100)&&!t.permits(1,100),"One opening");
            for(int i=0;i<n;i++){
                t=PartyCombatTactics.hit(t,i,n,100+i*20);
                require(t.member()==(i+1)%n&&!t.permits(t.member(),100+i*20),"Rotate after actual damage and recovery");
                require(PartyCombatTactics.hit(t,i,n,101+i*20)==t,"Late hit cannot steal opening");
                require(t.permits(t.member(),t.readyAt()),"Next member allowed");
            }
            var next=PartyCombatTactics.expire(t,n,t.expiresAt());
            require(next.member()==(t.member()+1)%n,"Blocked member cannot stall forever");
            for(int i=0;i<n;i++)for(int j=i+1;j<n;j++){
                var a=PartyCombatTactics.flank(i,n,0,-1);var b=PartyCombatTactics.flank(j,n,0,-1);
                require(Math.hypot(a.x()-b.x(),a.z()-b.z())>1.2,"Separate melee lanes");
                require(Math.abs(Math.hypot(a.x(),a.z())-1.85)<.0001,"No increased attack reach");
            }
        }
        for(int n=2;n<=4;n++)for(int i=0;i<n;i++){
            var offsets=PartyCombatTactics.candidates(i,n,0,-1);
            require(offsets.size()==15&&offsets.getFirst().equals(PartyCombatTactics.flank(i,n,0,-1)),"Prefer assigned lane");
            require(offsets.stream().allMatch(o->Math.hypot(o.x(),o.z())<2.8),"Candidate offsets never extend reach");
            require(offsets.stream().distinct().count()==15,"Explore distinct angular alternatives");
        }
        require(PartyCombatTactics.needsCover(40)&&!PartyCombatTactics.needsCover(34)
            &&PartyCombatTactics.canCover(75)&&!PartyCombatTactics.canCover(55),"Wounded cover distinct from critical retreat");
        System.out.println("SAO_PARTY_TACTICS_PASS separate lanes, fair openings, bounded timeout and wounded cover");
    }
}
