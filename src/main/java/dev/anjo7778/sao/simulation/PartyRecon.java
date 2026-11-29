package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.ScoutingTrip.Gate;
import dev.anjo7778.sao.simulation.NpcDailyPlan.*;
import dev.anjo7778.sao.simulation.NpcPartyBook.Party;

/** Shared reconnaissance only. Every represented member must reach their
 * own waypoint; any unrepresented leg taints the entire observation.
 * No combat contracts, XP, item production or treasury payouts. */
public final class PartyRecon {
    public static final int SUPPLY_COST=ScoutingTrip.SUPPLY_COST, LEG_TIMEOUT=12, REST_EPOCHS=12;
    public enum Phase { IDLE, RALLY, OUTBOUND, SURVEY, RETURN }
    public record Mission(Phase phase,Gate gate,long lastEpoch,long since,long nextStart,
                          int completed,int observed,int aborted,boolean abstractLeg,boolean surveyed,SurveyJournal journal){
        public Mission{
            Objects.requireNonNull(phase);Objects.requireNonNull(gate);Objects.requireNonNull(journal);
            if(lastEpoch<0||since<0||since>lastEpoch||nextStart<0||completed<0||completed>AdventureProgress.MAX
                ||observed<0||observed>completed||aborted<0||aborted>AdventureProgress.MAX
                ||phase==Phase.IDLE&&(abstractLeg||surveyed)||phase!=Phase.RETURN&&surveyed
                ||journal.reported()!=0||completed==0&&journal.surveyed()!=0||observed==0&&journal.observed()!=0)
                throw new IllegalArgumentException("Invalid party reconnaissance mission");
        }
        public boolean active(){return phase!=Phase.IDLE;}
        public Mission asAbstract(){
            return !active()||abstractLeg?this:new Mission(phase,gate,lastEpoch,since,nextStart,completed,observed,aborted,true,surveyed,journal);
        }
    }
    public static final Mission EMPTY=new Mission(Phase.IDLE,Gate.EAST,0,0,0,0,0,0,false,false,SurveyJournal.EMPTY);
    public record Transition(Mission mission,boolean chargeSupplies){}
    private PartyRecon(){}
    /** reached means all present members physically reached the exact current
     * plan, not a time-based assertion. anyAbsent is independent evidence. */
    public static Transition advance(Mission old,long epoch,Gate chosen,boolean ready,boolean reached,boolean anyAbsent,boolean safe){
        Objects.requireNonNull(old);
        if(epoch<=old.lastEpoch())return new Transition(old,false);
        if(!old.active()){
            if(!ready||!safe||epoch<old.nextStart()||chosen==null||old.completed()>=AdventureProgress.MAX||old.aborted()>=AdventureProgress.MAX)
                return new Transition(old,false);
            return new Transition(new Mission(Phase.RALLY,chosen,epoch,epoch,old.nextStart(),old.completed(),old.observed(),
                old.aborted(),anyAbsent,false,old.journal()),false);
        }
        boolean abstractLeg=old.abstractLeg()||anyAbsent;
        boolean timeout=epoch-old.since()>=LEG_TIMEOUT;
        return switch(old.phase()){
            case RALLY -> {
                if(!safe||timeout&&!reached)yield finish(old,epoch,false,abstractLeg);
                if(reached)yield new Transition(move(old,Phase.OUTBOUND,epoch,abstractLeg,false),true);
                yield waiting(old,epoch,abstractLeg);
            }
            case OUTBOUND -> {
                if(!safe||timeout&&!reached)yield new Transition(move(old,Phase.RETURN,epoch,abstractLeg,false),false);
                if(reached)yield new Transition(move(old,Phase.SURVEY,epoch,abstractLeg,false),false);
                yield waiting(old,epoch,abstractLeg);
            }
            case SURVEY -> {
                if(!safe||timeout&&!reached)yield new Transition(move(old,Phase.RETURN,epoch,abstractLeg,false),false);
                if(reached)yield new Transition(move(old,Phase.RETURN,epoch,abstractLeg,true),false);
                yield waiting(old,epoch,abstractLeg);
            }
            // A blocked represented member is not teleported or counted as
            // returned after a timeout. Continue normal route retries.
            case RETURN -> reached?finish(old,epoch,old.surveyed(),abstractLeg):waiting(old,epoch,abstractLeg);
            default -> throw new IllegalStateException("Unexpected idle phase");
        };
    }
    private static Transition waiting(Mission old,long epoch,boolean abstractLeg){
        return new Transition(new Mission(old.phase(),old.gate(),epoch,old.since(),old.nextStart(),
            old.completed(),old.observed(),old.aborted(),abstractLeg,old.surveyed(),old.journal()),false);
    }
    private static Mission move(Mission old,Phase phase,long epoch,boolean abstractLeg,boolean surveyed){
        return new Mission(phase,old.gate(),epoch,epoch,old.nextStart(),old.completed(),old.observed(),old.aborted(),abstractLeg,surveyed,old.journal());
    }
    private static Transition finish(Mission old,long epoch,boolean completed,boolean abstractLeg){
        return new Transition(new Mission(Phase.IDLE,old.gate(),epoch,epoch,epoch+REST_EPOCHS,
            old.completed()+(completed?1:0),old.observed()+(completed&&!abstractLeg?1:0),old.aborted()+(completed?0:1),
            false,false,completed?old.journal().complete(old.gate(),!abstractLeg):old.journal()),false);
    }
    /** Separate spaced positions across the same gate lane. No stacking
     * every member at the same block or inventing follow teleportation. */
    public static Plan plan(Party party,Mission mission,UUID actor){
        int index=party.members().indexOf(actor);
        if(index<0||!mission.active())return null;
        int distance=switch(mission.phase()){case RALLY,RETURN->-16;case OUTBOUND->12;case SURVEY->24;default->throw new IllegalStateException();};
        var p=ScoutingTrip.gatePoint(party.floor(),mission.gate(),distance);
        int offset=2*index-(party.members().size()-1);
        boolean alongX=mission.gate()==Gate.EAST||mission.gate()==Gate.WEST;
        return new Plan(mission.phase()==Phase.RETURN?Activity.RETURN:Activity.EXPLORE,
            new Point(p.x()+(alongX?0:offset),p.z()+(alongX?offset:0)));
    }
    /** Navigation compatibility only. Never pass this synthetic route marker
     * to the individual hunt, mining, forestry, or reward ledgers. */
    public static ScoutingTrip.Trip navigation(Mission m){
        if(!m.active())return null;
        var phase=switch(m.phase()){case RALLY,OUTBOUND->ScoutingTrip.Phase.OUTBOUND;
            case SURVEY->ScoutingTrip.Phase.SURVEY;case RETURN->ScoutingTrip.Phase.RETURN;default->throw new IllegalStateException();};
        return new ScoutingTrip.Trip(phase,m.gate(),m.since(),m.nextStart(),0,0,0,m.abstractLeg(),m.surveyed());
    }
}
