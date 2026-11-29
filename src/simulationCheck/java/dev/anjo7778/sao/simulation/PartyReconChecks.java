package dev.anjo7778.sao.simulation;

import java.util.*;
import static dev.anjo7778.sao.simulation.PartyRecon.*;
import static dev.anjo7778.sao.simulation.ScoutingTrip.Gate.*;
public final class PartyReconChecks{
    private static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    public static void main(String[] args){
        var t=advance(EMPTY,10,EAST,true,false,false,true);
        var m=t.mission();check(m.phase()==Phase.RALLY&&!t.chargeSupplies(),"Rally without expense");
        m=advance(m,11,EAST,true,false,false,true).mission();check(m.phase()==Phase.RALLY,"Wait for actual group");
        t=advance(m,12,EAST,true,true,false,true);m=t.mission();
        check(t.chargeSupplies()&&m.phase()==Phase.OUTBOUND,"Charge only on departure");
        t=advance(m,12,EAST,true,true,false,true);check(!t.chargeSupplies()&&t.mission()==m,"Replay");
        for(var gate:ScoutingTrip.Gate.values()){
            var members=List.of(new UUID(1,1),new UUID(1,2),new UUID(1,3),new UUID(1,4));
            var p=new NpcPartyBook.Party(new UUID(2,1),1,0,0,members);
            var state=advance(EMPTY,1,gate,true,false,false,true).mission();
            check(members.stream().map(id->plan(p,state,id).destination()).distinct().count()==4,"Four spaced positions");
            check(members.stream().allMatch(id->CityPlan.inside(1,plan(p,state,id).destination().x(),plan(p,state,id).destination().z())),"Rally inside gate");
        }
        m=advance(m,13,EAST,false,true,false,true).mission();check(m.phase()==Phase.SURVEY,"Actual outbound arrival");
        m=advance(m,14,EAST,false,true,false,true).mission();check(m.phase()==Phase.RETURN&&m.completed()==0,"No premature credit");
        m=advance(m,15,EAST,false,false,false,true).mission();check(m.completed()==0&&m.active(),"No timed return teleport");
        m=advance(m,16,EAST,false,true,false,true).mission();check(m.completed()==1&&m.observed()==1&&m.journal().observed(EAST),"Fully observed return");
        check(!advance(m,17,WEST,true,true,false,true).mission().active(),"Cooldown");
        m=advance(m,30,WEST,true,true,true,true).mission();
        m=advance(m,31,WEST,true,true,true,true).mission();m=advance(m,32,WEST,false,true,false,true).mission();
        m=advance(m,33,WEST,false,true,false,true).mission().asAbstract();m=advance(m,34,WEST,false,true,false,true).mission();
        check(m.completed()==2&&m.observed()==1&&m.journal().surveyed(WEST)&&!m.journal().observed(WEST),"Mixed or absent leg cannot become observed");
        m=advance(m,50,NORTH,true,false,false,true).mission();m=advance(m,51,NORTH,true,true,false,true).mission();
        m=advance(m,52,NORTH,false,true,false,false).mission();check(m.phase()==Phase.RETURN&&!m.surveyed(),"Emergency retreat");
        m=advance(m,53,NORTH,false,true,false,false).mission();check(m.completed()==2&&m.aborted()==1&&!m.journal().surveyed(NORTH),"No false retreat reward");
        System.out.println("SAO_PARTY_RECON_PASS supply edge, barriers, distinct lanes, observed vs abstract, cooldown, retreat and replay");
    }
}
