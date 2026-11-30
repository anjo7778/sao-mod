package dev.anjo7778.sao.simulation;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.*;

/** Regression checks for the saved budget/transaction boundary and the actual bundled catalog. */
public final class WeaponMasteryTreeChecks {
    private static final String ROOT="sao:sword_fundamentals",EDGE="sao:sword_edge",STEADY="sao:sword_steady",
        RESOLVE="sao:sword_resolve",MASTER="sao:sword_master";
    private static int checks;
    private static void require(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
    private static void near(double actual,double expected,String message){require(Math.abs(actual-expected)<1.0e-9,message+": "+actual);}
    private static void rejects(Runnable action,String message){
        boolean rejected=false;try{action.run();}catch(IllegalArgumentException|UnsupportedOperationException expected){rejected=true;}
        require(rejected,message);
    }
    private static Allocation buy(Allocation before,long mastery,String id){
        var purchase=WeaponMasteryTree.purchase(before,mastery,before.revision(),id);
        require(purchase.successful(),"Expected purchase "+id+", got "+purchase.status());
        require(purchase.allocation().revision()==before.revision()+1,"Exactly one transaction revision");
        require(purchase.allocation().spent()==before.spent()+WeaponMasteryTree.node(id).cost(),"Exactly one point charge");
        return purchase.allocation();
    }
    private static void denied(Allocation before,long mastery,long revision,String id,Status status){
        var result=WeaponMasteryTree.purchase(before,mastery,revision,id);
        require(result.status()==status,"Expected "+status+", got "+result.status());
        require(result.allocation()==before,"Denied purchase preserves the exact prior allocation");
    }
    private static Catalog parse(String value){return WeaponMasteryTree.parse(new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8)));}
    public static void main(String[] args) throws Exception {
        String source;
        try(var input=WeaponMasteryTreeChecks.class.getResourceAsStream(WeaponMasteryTree.RESOURCE)){
            if(input==null)throw new AssertionError("Bundled sword catalog missing from verification classpath");
            source=new String(input.readAllBytes(),StandardCharsets.UTF_8);
        }
        catalog(source);transactions();conditions();corruption();unknownNodes();numericBoundaries();
        System.out.println("SAO_WEAPON_MASTERY_RULES_PASS checks="+checks+" catalog=5 replay=true conditions=true unknown_ids_retained=true");
    }
    private static void catalog(String source){
        var catalog=parse(source);
        require(catalog.nodes().size()==5,"Actual bundled five-node tree");
        require(catalog.version().equals(WeaponMasteryTree.VERSION),"Catalog version contract");
        require(catalog.node(ROOT).maxRank()==1&&catalog.node(MASTER).cost()==2,"Authored rank and point costs");
        require(catalog.node(STEADY).condition()==Condition.HEALTHY&&catalog.node(RESOLVE).condition()==Condition.WOUNDED,"Authored contextual branches");
        rejects(()->catalog.nodes().add(catalog.node(ROOT)),"Catalog list immutable");
        rejects(()->catalog.node(MASTER).prerequisites().put(ROOT,1),"Catalog prerequisites immutable");
        rejects(()->parse(source+"\nversion=1\n"),"Duplicate property is rejected rather than overwritten");
        rejects(()->parse(source.replace("nodes=fundamentals,steady,edge,resolve,master","nodes=fundamentals,steady,edge,resolve,master,edge")),"Duplicate aliases rejected");
        rejects(()->parse(source.replace("edge.id=sao:sword_edge","edge.id=sao:sword_fundamentals")),"Duplicate stable node IDs rejected");
        rejects(()->parse(source.replace("master.requires=sao:sword_edge@2","master.requires=sao:absent@1")),"Missing prerequisites rejected");
        rejects(()->parse(source.replace("master.requires=sao:sword_edge@2","master.requires=sao:sword_edge@3")),"Impossible prerequisite rank rejected");
        rejects(()->parse(source.replace("fundamentals.requires=","fundamentals.requires=sao:sword_master@1")),"Multi-node cycles rejected");
        rejects(()->parse(source.replace("edge.cost=1","edge.cost=0")),"Zero node cost rejected");
        rejects(()->parse(source.replace("edge.maxRank=2","edge.maxRank=17")),"Unbounded ranks rejected");
        rejects(()->parse(source.replace("edge.damagePerRank=0.02","edge.damagePerRank=NaN")),"Nonfinite damage rejected");
        rejects(()->parse(source.replace("edge.damagePerRank=0.02","edge.damagePerRank=0.15")),"Combined damage cap enforced");
        rejects(()->parse(source.replace("edge.column=1","edge.column=0")),"Overlapping authored nodes rejected");
        rejects(()->parse(source+"\nedge.typo=true\n"),"Unknown property rejected");
        rejects(()->parse(source.replace("version=1","version=2")),"Unknown catalog revision rejected");
        rejects(()->parse(source+"#"+"x".repeat(70_000)),"Oversized catalog rejected");
    }
    private static void transactions(){
        var initial=WeaponMasteryTree.EMPTY;
        require(WeaponMasteryTree.earnedPoints(1)==0&&WeaponMasteryTree.earnedPoints(2)==1,"Points derive from earned mastery");
        require(WeaponMasteryTree.valid(initial,1)&&WeaponMasteryTree.availablePoints(initial,1)==0,"New character starts without free points");
        denied(initial,1,0,ROOT,Status.MASTERY_REQUIRED);
        denied(initial,3,0,EDGE,Status.PREREQUISITE);
        denied(initial,10,0,"sao:does_not_exist",Status.UNKNOWN_NODE);
        var root=buy(initial,2,ROOT);
        require(WeaponMasteryTree.availablePoints(root,2)==0,"Rank purchase spends earned allowance");
        denied(root,2,0,ROOT,Status.STALE);
        denied(root,3,0,EDGE,Status.STALE);
        denied(root,2,root.revision(),ROOT,Status.MAX_RANK);
        denied(root,2,root.revision(),EDGE,Status.MASTERY_REQUIRED);
        var edge=buy(root,3,EDGE);
        denied(edge,3,edge.revision(),EDGE,Status.NO_POINTS);
        denied(edge,4,root.revision(),EDGE,Status.STALE);
        var edge2=buy(edge,4,EDGE);
        denied(edge2,7,edge2.revision(),MASTER,Status.MASTERY_REQUIRED);
        var capstone=buy(edge2,8,MASTER);
        require(capstone.spent()==5&&capstone.revision()==4,"Rank and point counts are distinct for the two-point capstone");
        require(initial.equals(WeaponMasteryTree.EMPTY)&&initial.ranks().isEmpty(),"Purchases never mutate the previous snapshot");
        require(WeaponMasteryTree.availablePoints(capstone,9)==3,"Later mastery adds allowance without minting a saved grant");
        require(WeaponMasteryTree.availablePoints(capstone,9)==3,"Repeated login calculation cannot award duplicate points");
    }
    private static void conditions(){
        var full=WeaponMasteryTree.EMPTY;
        for(String id:List.of(ROOT,EDGE,EDGE,STEADY,STEADY,RESOLVE,RESOLVE,MASTER))full=buy(full,10,id);
        require(full.spent()==9&&full.revision()==8&&WeaponMasteryTree.availablePoints(full,10)==0,"Full tree has bounded exact cost");
        near(WeaponMasteryTree.bonus(full,10,1),.14,"Healthy branch applies");
        near(WeaponMasteryTree.bonus(full,10,.75),.14,"Healthy boundary inclusive");
        near(WeaponMasteryTree.bonus(full,10,.74999),.10,"Healthy branch removed below threshold");
        near(WeaponMasteryTree.bonus(full,10,.35),.16,"Wounded branch inclusive and cap respected");
        near(WeaponMasteryTree.bonus(full,10,.35001),.10,"Wounded branch removed above threshold");
        near(WeaponMasteryTree.bonus(full,10,.01),.16,"Wounded benefit remains bounded");
        near(WeaponMasteryTree.bonus(full,10,0),0,"Dead actor has no active benefit");
        near(WeaponMasteryTree.bonus(full,10,-.5),0,"Negative health fraction rejected");
        near(WeaponMasteryTree.bonus(full,10,1.001),0,"Out-of-range health fraction rejected");
        near(WeaponMasteryTree.bonus(full,10,Double.NaN),0,"Nonfinite health fraction rejected");
        near(WeaponMasteryTree.bonus(full,9,1),0,"Underfunded saved tree is inactive");
        near(WeaponMasteryTree.bonus(WeaponMasteryTree.EMPTY,10,1),0,"No allocated rank means no benefit");
    }
    private static void corruption(){
        for(var state:List.of(new Allocation(1,0,Map.of(ROOT,1)),new Allocation(1,2,Map.of(ROOT,1)),
            new Allocation(0,1,Map.of(ROOT,1)),new Allocation(2,2,Map.of(ROOT,2)),new Allocation(1,1,Map.of(EDGE,1)))){
            require(!WeaponMasteryTree.valid(state,10),"Impossible saved state is rejected");
            near(WeaponMasteryTree.bonus(state,10,1),0,"Impossible state cannot apply damage");
            denied(state,10,state.revision(),STEADY,Status.INVALID_STATE);
        }
        var mutable=new HashMap<String,Integer>();mutable.put(ROOT,1);var snapshot=new Allocation(1,1,mutable);
        mutable.put(ROOT,2);
        require(snapshot.rank(ROOT)==1,"Allocation defensively copies caller-owned maps");
        rejects(()->snapshot.ranks().put(EDGE,1),"Allocation rank view immutable");
        rejects(()->new Allocation(-1,0,Map.of()),"Negative revision rejected");
        rejects(()->new Allocation(0,-1,Map.of()),"Negative spent budget rejected");
        rejects(()->new Allocation(1,WeaponMasteryTree.MAX_SPENT+1,Map.of(ROOT,1)),"Oversized spent budget rejected");
        rejects(()->new Allocation(1,1,Map.of("not_namespaced",1)),"Malformed persisted ID rejected");
        rejects(()->new Allocation(1,1,Map.of(ROOT,0)),"Zero ranks are not stored");
        rejects(()->new Allocation(1,1,Map.of(ROOT,17)),"Persisted rank bound enforced");
        var many=new HashMap<String,Integer>();for(int i=0;i<129;i++)many.put("sao:future_"+i,1);
        rejects(()->new Allocation(129,129,many),"Saved node map stays bounded");
    }
    private static void unknownNodes(){
        var retired=new Allocation(3,5,Map.of(ROOT,1,"sao:future_removed",2));
        require(WeaponMasteryTree.valid(retired,10),"Unknown stable ID retained with reserved spent budget");
        near(WeaponMasteryTree.bonus(retired,10,1),.03,"Unknown node cannot invent an effect");
        require(WeaponMasteryTree.availablePoints(retired,10)==4,"Removed node's cost remains spent");
        var next=buy(retired,10,EDGE);
        require(next.rank("sao:future_removed")==2&&next.spent()==6,"Purchasing a known node preserves removed records and their budget");
        denied(next,10,next.revision(),"sao:future_removed",Status.UNKNOWN_NODE);
        require(!WeaponMasteryTree.valid(new Allocation(1,0,Map.of("sao:removed",1)),10),"Unknown rank does not release free budget");
        require(!WeaponMasteryTree.valid(new Allocation(1,65,Map.of("sao:removed",1)),100),"Unknown rank reserved cost stays bounded");
    }
    private static void numericBoundaries(){
        require(WeaponMasteryTree.earnedPoints(Long.MAX_VALUE)==Long.MAX_VALUE-1,"Maximum mastery point derivation does not overflow");
        var crowded=new HashMap<String,Integer>();
        for(int i=0;i<WeaponMasteryTree.MAX_SAVED_NODES;i++)crowded.put("sao:retired_"+i,1);
        var fullStorage=new Allocation(128,128,crowded);
        require(WeaponMasteryTree.valid(fullStorage,1000),"A full but bounded retained catalog is valid");
        denied(fullStorage,1000,128,ROOT,Status.INVALID_STATE);
        crowded.replaceAll((id,rank)->WeaponMasteryTree.MAX_RANK);
        var fullBudget=new Allocation(2048,WeaponMasteryTree.MAX_SPENT,crowded);
        require(WeaponMasteryTree.valid(fullBudget,Long.MAX_VALUE),"Maximum bounded historical cost remains readable");
        denied(fullBudget,Long.MAX_VALUE,2048,ROOT,Status.INVALID_STATE);
        crowded.clear();
        for(int i=0;i<126;i++)crowded.put("sao:retired_"+i,1);
        crowded.put(ROOT,1);crowded.put(EDGE,1);
        var existing=buy(new Allocation(128,128,crowded),1000,EDGE);
        require(existing.ranks().size()==128&&existing.rank(EDGE)==2,"A full map can still upgrade an existing node safely");
        var exhausted=new Allocation(Long.MAX_VALUE,0,Map.of());
        denied(exhausted,10,Long.MAX_VALUE,ROOT,Status.INVALID_STATE);
        denied(WeaponMasteryTree.EMPTY,10,-1,ROOT,Status.STALE);
        require(WeaponMasteryTree.availablePoints(null,10)==0&&!WeaponMasteryTree.valid(null,10),"Missing state grants nothing");
        near(WeaponMasteryTree.bonus(null,10,1),0,"Missing state has no native damage effect");
    }
}
