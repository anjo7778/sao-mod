package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.NpcPartyBook.Party;
import dev.anjo7778.sao.simulation.NpcRoster.State;

/** One real quarry per party survey. Participants are distinct members with
 * confirmed positive damage, not simply nearby members or assumed kills.
 * This contract records combat evidence and a funded settlement receipt. */
public record PartyHunt(long floor,long surveySince,UUID quarry,Status status,
                        List<UUID> contributors,int completed,int retreated,int paidCol){
    public PartyHunt(long floor,long surveySince,UUID quarry,Status status,List<UUID> contributors,int completed,int retreated){
        this(floor,surveySince,quarry,status,contributors,completed,retreated,0);
    }
    public enum Status { ACTIVE, KILLED, RETREATED, EXPIRED }
    public static final int WINDOW_EPOCHS=3;
    public PartyHunt{
        Objects.requireNonNull(quarry);Objects.requireNonNull(status);
        contributors=List.copyOf(contributors);
        if(!FloorLayout.supported(floor)||surveySince<0||contributors.size()>NpcPartyBook.CAPACITY
            ||new HashSet<>(contributors).size()!=contributors.size()
            ||completed<0||completed>AdventureProgress.MAX||retreated<0||retreated>AdventureProgress.MAX
            ||status==Status.KILLED&&(contributors.isEmpty()||completed==0)
            ||status==Status.RETREATED&&retreated==0
            ||(paidCol!=0&&paidCol!=HuntContract.REWARD)||paidCol>0&&status!=Status.KILLED)
            throw new IllegalArgumentException("Invalid group hunt");
    }
    public PartyHunt withPaidCol(int paid){
        if(status!=Status.KILLED||paidCol!=0)throw new IllegalStateException("Cannot settle this hunt");
        return new PartyHunt(floor,surveySince,quarry,status,contributors,completed,retreated,paid);
    }
    public boolean active(){return status==Status.ACTIVE;}
    public boolean matches(Party p,PartyRecon.Mission m){
        return p!=null&&p.floor()==floor&&m.phase()==PartyRecon.Phase.SURVEY&&m.since()==surveySince;
    }
    public static boolean ready(State s){
        return s!=null&&HuntContract.melee(s.profile())&&HuntContract.ready(s);
    }
    public static boolean canOpen(Party p,PartyRecon.Mission m,PartyHunt old,UUID quarry,List<State> members,long epoch){
        return p!=null&&m.phase()==PartyRecon.Phase.SURVEY&&!m.abstractLeg()&&epoch>=m.since()
            &&epoch-m.since()<WINDOW_EPOCHS&&quarry!=null&&!p.members().contains(quarry)
            &&(old==null||!old.active()&&old.surveySince()<m.since()&&old.completed()<AdventureProgress.MAX&&old.retreated()<AdventureProgress.MAX)
            &&members.size()==p.members().size()&&members.stream().allMatch(PartyHunt::ready)
            &&members.stream().map(s->s.profile().id()).collect(java.util.stream.Collectors.toSet()).equals(new HashSet<>(p.members()));
    }
    public static PartyHunt open(Party p,PartyRecon.Mission m,PartyHunt old,UUID quarry){
        return new PartyHunt(p.floor(),m.since(),quarry,Status.ACTIVE,List.of(),old==null?0:old.completed(),old==null?0:old.retreated());
    }
    public PartyHunt contribute(Party p,UUID actor,UUID target){
        if(!active()||p==null||p.floor()!=floor||!p.members().contains(actor)||!quarry.equals(target)||contributors.contains(actor))return this;
        var next=new ArrayList<>(contributors);next.add(actor);
        return new PartyHunt(floor,surveySince,quarry,status,next,completed,retreated);
    }
    public PartyHunt finish(Party p,UUID killer,UUID target){
        if(!active()||p==null||p.floor()!=floor||!p.members().contains(killer)||!quarry.equals(target))return this;
        var hit=contribute(p,killer,target);
        return new PartyHunt(floor,surveySince,quarry,Status.KILLED,hit.contributors(),completed+1,retreated);
    }
    public PartyHunt close(Status reason){
        if(!active()||(reason!=Status.EXPIRED&&reason!=Status.RETREATED))return this;
        return new PartyHunt(floor,surveySince,quarry,reason,contributors,completed,retreated+(reason==Status.RETREATED?1:0));
    }
}
