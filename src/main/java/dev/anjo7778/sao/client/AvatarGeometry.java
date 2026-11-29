package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.StudioStyle;
import dev.anjo7778.sao.simulation.StudioShape;
import dev.anjo7778.sao.simulation.StudioMotion;
import dev.anjo7778.sao.simulation.StudioDrape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.client.model.geom.ModelPart;
import java.util.WeakHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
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
    private static final List<Quad> WINGS,COLLAR,BELT,CAPE,CUFF,SLIM_CUFF,BOOTS;
    private record Springs(StudioMotion hair,StudioMotion cloth){}
    private static final Map<LivingEntity,Springs> MOTION=new WeakHashMap<>();
    private static long contactFrames;
    public static long contactFrames(){return contactFrames;}
    private static long secondaryFrames;
    public static long secondaryFrames(){return secondaryFrames;}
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
        /** Connected section rings: no internal caps or independently moving
         * boxes. Octagonal hair locks, rectangular cloth strips. */
        Builder strip(float x0,float y0,float z0,float w0,float d0,float x1,float y1,float z1,float w1,float d1,
                int segments,boolean rounded,float bend,int accent){
            if(segments<1||segments>16)throw new IllegalArgumentException("Accessory ring budget");
            int n=rounded?8:4;Point[][] rings=new Point[segments+1][n];Point[] centers=new Point[segments+1];
            for(int i=0;i<=segments;i++){
                float t=i/(float)segments;
                float x=x0+(x1-x0)*t,y=y0+(y1-y0)*t,z=z0+(z1-z0)*t+bend*(float)Math.sin(t*Math.PI);
                float w=w0+(w1-w0)*t,d=d0+(d1-d0)*t;
                centers[i]=new Point(x,y,z);
                for(int j=0;j<n;j++){
                    double a=2*Math.PI*j/n+(rounded?0:Math.PI/4);
                    float xx=(float)Math.cos(a),zz=(float)Math.sin(a);
                    if(!rounded){xx=Math.signum(xx);zz=Math.signum(zz);}
                    rings[i][j]=new Point(x+xx*w,y,z+zz*d);
                }
            }
            for(int i=0;i<segments;i++){
                Point c0=centers[i],c1=centers[i+1],center=new Point((c0.x+c1.x)/2,(c0.y+c1.y)/2,(c0.z+c1.z)/2);
                for(int j=0;j<n;j++)emit(rings[i][j],rings[i][(j+1)%n],rings[i+1][(j+1)%n],rings[i+1][j],center,accent);
            }
            // Degenerate quads encode triangle fan caps using the original
            // quad buffer. Only the actual two ends are closed.
            for(int end:new int[]{0,segments}){
                Point inside=centers[end==0?1:segments-1];
                for(int j=0;j<n;j++)emit(centers[end],rings[end][j],rings[end][(j+1)%n],rings[end][(j+1)%n],inside,accent);
            }
            return this;
        }
        private void emit(Point a,Point b,Point c,Point d,Point inside,int accent){
            float ux=b.x-a.x,uy=b.y-a.y,uz=b.z-a.z,vx=c.x-a.x,vy=c.y-a.y,vz=c.z-a.z;
            float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
            float len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);if(len<.0001f)return;
            nx/=len;ny/=len;nz/=len;
            if(nx*((a.x+b.x+c.x+d.x)/4-inside.x)+ny*((a.y+b.y+c.y+d.y)/4-inside.y)+nz*((a.z+b.z+c.z+d.z)/4-inside.z)<0){
                nx=-nx;ny=-ny;nz=-nz;Point temp=b;b=d;d=temp;
            }
            quads.add(new Quad(new Point[]{a,b,c,d},nx,ny,nz,accent,.79f+Math.max(0,-ny)*.17f+Math.max(0,-nz)*.04f));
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
            b.strip(side*3.95f,-7.7f,.5f,.74f,3.35f,side*4.0f,h==Hair.LONG?4:-1.7f,1.2f,.45f,1.7f,6,true,.25f,0);
            b.taper(side*2.5f,-8.4f,-3.9f,1.35f,.40f,side*3.3f,-5.7f,-4.25f,.18f,.33f,0);
        }
        b.strip(0,-7.8f,3.85f,3.8f,.65f,0,h==Hair.LONG?5:-1.6f,4.55f,h==Hair.LONG?2.65f:3.3f,.5f,7,false,.32f,0);
        if(h==Hair.LONG){
            for(int i=-2;i<=2;i++)b.strip(i*1.3f,-3.5f,4.1f,.78f,.7f,i*1.4f,7+Math.abs(i),4.9f,.20f,.23f,8,true,.45f+Math.abs(i)*.08f,0);
        }
        if(h==Hair.SPIKED){
            for(int i=-2;i<=2;i++)b.taper(i*1.45f,-8.55f,.45f,1.02f,2.2f,i*1.35f+.85f,-12.2f+Math.abs(i)*.55f,1.7f,.12f,.25f,0);
        }
        if(h==Hair.PONYTAIL){
            b.taper(0,-5.8f,4.25f,1.7f,.8f,0,-3.1f,5.9f,1.35f,1.4f,0)
             .box(-1.5f,-4,4.7f,1.5f,-3.25f,6.8f,1)
             .strip(0,-3.4f,6,1.35f,1.5f,0,7.2f,6.9f,.3f,.6f,8,true,.6f,0);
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
                    b.strip(side*2.15f,10.8f,2.75f,2.0f,.4f,side*2.7f,19.1f,4.0f,2.22f,.28f,6,false,.18f,0);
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
        COLLAR=new Builder().box(-3.25f,-.2f,-2.68f,-2.05f,1.55f,-1.94f,0)
            .box(2.05f,-.2f,-2.68f,3.25f,1.55f,-1.94f,0)
            .box(-3.25f,-.2f,1.95f,3.25f,1.05f,2.65f,0).build();
        BELT=new Builder().box(-4.27f,10.1f,-2.48f,4.27f,11.05f,2.48f,0)
            .box(-.68f,10f,-2.72f,.68f,11.16f,-2.45f,1).build();
        // Shared continuous edges between short tapered cape sections.
        CAPE=new Builder().strip(0,.5f,2.85f,3.45f,.20f,0,14.5f,3.77f,4.37f,.20f,10,false,.18f,0).build();
        CUFF=new Builder().box(-2.27f,7.0f,-2.31f,2.27f,8.65f,2.31f,0)
            .box(-.42f,7.3f,-2.48f,.42f,8.35f,-2.29f,1).build();
        SLIM_CUFF=new Builder().box(-1.77f,7.0f,-2.31f,1.77f,8.65f,2.31f,0)
            .box(-.42f,7.3f,-2.48f,.42f,8.35f,-2.29f,1).build();
        BOOTS=new Builder().box(-2.25f,9.4f,-2.35f,2.25f,12.14f,2.25f,0)
            .box(-2.32f,11.75f,-2.58f,2.32f,12.20f,2.32f,2)
            .box(-.65f,9.6f,-2.53f,.65f,10.25f,-2.34f,1).build();
    }
    private static boolean draw(List<Quad> mesh,PoseStack pose,MultiBufferSource buffers,int light,int base,int accent){
        return draw(mesh,pose,buffers,light,base,accent,null);
    }
    private static boolean draw(List<Quad> mesh,PoseStack pose,MultiBufferSource buffers,int light,int base,int accent,UnaryOperator<Point> deform){
        if(mesh==null||mesh.isEmpty())return false;
        VertexConsumer out=buffers.getBuffer(RenderType.entityCutoutNoCull(SURFACE));
        var transform=pose.last();
        for(Quad q:mesh){
            int color=q.accent==1?accent:q.accent==2?0xff29262c:base;
            int r=(int)(((color>>>16)&255)*q.shade),g=(int)(((color>>>8)&255)*q.shade),b=(int)((color&255)*q.shade);
            int tint=0xff000000|(r<<16)|(g<<8)|b;
            Point[] points=q.p;
            float nx=q.nx,ny=q.ny,nz=q.nz;
            if(deform!=null){
                points=new Point[]{deform.apply(q.p[0]),deform.apply(q.p[1]),deform.apply(q.p[2]),deform.apply(q.p[3])};
                var aa=points[0];var bb=points[1];var cc=points[2];
                float ux=bb.x-aa.x,uy=bb.y-aa.y,uz=bb.z-aa.z,vx=cc.x-aa.x,vy=cc.y-aa.y,vz=cc.z-aa.z;
                float xx=uy*vz-uz*vy,yy=uz*vx-ux*vz,zz=ux*vy-uy*vx,len=(float)Math.sqrt(xx*xx+yy*yy+zz*zz);
                if(len>.00001f){nx=xx/len;ny=yy/len;nz=zz/len;if(nx*q.nx+ny*q.ny+nz*q.nz<0){nx=-nx;ny=-ny;nz=-nz;}}
            }
            for(int i=0;i<4;i++){
                var p=points[i];
                out.addVertex(transform,p.x/16,p.y/16,p.z/16).setColor(tint)
                    .setUv(i==2||i==3?.9f:.1f,i==1||i==2?.9f:.1f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(transform,nx,ny,nz);
            }
        }
        return true;
    }
    private static int tint(int custom,int fallback){return custom<0?fallback:0xff000000|custom;}
    private static float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
    private static StudioMotion.Frame motion(LivingEntity actor,AvatarAppearance a,float partial,boolean hair){
        if(!a.studio().motion().enabled()&&!(actor instanceof dev.anjo7778.sao.entity.CityNpc))return new StudioMotion.Frame(0,0);
        double dx=actor.getX()-actor.xo,dz=actor.getZ()-actor.zo;
        if(dx*dx+dz*dz>1.44){dx=dz=0;}
        double yaw=Math.toRadians(actor.yBodyRot);
        float side=(float)(Math.cos(yaw)*dx+Math.sin(yaw)*dz);
        float speed=(float)Math.hypot(dx,dz);
        float turn=net.minecraft.util.Mth.wrapDegrees(actor.yBodyRot-actor.yBodyRotO);
        float wind=(float)Math.sin((actor.tickCount+(actor.getUUID().hashCode()&31))*.15f)*.12f;
        float gain=a.studio().motion().enabled()?a.studio().motion().sway():.22f;
        if(hair&&!a.studio().motion().hairPhysics())gain=0;
        var springs=MOTION.computeIfAbsent(actor,k->new Springs(new StudioMotion(.22f,.76f),new StudioMotion(.32f,.60f)));
        return (hair?springs.hair:springs.cloth).update(actor.tickCount,
            (side*2.4f-turn*.022f+wind)*gain,Math.min(1,speed*3.2f)*gain,partial);
    }
    private static Point torsoPoint(Point p,AvatarAppearance a){
        var shape=a.studio().shape();
        if(!shape.enabled())return p;
        if(insideEpicLayers()&&!EpicContourMesh.weightedLayers()){
            // Epic Fight fallback contour is outward-only. Do not fit accessories to a
            // waist or shoulder deformation that its base mesh doesn't have.
            float depth=p.z<0?StudioShape.epicChest(shape,false,(p.x+24)/64,(p.y+20)/64):0;
            return new Point(p.x,p.y,p.z-depth);
        }
        var v=StudioShape.point(shape,StudioShape.Kind.TORSO,p.x,p.y,p.z);return new Point(v.x(),v.y(),v.z());
    }

    private static StudioShape.Point model(Point p){return new StudioShape.Point(p.x,p.y,p.z);}
    private static Point point(StudioShape.Point p){return new Point(p.x(),p.y(),p.z());}
    public static Matrix4f partMatrix(PoseStack pose,ModelPart part){
        pose.pushPose();try{part.translateAndRotate(pose);return new Matrix4f(pose.last().pose());}finally{pose.popPose();}
    }
    private record HairContact(Matrix4f toBody,Matrix4f toHead,StudioStyle.Shape shape,float margin){
        Point apply(Point p,Point rest){
            if(rest.y< -4)return p; // root/bangs remain attached to the scalp
            Vector3f local=toBody.transformPosition(new Vector3f(p.x/16,p.y/16,p.z/16)).mul(16);
            Vector3f reference=toBody.transformPosition(new Vector3f(rest.x/16,rest.y/16,rest.z/16)).mul(16);
            if(!local.isFinite()||!reference.isFinite())return p;
            var moved=StudioDrape.clearTorso(new StudioShape.Point(local.x,local.y,local.z),
                new StudioShape.Point(reference.x,reference.y,reference.z),shape,margin,true);
            if(moved.x()==local.x&&moved.y()==local.y&&moved.z()==local.z)return p;
            Vector3f q=toHead.transformPosition(new Vector3f(moved.x()/16,moved.y()/16,moved.z()/16)).mul(16);
            return q.isFinite()?new Point(q.x,q.y,q.z):p;
        }
    }
    private static HairContact contact(PoseStack head,Matrix4f body,StudioStyle.Shape shape,float margin){
        if(body==null)return null;
        var toBody=new Matrix4f(body).invert().mul(head.last().pose());
        var toHead=new Matrix4f(toBody).invert();
        return new HairContact(toBody,toHead,shape,margin);
    }
    /** Caller supplies the actual animated head and torso matrices. */
    public static boolean renderHead(LivingEntity actor,AvatarAppearance a,PoseStack pose,MultiBufferSource buffers,int light){
        return renderHead(actor,a,pose,buffers,light,null,.5f);
    }
    public static boolean renderHead(LivingEntity actor,AvatarAppearance a,PoseStack pose,MultiBufferSource buffers,int light,Matrix4f body,float partial){
        if(!actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty())return false;
        var settings=a.studio().motion();
        boolean moving=settings.enabled(),shapeActive=moving||actor instanceof dev.anjo7778.sao.entity.CityNpc;
        var f=settings.hairPhysics()?motion(actor,a,partial,true):new StudioMotion.Frame(0,0);
        var collider=shapeActive?contact(pose,body,a.studio().shape(),actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()?.35f:1.0f):null;
        UnaryOperator<Point> hairTransform=shapeActive?p->{
            Point q=point(StudioDrape.hair(model(p),settings.length(),settings.volume(),f));
            return collider==null?q:collider.apply(q,p);
        }:null;
        int color=settings.hairColor();
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(settings.sampleHair()){
            var maps=actor==mc.player?HdAvatarSkins.surfaceMaps():actor instanceof dev.anjo7778.sao.entity.CityNpc?NpcSkinCatalog.entry(actor.getUUID())==null?null:NpcSkinCatalog.entry(actor.getUUID()).maps():null;
            if(maps!=null){int sampled=maps.source().hairColor();if(sampled>=0)color=sampled;}
        }
        boolean hair=draw(HAIR.get(a.hair()),pose,buffers,light,tint(color,a.hairTone().color),
            tint(settings.trimColor(),a.accessoryTone().color),hairTransform);
        if(hair&&moving)secondaryFrames++;
        if(hair&&collider!=null)contactFrames++;
        return hair|draw(HEAD.get(a.ancestry()),pose,buffers,light,a.accessoryTone().color,0xffe4c4b5);
    }
    /** Native cuff/boot accessories follow the real part and its distal flexion. */
    public static boolean renderLimb(LivingEntity actor,AvatarAppearance a,ModelPart part,boolean arm,boolean right,boolean slim,PoseStack pose,MultiBufferSource buffers,int light){
        var settings=a.studio().motion();
        if(!part.visible||part.skipDraw||!settings.has(arm?StudioStyle.CUFFS:StudioStyle.BOOTS))return false;
        if(arm?!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty():
            !actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()||!actor.getItemBySlot(EquipmentSlot.FEET).isEmpty())return false;
        float center=arm?(right?-1:1)*(slim?.5f:1):0;
        pose.pushPose();
        try{
            part.translateAndRotate(pose);
            return draw(arm?(slim?SLIM_CUFF:CUFF):BOOTS,pose,buffers,light,
                tint(settings.clothColor(),a.accessoryTone().color),tint(settings.trimColor(),0xffd6bc83),p->{
                    var v=ArticulatedRig.attachment(part,new dev.anjo7778.sao.simulation.LimbMesh.Vertex(p.x+center,p.y,p.z,0,0,0,1,0));
                    return new Point(v.x(),v.y(),v.z());
                });
        }finally{pose.popPose();}
    }
    /** Caller supplies a torso-local matrix. Tails sway without changing collision. */
    public static boolean renderBody(LivingEntity actor,AvatarAppearance a,PoseStack pose,MultiBufferSource buffers,int light,float partial){
        if(!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty())return false;
        var settings=a.studio().motion();var f=motion(actor,a,partial,false);
        int cloth=tint(settings.clothColor(),a.accessoryTone().color),trim=tint(settings.trimColor(),0xffd6bc83);
        UnaryOperator<Point> fit=p->torsoPoint(p,a);
        UnaryOperator<Point> drape=p->{
            Point q=torsoPoint(p,a);
            var moved=StudioDrape.cloth(model(p),model(q),f);
            // Leave intentional scarf/collar anchors in place; protect
            // flowing outer fabric against the torso surface.
            return point(p.y>1.5f&&Math.abs(p.z)>2.15f?StudioDrape.clearTorso(moved,model(p),a.studio().shape(),.26f,false):moved);
        };
        boolean drawn=draw(OUTFIT.get(a.outfit()),pose,buffers,light,cloth,trim,
            settings.enabled()||actor instanceof dev.anjo7778.sao.entity.CityNpc?drape:a.studio().shape().enabled()?fit:null);
        if(settings.has(StudioStyle.COLLAR))drawn|=draw(COLLAR,pose,buffers,light,cloth,trim,fit);
        if(settings.has(StudioStyle.BELT))drawn|=draw(BELT,pose,buffers,light,cloth,trim,fit);
        if(settings.has(StudioStyle.CAPE))drawn|=draw(CAPE,pose,buffers,light,cloth,trim,drape);
        if(drawn&&settings.enabled())secondaryFrames++;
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
