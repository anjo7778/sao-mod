package dev.anjo7778.sao.simulation;

import java.util.*;

/** Classifies the pinned stock leggings/boots, whose Epic Fight asset may
 * expose one noGroups part for multiple disconnected cuboids. Classification
 * is by shared POSITION indices, not the sign of each vertex. This keeps
 * overlapping inside faces of a leg on the same deformation frame. */
public final class StudioArmorTopology {
    public enum Region {TORSO,RIGHT_LEG,LEFT_LEG}
    private StudioArmorTopology(){}
    private static int root(int[] parents,int i){
        while(parents[i]!=i){parents[i]=parents[parents[i]];i=parents[i];}
        return i;
    }
    private static void join(int[] p,int a,int b){p[root(p,a)]=root(p,b);}
    private static final class Bounds{
        float x0=Float.POSITIVE_INFINITY,x1=-x0,y0=x0,y1=-x0,z0=x0,z1=-x0;
        void add(float[] xyz,int i){
            float x=xyz[i*3],y=xyz[i*3+1],z=xyz[i*3+2];
            if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z))throw new IllegalArgumentException("Invalid armor position");
            x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);z0=Math.min(z0,z);z1=Math.max(z1,z);
        }
        Region classify(boolean boots){
            float cx=(x0+x1)/2;
            if(z1-z0<.18f||z1-z0>.42f||Math.abs((z0+z1)/2)>.10f)throw new IllegalArgumentException("Unsupported armor depth");
            if(!boots&&Math.abs(cx)<.04f&&x1-x0>.40f&&x1-x0<.70f&&y0>.64f&&y0<.87f&&y1>1.40f&&y1<1.65f)return Region.TORSO;
            if(Math.abs(cx)>.075f&&Math.abs(cx)<.20f&&x1-x0>.18f&&x1-x0<.40f&&y0>-.16f&&y0<.10f&&y1>.63f&&y1<.90f)
                return cx>0?Region.RIGHT_LEG:Region.LEFT_LEG;
            throw new IllegalArgumentException("Unsupported stock armor component");
        }
    }
    public static List<Region> classify(float[] positions,int[] indices,boolean boots){
        if(positions==null||positions.length==0||positions.length%3!=0||positions.length>120000||
            indices==null||indices.length==0||indices.length%3!=0||indices.length>60000)throw new IllegalArgumentException("Armor topology budget");
        int n=positions.length/3;int[] p=new int[n];boolean[] used=new boolean[n];
        for(int i=0;i<n;i++)p[i]=i;
        for(int k=0;k<indices.length;k+=3){
            for(int j=0;j<3;j++){int i=indices[k+j];if(i<0||i>=n)throw new IllegalArgumentException("Armor position index");used[i]=true;}
            join(p,indices[k],indices[k+1]);join(p,indices[k],indices[k+2]);
        }
        Map<Integer,Bounds> groups=new HashMap<>();
        for(int i=0;i<n;i++)if(used[i])groups.computeIfAbsent(root(p,i),k->new Bounds()).add(positions,i);
        Map<Integer,Region> regions=new HashMap<>();EnumSet<Region> unique=EnumSet.noneOf(Region.class);
        for(var e:groups.entrySet()){
            Region r=e.getValue().classify(boots);
            if(!unique.add(r))throw new IllegalArgumentException("Repeated armor component");
            regions.put(e.getKey(),r);
        }
        var expected=boots?EnumSet.of(Region.RIGHT_LEG,Region.LEFT_LEG):EnumSet.allOf(Region.class);
        if(!unique.equals(expected))throw new IllegalArgumentException("Missing stock armor component");
        List<Region> out=new ArrayList<>(indices.length/3);
        for(int i=0;i<indices.length;i+=3)out.add(regions.get(root(p,indices[i])));
        return List.copyOf(out);
    }
}
