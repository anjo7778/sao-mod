package dev.anjo7778.sao.simulation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Pure, bounded weapon-tree rules. XP is supplied by the authoritative progression store;
 * this class never awards XP, performs an attack, or mutates a native combat action. */
public final class WeaponMasteryTree {
    public static final String VERSION="1";
    public static final String RESOURCE="/data/sao/mastery/sword.properties";
    public static final int MAX_SAVED_NODES=128,MAX_RANK=16,MAX_COST=64;
    public static final long MAX_SPENT=(long)MAX_SAVED_NODES*MAX_RANK*MAX_COST;
    public static final double MAX_DAMAGE_BONUS=.16;
    private static final int MAX_CATALOG_BYTES=65_536;
    private static final Pattern ID=Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern ALIAS=Pattern.compile("[a-z][a-z0-9_]{0,31}");

    public enum Condition {
        ALWAYS,HEALTHY,WOUNDED;
        public boolean applies(double healthFraction){
            return switch(this){case ALWAYS->true;case HEALTHY->healthFraction>=.75;case WOUNDED->healthFraction<=.35;};
        }
    }
    public record Node(String id,String title,String description,int column,int row,int maxRank,int minMastery,
                       int cost,Map<String,Integer> prerequisites,Condition condition,double damagePerRank){
        public Node {
            requireId(id);
            if(title==null||title.isBlank()||title.length()>64||description==null||description.isBlank()||description.length()>256
                ||column<0||column>8||row<0||row>32||maxRank<1||maxRank>MAX_RANK||minMastery<2||minMastery>1_000_000
                ||cost<1||cost>MAX_COST||condition==null||!Double.isFinite(damagePerRank)||damagePerRank<0||damagePerRank>MAX_DAMAGE_BONUS)
                throw new IllegalArgumentException("Invalid mastery node: "+id);
            prerequisites=copyRanks(prerequisites);
            if(prerequisites.containsKey(id))throw new IllegalArgumentException("Self prerequisite: "+id);
        }
    }
    /** Definition order is stable for layout; IDs, not order, identify persisted purchases. */
    public static final class Catalog {
        private final String version;
        private final List<Node> nodes;
        private final Map<String,Node> byId;
        public Catalog(String version,List<Node> nodes){
            if(!VERSION.equals(version)||nodes==null||nodes.isEmpty()||nodes.size()>MAX_SAVED_NODES)
                throw new IllegalArgumentException("Invalid mastery catalog");
            var index=new LinkedHashMap<String,Node>();var positions=new HashSet<String>();
            double always=0,healthy=0,wounded=0;
            for(Node node:nodes){
                if(node==null||index.putIfAbsent(node.id(),node)!=null)throw new IllegalArgumentException("Duplicate mastery node");
                if(!positions.add(node.column()+":"+node.row()))throw new IllegalArgumentException("Duplicate mastery layout position");
                double total=node.maxRank()*node.damagePerRank();
                switch(node.condition()){case ALWAYS->always+=total;case HEALTHY->healthy+=total;case WOUNDED->wounded+=total;}
            }
            if(always+Math.max(healthy,wounded)>MAX_DAMAGE_BONUS+1.0e-9)
                throw new IllegalArgumentException("Mastery damage exceeds the accepted bound");
            for(Node node:nodes)for(var requirement:node.prerequisites().entrySet()){
                var parent=index.get(requirement.getKey());
                if(parent==null||requirement.getValue()>parent.maxRank())throw new IllegalArgumentException("Invalid mastery prerequisite");
            }
            var visited=new HashSet<String>();var visiting=new HashSet<String>();
            for(String id:index.keySet())visit(id,index,visited,visiting);
            this.version=version;this.nodes=List.copyOf(nodes);this.byId=Collections.unmodifiableMap(index);
        }
        public String version(){return version;}
        public List<Node> nodes(){return nodes;}
        public Node node(String id){return byId.get(id);}
        private static void visit(String id,Map<String,Node> nodes,Set<String> visited,Set<String> visiting){
            if(visited.contains(id))return;
            if(!visiting.add(id))throw new IllegalArgumentException("Cyclic mastery prerequisites");
            for(String parent:nodes.get(id).prerequisites().keySet())visit(parent,nodes,visited,visiting);
            visiting.remove(id);visited.add(id);
        }
    }
    /** Unknown namespaced IDs remain stored and inert. Their already-spent budget is retained. */
    public record Allocation(long revision,long spent,Map<String,Integer> ranks){
        public Allocation {
            if(revision<0||spent<0||spent>MAX_SPENT)throw new IllegalArgumentException("Invalid mastery allocation counters");
            ranks=copyRanks(ranks);
        }
        public int rank(String nodeId){return ranks.getOrDefault(nodeId,0);}
    }
    public enum Status { PURCHASED,STALE,UNKNOWN_NODE,MAX_RANK,MASTERY_REQUIRED,PREREQUISITE,NO_POINTS,INVALID_STATE }
    public record Purchase(Allocation allocation,Status status){
        public Purchase{Objects.requireNonNull(allocation);Objects.requireNonNull(status);}
        public boolean successful(){return status==Status.PURCHASED;}
    }
    public static final Allocation EMPTY=new Allocation(0,0,Map.of());
    private static final Catalog CATALOG=readBundled();
    private WeaponMasteryTree(){}

