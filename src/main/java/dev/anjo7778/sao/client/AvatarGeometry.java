package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Small original tapered meshes, anchored to the active animation rig.
 * Models are immutable, built once; HD base skin UVs are never modified.
 * Geometry is cosmetic, never changes hitboxes or animation ownership. */
public final class AvatarGeometry {
    private static final ResourceLocation SURFACE=ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final EnumMap<Hair,List<Quad>> HAIR=new EnumMap<>(Hair.class);
    private static final EnumMap<Ancestry,List<Quad>> HEAD=new EnumMap<>(Ancestry.class);
    private static final EnumMap<Ancestry,List<Quad>> TAIL=new EnumMap<>(Ancestry.class);
    private static final EnumMap<Outfit,List<Quad>> OUTFIT=new EnumMap<>(Outfit.class);
    private static final List<Quad> WINGS;
    private record Point(float x,float y,float z){}
    private record Quad(Point[] p,float nx,float ny,float nz,int accent,float shade){}
    private static int nativeFrames,epicFrames,scaleFrames;
    private static int epicLayerDepth;
    private AvatarGeometry(){}
    public static int nativeFrames(){return nativeFrames;}
    public static int epicFrames(){return epicFrames;}
    public static int scaleFrames(){return scaleFrames;}
    public static boolean insideEpicLayers(){return epicLayerDepth>0;}
    public static void beginEpicLayers(){epicLayerDepth++;}
    public static void endEpicLayers(){epicLayerDepth=Math.max(0,epicLayerDepth-1);}
    public static void noteNative(){nativeFrames++;}
    public static void noteEpic(){epicFrames++;}

