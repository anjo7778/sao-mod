package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.NpcRoster.State;
import dev.anjo7778.sao.simulation.NpcRoster.Occupation;
import dev.anjo7778.sao.simulation.NpcRoster.Ambition;

/** Persistent voluntary local adventurer groups, not an automatic combat or
 * loot contract. Only an accepted reciprocal encounter may create/join one. */
public final class NpcPartyBook {
    public static final int CAPACITY=4,MAX_GROUPS_PER_FLOOR=256;
    public record Party(UUID id,long floor,long formedDay,long changedDay,List<UUID> members){
        public Party{
            Objects.requireNonNull(id);members=List.copyOf(members);
            if(!FloorLayout.supported(floor)||formedDay<0||changedDay<formedDay||members.size()<2
                ||members.size()>CAPACITY||new HashSet<>(members).size()!=members.size())
                throw new IllegalArgumentException("Invalid adventurer party");
        }
        public UUID leader(){return members.get(0);}
    }
    public enum Kind { NONE, FORMED, JOINED, LEFT, DISBANDED }
    public record Change(Kind kind,Party before,Party after,UUID actor,UUID counterpart){
        static Change none(){return new Change(Kind.NONE,null,null,null,null);}
    }
    private final NavigableMap<Long,LinkedHashMap<UUID,Party>> floors=new TreeMap<>();
    private final Map<UUID,Party> members=new HashMap<>(),identities=new HashMap<>();
    public Party party(UUID actor){return members.get(actor);}
    public List<Party> onFloor(long floor){
        var groups=floors.get(floor);return groups==null?List.of():List.copyOf(groups.values());
    }
    public int size(){return identities.size();}
    /** Only call with an already committed two-sided encounter and refreshed
     * states. Replays do not invent new encounters or extra memberships. */
    public Change encounter(State a,State b,NpcSocial.Encounter event){
        if(a==null||b==null||event==null)return Change.none();
        UUID x=a.profile().id(),y=b.profile().id();
        if(x.equals(y)||a.profile().occupation()!=Occupation.ADVENTURER||b.profile().occupation()!=Occupation.ADVENTURER
            ||a.profile().currentFloor()!=b.profile().currentFloor())return Change.none();
        long day=event.first().day(),floor=a.profile().currentFloor();
        if(!event.first().actor().equals(y)||!event.second().actor().equals(x)
            ||!event.first().eventId().equals(event.second().eventId())||event.second().day()!=day
            ||!a.memories().contains(event.first())||!b.memories().contains(event.second())
            ||event.first().type()!=(event.friendly()?AdventurerMind.EventType.CONVERSED:AdventurerMind.EventType.DISAGREED)
            ||event.first().type()!=event.second().type())return Change.none();
        Party px=party(x),py=party(y);
        if(px!=null&&px==py){
            if(!event.friendly()&&day>px.changedDay()&&Math.min(a.relationship(y).trust(),b.relationship(x).trust())<=42){
                // Prefer a dissatisfied non-leader leaving; leaders can also
                // leave, in which case the oldest remaining member succeeds.
                int ax=a.relationship(y).trust(),by=b.relationship(x).trust();
                UUID leaving=ax<by?x:by<ax?y:px.leader().equals(x)?y:x;
                return leave(leaving,day);
            }
            return Change.none();
        }
        if(!event.friendly()||!willing(a,b)||!willing(b,a))return Change.none();
        if(px==null&&py==null){
            if(onFloor(floor).size()>=MAX_GROUPS_PER_FLOOR||identities.containsKey(event.first().eventId()))return Change.none();
            UUID leader=leadership(a)>leadership(b)||leadership(a)==leadership(b)&&x.compareTo(y)<0?x:y;
            UUID follower=leader.equals(x)?y:x;
            Party next=new Party(event.first().eventId(),floor,day,day,List.of(leader,follower));
            insert(next);
            return new Change(Kind.FORMED,null,next,leader,follower);
        }
        // Only the existing leader can accept a new member. Members of two
        // separate parties never merge or change allegiance implicitly.
        if(px!=null&&py!=null)return Change.none();
        Party old=px==null?py:px;UUID existing=px==null?y:x,joiner=px==null?x:y;
        if(old.floor()!=floor||!old.leader().equals(existing)||old.members().size()>=CAPACITY||day<old.changedDay())return Change.none();
        var list=new ArrayList<>(old.members());list.add(joiner);
        Party next=new Party(old.id(),floor,old.formedDay(),day,list);
        replace(old,next);return new Change(Kind.JOINED,old,next,joiner,existing);
    }
    private static int leadership(State s){
        var p=s.profile();return p.personality().ambition()+p.personality().loyalty()/2+(p.ambition()==Ambition.LEADERSHIP?50:0);
    }
    /** Choice is independent for each NPC; low-sociability solo play stays
     * legitimate. Need, trust and personal goals all influence willingness. */
    private static boolean willing(State self,State other){
        var p=self.profile();var n=self.needs();var r=self.relationship(other.profile().id());
        int social=p.personality().sociability();
        int motivation=social+p.personality().loyalty()/3+(p.ambition()==Ambition.FRIENDSHIP||p.ambition()==Ambition.LEADERSHIP?20:0);
        return social>=40&&motivation>=65&&n.health()>=50&&n.supplies()>=20&&n.equipment()>=20
            &&r.trust()>=54&&r.friendship()>=6;
    }
    /** An individual departure never teleports or changes ownership. If the
     * last two separate, remove the group rather than invent a solo party. */
    public Change leave(UUID actor,long day){
        Party old=party(actor);if(old==null||day<old.changedDay())return Change.none();
        var list=new ArrayList<>(old.members());list.remove(actor);
        Party next=list.size()<2?null:new Party(old.id(),old.floor(),old.formedDay(),day,list);
        replace(old,next);
        return new Change(next==null?Kind.DISBANDED:Kind.LEFT,old,next,actor,null);
    }
    /** Strict loader, used only after the caller validates actual identities. */
    public void restore(Party p){insert(p);}
    private void insert(Party p){
        var existing=floors.get(p.floor());
        if(identities.containsKey(p.id())||p.members().stream().anyMatch(members::containsKey)
            ||existing!=null&&existing.size()>=MAX_GROUPS_PER_FLOOR)throw new IllegalArgumentException("Duplicate/overflow party membership");
        floors.computeIfAbsent(p.floor(),f->new LinkedHashMap<>()).put(p.id(),p);
        identities.put(p.id(),p);for(UUID id:p.members())members.put(id,p);
    }
    private void replace(Party old,Party next){
        var groups=floors.get(old.floor());groups.remove(old.id());
        if(groups.isEmpty())floors.remove(old.floor());
        identities.remove(old.id());old.members().forEach(members::remove);
        if(next!=null)insert(next);
    }
}