    public static Catalog catalog(){return CATALOG;}
    public static List<Node> nodes(){return CATALOG.nodes();}
    public static Node node(String id){return CATALOG.node(id);}
    public static long earnedPoints(long masteryLevel){return masteryLevel<=1?0:masteryLevel-1;}
    public static long availablePoints(Allocation allocation,long masteryLevel){
        return valid(allocation,masteryLevel)?earnedPoints(masteryLevel)-allocation.spent():0;
    }
    /** Structural decoding alone never enables an impossible, underfunded or unsupported effect. */
    public static boolean valid(Allocation allocation,long masteryLevel){
        if(allocation==null||masteryLevel<1||allocation.spent()>earnedPoints(masteryLevel))return false;
        long knownCost=0,unknownRanks=0,totalRanks=0;
        for(var entry:allocation.ranks().entrySet()){
            int rank=entry.getValue();totalRanks+=rank;
            Node node=node(entry.getKey());
            if(node==null){unknownRanks+=rank;continue;}
            if(rank>node.maxRank()||masteryLevel<node.minMastery())return false;
            for(var requirement:node.prerequisites().entrySet())if(allocation.rank(requirement.getKey())<requirement.getValue())return false;
            knownCost+=(long)rank*node.cost();
        }
        if(allocation.revision()<totalRanks||allocation.spent()<knownCost)return false;
        long reserved=allocation.spent()-knownCost;
        return unknownRanks==0?reserved==0:reserved>=unknownRanks&&reserved<=unknownRanks*MAX_COST;
    }
    public static Status eligibility(Allocation allocation,long masteryLevel,String nodeId){
        if(!valid(allocation,masteryLevel)||allocation.revision()==Long.MAX_VALUE)return Status.INVALID_STATE;
        var node=node(nodeId);
        if(node==null)return Status.UNKNOWN_NODE;
        if(allocation.rank(nodeId)>=node.maxRank())return Status.MAX_RANK;
        if(allocation.ranks().size()==MAX_SAVED_NODES&&!allocation.ranks().containsKey(nodeId)
            ||allocation.spent()>MAX_SPENT-node.cost())return Status.INVALID_STATE;
        if(masteryLevel<node.minMastery())return Status.MASTERY_REQUIRED;
        for(var requirement:node.prerequisites().entrySet())if(allocation.rank(requirement.getKey())<requirement.getValue())return Status.PREREQUISITE;
        if(availablePoints(allocation,masteryLevel)<node.cost())return Status.NO_POINTS;
        return Status.PURCHASED;
    }
    public static Purchase purchase(Allocation before,long masteryLevel,long expectedRevision,String nodeId){
        Objects.requireNonNull(before);
        if(expectedRevision!=before.revision())return new Purchase(before,Status.STALE);
        Status status=eligibility(before,masteryLevel,nodeId);
        if(status!=Status.PURCHASED)return new Purchase(before,status);
        var ranks=new TreeMap<>(before.ranks());ranks.merge(nodeId,1,Integer::sum);
        var after=new Allocation(before.revision()+1,before.spent()+node(nodeId).cost(),ranks);
        if(!valid(after,masteryLevel))throw new IllegalStateException("Mastery purchase invariant");
        return new Purchase(after,Status.PURCHASED);
    }
    /** Fractional bonus only; the native backend remains responsible for the actual damage delivery. */
    public static double bonus(Allocation allocation,long masteryLevel,double healthFraction){
        if(!valid(allocation,masteryLevel)||!Double.isFinite(healthFraction)||healthFraction<=0||healthFraction>1)return 0;
        double total=0;
        for(Node node:nodes())if(node.condition().applies(healthFraction))total+=allocation.rank(node.id())*node.damagePerRank();
        return Math.max(0,Math.min(MAX_DAMAGE_BONUS,total));
    }
    private static Map<String,Integer> copyRanks(Map<String,Integer> source){
        if(source==null||source.size()>MAX_SAVED_NODES)throw new IllegalArgumentException("Invalid mastery rank map");
        var out=new TreeMap<String,Integer>();
        for(var entry:source.entrySet()){
            requireId(entry.getKey());Integer rank=entry.getValue();
            if(rank==null||rank<1||rank>MAX_RANK)throw new IllegalArgumentException("Invalid mastery rank");
            out.put(entry.getKey(),rank);
        }
        return Collections.unmodifiableMap(out);
    }
    private static void requireId(String id){
        if(id==null||id.length()>160||!ID.matcher(id).matches())throw new IllegalArgumentException("Invalid mastery ID");
    }
    private static Catalog readBundled(){
        try(var input=WeaponMasteryTree.class.getResourceAsStream(RESOURCE)){
            if(input==null)throw new IllegalStateException("Missing mastery catalog "+RESOURCE);
            return parse(input);
        }catch(IOException ex){throw new IllegalStateException("Could not read mastery catalog",ex);}
    }
    /** UTF-8 bundled catalog reader, also used by regression checks. Does not close the caller's stream. */
    public static Catalog parse(InputStream input){
        Objects.requireNonNull(input);
        try{
            byte[] bytes=input.readNBytes(MAX_CATALOG_BYTES+1);
            if(bytes.length>MAX_CATALOG_BYTES)throw new IllegalArgumentException("Oversized mastery catalog");
            var properties=new Properties(){
                @Override public synchronized Object put(Object key,Object value){
                    if(containsKey(key))throw new IllegalArgumentException("Duplicate mastery property: "+key);
                    return super.put(key,value);
                }
            };
            properties.load(new InputStreamReader(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8));
            var allowed=new HashSet<String>(List.of("version","nodes"));
            String version=required(properties,"version");
            String[] aliases=required(properties,"nodes").split(",",-1);
            if(aliases.length>MAX_SAVED_NODES)throw new IllegalArgumentException("Too many mastery nodes");
            var seenAliases=new HashSet<String>();var nodes=new ArrayList<Node>();
            for(String token:aliases){
                String alias=token.trim();
                if(!ALIAS.matcher(alias).matches()||!seenAliases.add(alias))throw new IllegalArgumentException("Invalid or duplicate mastery alias");
                var values=new HashMap<String,String>();
                for(String field:List.of("id","title","description","column","row","maxRank","minMastery","cost","requires","condition","damagePerRank")){
                    String key=alias+"."+field;allowed.add(key);
                    if(!properties.containsKey(key))throw new IllegalArgumentException("Missing mastery property: "+key);
                    values.put(field,properties.getProperty(key).trim());
                }
                var prerequisites=new LinkedHashMap<String,Integer>();
                if(!values.get("requires").isEmpty())for(String pair:values.get("requires").split(",",-1)){
                    String[] parts=pair.trim().split("@",-1);
                    if(parts.length!=2||prerequisites.putIfAbsent(parts[0],Integer.parseInt(parts[1]))!=null)
                        throw new IllegalArgumentException("Invalid or duplicate mastery prerequisite");
                }
                nodes.add(new Node(values.get("id"),values.get("title"),values.get("description"),
                    Integer.parseInt(values.get("column")),Integer.parseInt(values.get("row")),Integer.parseInt(values.get("maxRank")),
                    Integer.parseInt(values.get("minMastery")),Integer.parseInt(values.get("cost")),prerequisites,
                    Condition.valueOf(values.get("condition")),Double.parseDouble(values.get("damagePerRank"))));
            }
            if(!allowed.equals(properties.stringPropertyNames()))throw new IllegalArgumentException("Unknown mastery property");
            return new Catalog(version,nodes);
        }catch(IOException ex){throw new IllegalArgumentException("Unreadable mastery catalog",ex);}
    }
    private static String required(Properties properties,String key){
        String value=properties.getProperty(key);
        if(value==null||value.isBlank())throw new IllegalArgumentException("Missing mastery property: "+key);
        return value.trim();
    }
}
