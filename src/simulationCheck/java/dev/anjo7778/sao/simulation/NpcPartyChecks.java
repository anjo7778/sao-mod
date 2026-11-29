package dev.anjo7778.sao.simulation;
import java.util.*;
import static dev.anjo7778.sao.simulation.AdventurerMind.*;
import static dev.anjo7778.sao.simulation.NpcRoster.*;
public final class NpcPartyChecks{
    private static State person(int id,int social,int ambition,Ambition goal){
        return new State(new Profile(new UUID(7,id),"Adventurer "+id,1,Occupation.ADVENTURER,CombatClass.SWORDSMAN,
            goal,0,0,0,0,new Personality(70,80,social,ambition)),new Needs(100,80,80,0,0),List.of());
    }
    private static void require(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
    private static State[] meet(NpcPartyBook book,State a,State b,long day){
        var e=NpcSocial.offer(a,b,day).orElseThrow();
        var aa=a.remember(e.first());var bb=b.remember(e.second());
        book.encounter(aa,bb,e);return new State[]{aa,bb};
    }
    public static void main(String[] args){
        var book=new NpcPartyBook();var a=person(1,80,80,Ambition.LEADERSHIP);
        var b=person(2,80,80,Ambition.FRIENDSHIP);var solo=person(3,15,80,Ambition.MASTERY);
        var one=meet(book,a,b,1);a=one[0];b=one[1];require(book.party(a.profile().id())==null,"One greeting is not sufficient");
        var two=meet(book,a,b,2);a=two[0];b=two[1];var original=book.party(a.profile().id());
        require(original!=null&&original.leader().equals(a.profile().id())&&original.members().size()==2,"Mutual trust and leader");
        for(int d=3;d<5;d++){var pair=meet(book,a,solo,d);a=pair[0];solo=pair[1];}
        require(book.party(solo.profile().id())==null,"Solo choice preserved");
        long day=5;
        for(int id=4;id<=6;id++){
            var candidate=person(id,80,80,Ambition.FRIENDSHIP);
            for(int k=0;k<2;k++){var pair=meet(book,a,candidate,day++);a=pair[0];candidate=pair[1];}
            require((book.party(candidate.profile().id())!=null)==(id<=5),"Four-person cap");
        }
        var full=book.party(a.profile().id());require(full.members().size()==4&&full.id().equals(original.id()),"Stable party identity on joins");
        var copy=new NpcPartyBook();copy.restore(full);require(copy.party(b.profile().id()).equals(full),"Restore exact membership");
        try{copy.restore(full);throw new AssertionError("Duplicate party accepted");}catch(IllegalArgumentException expected){}
        var departure=copy.leave(a.profile().id(),day++);
        require(departure.kind()==NpcPartyBook.Kind.LEFT&&departure.after().leader().equals(b.profile().id()),"Leader succession");
        require(copy.party(a.profile().id())==null,"No ghost membership");
        copy.leave(b.profile().id(),day++);copy.leave(new UUID(7,4),day++);
        require(copy.size()==0&&copy.party(new UUID(7,5))==null,"Dissolve when below two");
        System.out.println("SAO_NPC_PARTIES_PASS reciprocal consent, solo choice, cap, succession, persistence, duplicate rejection");
    }
}
