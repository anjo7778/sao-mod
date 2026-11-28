package dev.anjo7778.sao.simulation;

import java.util.*;

/** Campaign extent is separate from the permanent physical address space.
 * A range declaration is not proof of finished gameplay content. */
public record FloorContentCatalog(List<Range> ranges) {
    public static final long BASE_END=1000;
    public static final int MAX_RANGES=4096;
    public static final Range BASE=new Range("sao:base",1,BASE_END);
    public record Range(String id,long first,long last) {
        public Range {
            if(id==null||id.length()>160||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                ||first<1||last<first||!FloorLayout.supported(last))
                throw new IllegalArgumentException("Invalid floor range "+id);
        }
    }
    public FloorContentCatalog {
        Objects.requireNonNull(ranges);
        if(ranges.isEmpty()||ranges.size()>MAX_RANGES)throw new IllegalArgumentException("Invalid floor range count");
        var sorted=new ArrayList<>(ranges);
        sorted.sort(Comparator.comparingLong(Range::first));
        if(!BASE.equals(sorted.getFirst()))throw new IllegalArgumentException("Base range must remain unchanged");
        var ids=new HashSet<String>();
        long next=1;
        for(var range:sorted){
            if(!ids.add(range.id())||range.first()!=next)
                throw new IllegalArgumentException("Duplicate, overlapping or missing floor range: "+range.id());
            next=range.last()+1;
        }
        ranges=List.copyOf(sorted);
    }
    public static FloorContentCatalog base(){return new FloorContentCatalog(List.of(BASE));}
    public long lastFloor(){return ranges.getLast().last();}
    public void requireExtensionOf(FloorContentCatalog previous){
        Objects.requireNonNull(previous);
        if(ranges.size()<previous.ranges.size()||!ranges.subList(0,previous.ranges.size()).equals(previous.ranges))
            throw new IllegalArgumentException("Installed floor ranges cannot be removed, renamed or replaced in an existing save. Restore the original expansion packs.");
    }
}
