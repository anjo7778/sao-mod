package dev.anjo7778.sao.simulation;
import java.util.*;
import static dev.anjo7778.sao.simulation.NpcRoster.*;
public final class PartyHuntChecks{
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static State actor(UUID id,CombatClass type){
        return new State(new Profile(id,"Adventurer",1,Occupation.ADVENTURER,type,Ambition.FRIENDSHIP,0,0,0,0,
            new AdventurerMind.Personality(80,80,80,80)),new AdventurerMind.Needs(100,80,80,0,0),List.of());
    }
    public static void main(String[] args){
        UUID a=new UUID(1,1),b=new UUID(1,2),q=new UUID(2,1),other=new UUID(2,2);
        var p=new NpcPartyBook.Party(new UUID(3,1),1,0,0,List.of(a,b));
        var m=new PartyRecon.Mission(PartyRecon.Phase.SURVEY,ScoutingTrip.Gate.SOUTH,4,4,0,0,0,0,false,false,SurveyJournal.EMPTY);
        var states=List.of(actor(a,CombatClass.KNIGHT),actor(b,CombatClass.SWORDSMAN));
        check(PartyHunt.canOpen(p,m,null,q,states,4),"Eligible melee companions");
        check(!PartyHunt.canOpen(p,m.asAbstract(),null,q,states,4),"No abstract kill");
        check(!PartyHunt.canOpen(p,m,null,q,List.of(actor(a,CombatClass.KNIGHT),actor(b,CombatClass.ARCHER)),4),"Unsupported ranged group does not invent attacks");
        var h=PartyHunt.open(p,m,null,q);
        check(h.contribute(p,other,q)==h&&h.contribute(p,a,other)==h,"Reject outsider and wrong quarry");
        h=h.contribute(p,a,q);check(h.contribute(p,a,q)==h,"Distinct actual contributor");
        h=h.finish(p,b,q);check(h.status()==PartyHunt.Status.KILLED&&h.completed()==1&&h.contributors().equals(List.of(a,b)),"One group kill with two contributors");
        check(h.finish(p,b,q)==h&&!PartyHunt.canOpen(p,m,h,other,states,4),"No repeated death or second quarry in same survey");
        var retreat=PartyHunt.open(p,m,null,q).close(PartyHunt.Status.RETREATED);
        check(retreat.retreated()==1&&retreat.completed()==0&&retreat.finish(p,a,q)==retreat,"Wounded group cannot receive a later kill");
        System.out.println("SAO_PARTY_HUNT_PASS one quarry, distinct contributors, actual death closure, abstract rejection and retreat");
    }
}