    public static void scale(LivingEntity actor,PoseStack pose){
        var b=AvatarLooks.forActor(actor).body();
        if(b!=Body.STANDARD){pose.scale(b.width,b.height,b.depth);scaleFrames++;}
    }
    private static final class Builder {
        final List<Quad> quads=new ArrayList<>();
        Builder box(float x0,float y0,float z0,float x1,float y1,float z1,int accent){
            return taper((x0+x1)/2,y0,(z0+z1)/2,(x1-x0)/2,(z1-z0)/2,
                (x0+x1)/2,y1,(z0+z1)/2,(x1-x0)/2,(z1-z0)/2,accent);
        }
        Builder taper(float x0,float y0,float z0,float w0,float d0,float x1,float y1,float z1,float w1,float d1,int accent){
            Point[] p={new Point(x0-w0,y0,z0-d0),new Point(x0-w0,y0,z0+d0),new Point(x0+w0,y0,z0+d0),new Point(x0+w0,y0,z0-d0),
                new Point(x1-w1,y1,z1-d1),new Point(x1-w1,y1,z1+d1),new Point(x1+w1,y1,z1+d1),new Point(x1+w1,y1,z1-d1)};
            int[][] faces={{0,1,2,3},{7,6,5,4},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}};
            float cx=(x0+x1)/2,cy=(y0+y1)/2,cz=(z0+z1)/2;
            for(int[] f:faces){
                Point a=p[f[0]],b=p[f[1]],c=p[f[2]],d=p[f[3]];
                float ux=b.x-a.x,uy=b.y-a.y,uz=b.z-a.z,vx=c.x-a.x,vy=c.y-a.y,vz=c.z-a.z;
                float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
                float n=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
                if(n<.0001f)continue;
                nx/=n;ny/=n;nz/=n;
                if(nx*((a.x+b.x+c.x+d.x)/4-cx)+ny*((a.y+b.y+c.y+d.y)/4-cy)+nz*((a.z+b.z+c.z+d.z)/4-cz)<0){
                    nx=-nx;ny=-ny;nz=-nz;Point t=b;b=d;d=t;
                }
                float shade=.79f+Math.max(0,-ny)*.17f+Math.max(0,-nz)*.04f;
                quads.add(new Quad(new Point[]{a,b,c,d},nx,ny,nz,accent,shade));
            }
            return this;
        }
        List<Quad> build(){return List.copyOf(quads);}
    }
    private static List<Quad> hair(Hair h){
        if(h==Hair.SKIN)return List.of();
        var b=new Builder();
        // Thin crown shell, individual locks with tapered ends and intentional
        // openings around the original face rather than covering the HD eyes.
        b.taper(0,-9.3f,.1f,3.4f,3.55f,0,-7.85f,.25f,4.35f,4.35f,0);
        for(int side:new int[]{-1,1}){
            b.taper(side*3.95f,-7.7f,.5f,.65f,3.35f,side*4.0f,h==Hair.LONG?4:-1.7f,1.2f,.45f,1.7f,0);
            b.taper(side*2.5f,-8.4f,-3.9f,1.35f,.40f,side*3.3f,-5.7f,-4.25f,.18f,.33f,0);
        }
        b.taper(0,-7.8f,3.85f,3.8f,.65f,0,h==Hair.LONG?5:-1.6f,4.55f,h==Hair.LONG?2.65f:3.3f,.5f,0);
        if(h==Hair.LONG){
            for(int i=-2;i<=2;i++)b.taper(i*1.3f,-3.5f,4.1f,.78f,.7f,i*1.4f,7+Math.abs(i),4.9f,.25f,.3f,0);
        }
        if(h==Hair.SPIKED){
            for(int i=-2;i<=2;i++)b.taper(i*1.45f,-8.55f,.45f,1.02f,2.2f,i*1.35f+.85f,-12.2f+Math.abs(i)*.55f,1.7f,.12f,.25f,0);
        }
        if(h==Hair.PONYTAIL){
            b.taper(0,-5.8f,4.25f,1.7f,.8f,0,-3.1f,5.9f,1.35f,1.4f,0)
             .box(-1.5f,-4,4.7f,1.5f,-3.25f,6.8f,1)
             .taper(0,-3.4f,6,1.35f,1.5f,0,7.2f,6.9f,.3f,.6f,0);
        }
        return b.build();
    }
    private static List<Quad> ears(Ancestry a){
        if(a==Ancestry.HUMAN)return List.of();
        var b=new Builder();
        if(a==Ancestry.LION){
            b.taper(0,-7,1.25f,4.5f,3.2f,0,1.8f,1.7f,4.75f,2.8f,0);
        }
        for(int side:new int[]{-1,1}){
            float x=side*2.75f;
            switch(a){
                case RABBIT->{
                    b.taper(x,-8,0,1.15f,.75f,x+side*.4f,-16.6f,.6f,.62f,.48f,0);
                    b.taper(x,-9,-.61f,.64f,.18f,x+side*.37f,-15.75f,.15f,.33f,.10f,1);
                }
                case BEAR,LION->{
                    b.taper(x,-8,0,1.5f,.9f,x+side*.6f,-10.4f,.35f,1.15f,.68f,0);
                    b.taper(x+side*.3f,-8.4f,-.8f,.8f,.14f,x+side*.5f,-9.9f,-.5f,.62f,.13f,1);
                }
                case DEER->{
                    b.taper(x,-7.7f,.4f,1,.75f,x+side*2.1f,-9.8f,.9f,.2f,.24f,0);
                    b.taper(side*1.85f,-8.2f,1.4f,.43f,.42f,side*3.4f,-13.5f,2.2f,.22f,.24f,1);
                    b.taper(side*2.8f,-11.5f,2,.28f,.28f,side*1.8f,-14.4f,.8f,.10f,.13f,1);
                    b.taper(side*3.25f,-12.5f,2,.28f,.28f,side*4.7f,-15.1f,1.4f,.11f,.14f,1);
                }
                case AVIAN->{
                    for(int i=0;i<3;i++)b.taper(side*(3.75f+i*.12f),-6+i*.9f,1.2f+i*.7f,.62f,.45f,
                        side*(5.3f+i*.35f),-10.2f+i*.7f,3.2f+i*.8f,.13f,.15f,i%2);
                }
                default->{
                    float tip=a==Ancestry.FOX?-12.9f:a==Ancestry.WOLF?-12.2f:-11.2f;
                    b.taper(x,-8,0,1.48f,.91f,x+side*.75f,tip,.65f,.15f,.19f,0);
                    b.taper(x,-8.4f,-.72f,.84f,.17f,x+side*.66f,tip+.65f,.25f,.08f,.08f,1);
                    if(a==Ancestry.TIGER)b.box(x-.9f,-8.75f,-.93f,x+.9f,-8.36f,-.78f,2);
                }
            }
        }
        return b.build();
    }
    private static List<Quad> tail(Ancestry a){
        var b=new Builder();
        switch(a){
            case CAT,TIGER,LION->{
                b.taper(0,0,0,.58f,.58f,0,4.8f,3.0f,.55f,.55f,0)
                 .taper(0,4.8f,3,.55f,.55f,0,9.3f,5.6f,.49f,.49f,0)
                 .taper(0,9.3f,5.6f,.49f,.49f,1.3f,11,8.5f,.27f,.30f,0);
                if(a==Ancestry.LION)b.taper(1.3f,10.5f,8.15f,.85f,.78f,2,12.5f,9.6f,.2f,.25f,2);
                if(a==Ancestry.TIGER){
                    b.taper(0,3.3f,2.1f,.62f,.63f,0,4,2.6f,.61f,.63f,2)
                     .taper(0,7,4.3f,.55f,.57f,0,7.7f,4.7f,.55f,.57f,2);
                }
            }
            case FOX,WOLF->{
                float w=a==Ancestry.FOX?2.05f:1.48f;
                b.taper(0,0,0,.67f,.68f,0,4.5f,3.2f,w,w*.85f,0)
                 .taper(0,4.5f,3.2f,w,w*.85f,.45f,8.5f,5.9f,w*.68f,w*.6f,0)
                 .taper(.45f,8.5f,5.9f,w*.68f,w*.6f,1.15f,11.4f,7.8f,.15f,.18f,1);
            }
            case RABBIT,BEAR,DEER->{
                float w=a==Ancestry.RABBIT?1.55f:.98f;
                b.taper(0,-.75f,0,w*.66f,.55f,0,.7f,1.45f,w,w*.75f,0)
                 .taper(0,.7f,1.45f,w,w*.75f,0,2.05f,1.8f,.45f,.5f,1);
            }
            default->{}
        }
        return b.build();
    }
    private static List<Quad> wings(){
        var b=new Builder();
        for(int side:new int[]{-1,1})for(int i=0;i<5;i++){
            float x=side*(2.5f+1.15f*i);
            b.taper(x,1.3f+i*.6f,3.1f,.95f,.5f,x+side*(2+i*.6f),10.5f+i*.9f,5.1f+i*.45f,.18f,.2f,i%2);
        }
        return b.build();
    }
    private static List<Quad> outfit(Outfit o){
        var b=new Builder();
        switch(o){
            case SCARF->{
                b.box(-3.5f,.0f,-2.65f,3.5f,1.8f,2.8f,0)
                 .taper(-1.9f,1.5f,-2.85f,1.25f,.24f,-1.5f,7.7f,-2.9f,.85f,.24f,0)
                 .taper(1.45f,1.5f,-2.85f,.92f,.24f,1.8f,6.3f,-3.05f,.53f,.24f,1);
            }
            case COAT->{
                b.taper(0,.2f,2.55f,4.1f,.36f,0,11.8f,2.8f,4.45f,.32f,0);
                for(int side:new int[]{-1,1}){
                    b.taper(side*2.15f,10.8f,2.75f,2.0f,.4f,side*2.7f,19.1f,4.0f,2.22f,.28f,0);
                    b.taper(side*3.1f,.1f,-2.5f,.8f,.36f,side*2.75f,9.7f,-2.65f,.32f,.31f,1);
                }
                b.box(-4.2f,10.4f,-2.7f,4.2f,11.35f,2.9f,1);
            }
            case MANTLE->{
                b.taper(0,.2f,2.5f,3.4f,.38f,0,10.7f,3.6f,4.6f,.34f,0);
                for(int side:new int[]{-1,1}){
                    b.taper(side*3.35f,-.3f,0,1.2f,2.45f,side*4.25f,3.4f,.2f,1.15f,2.3f,0);
                    b.box(side*2.7f-.45f,1.3f,-2.85f,side*2.7f+.45f,2.2f,-2.6f,1);
                }
            }
            default->{}
        }
        return b.build();
    }
    static{
        for(var h:Hair.values())HAIR.put(h,hair(h));
        for(var a:Ancestry.values()){HEAD.put(a,ears(a));TAIL.put(a,tail(a));}
        for(var o:Outfit.values())OUTFIT.put(o,outfit(o));
        WINGS=wings();
    }
    private static boolean draw(List<Quad> mesh,PoseStack pose,MultiBufferSource buffers,int light,int base,int accent){
        if(mesh==null||mesh.isEmpty())return false;
        VertexConsumer out=buffers.getBuffer(RenderType.entityCutoutNoCull(SURFACE));
        var transform=pose.last();
        for(Quad q:mesh){
            int color=q.accent==1?accent:q.accent==2?0xff29262c:base;
            int r=(int)(((color>>>16)&255)*q.shade),g=(int)(((color>>>8)&255)*q.shade),b=(int)((color&255)*q.shade);
            int tint=0xff000000|(r<<16)|(g<<8)|b;
            for(int i=0;i<4;i++){
                var p=q.p[i];
                out.addVertex(transform,p.x/16,p.y/16,p.z/16).setColor(tint)
                    .setUv(i==2||i==3?.9f:.1f,i==1||i==2?.9f:.1f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(transform,q.nx,q.ny,q.nz);
            }
        }
        return true;
    }
    /** Caller supplies a head-local, vanilla-model-coordinate matrix. */
    public static boolean renderHead(LivingEntity actor,AvatarAppearance a,PoseStack pose,MultiBufferSource buffers,int light){
        if(!actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty())return false;
        return draw(HAIR.get(a.hair()),pose,buffers,light,a.hairTone().color,a.accessoryTone().color)
            |draw(HEAD.get(a.ancestry()),pose,buffers,light,a.accessoryTone().color,0xffe4c4b5);
    }
    /** Caller supplies a torso-local matrix. Tails sway without changing collision. */
    public static boolean renderBody(LivingEntity actor,AvatarAppearance a,PoseStack pose,MultiBufferSource buffers,int light,float partial){
        if(!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty())return false;
        boolean drawn=draw(OUTFIT.get(a.outfit()),pose,buffers,light,a.accessoryTone().color,0xffd6bc83);
        if(a.ancestry()==Ancestry.AVIAN)drawn|=draw(WINGS,pose,buffers,light,a.accessoryTone().color,0xffdedbe2);
        if(actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&a.ancestry()!=Ancestry.HUMAN){
            pose.pushPose();
            try{
                pose.translate(0,10.25/16,2.2/16);
                float sway=(float)Math.sin((actor.tickCount+partial)*.14)*.19f;
                pose.mulPose(Axis.YP.rotation(sway));
                drawn|=draw(TAIL.get(a.ancestry()),pose,buffers,light,a.accessoryTone().color,0xffe7d9c4);
            }finally{pose.popPose();}
        }
        return drawn;
    }
}
