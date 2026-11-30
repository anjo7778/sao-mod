package dev.anjo7778.sao.client;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.NpcMenuReview;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Bounded observer cards. Their fixed world geometry is independent of the responsive owner menu. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class AincradWorldMenu {
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final RenderType ICONS=RenderType.textSeeThrough(AincradMenu.ATLAS);
    static final double ANCHOR_HEIGHT=1.16;
    record ProjectedBounds(float left,float top,float right,float bottom){
        float width(){return right-left;}
        float height(){return bottom-top;}
        boolean overlaps(ProjectedBounds other){
            return right>other.left+4&&left<other.right-4&&bottom>other.top+4&&top<other.bottom-4;
        }
        boolean overlaps(AincradHud.HudBounds other){
            return other!=null&&right>other.x()&&left<other.right()&&bottom>other.y()&&top<other.bottom();
        }
    }
    private record DrawnCard(CityNpc actor,int session,ProjectedBounds bounds){
        boolean current(Minecraft c){
            return actor.level()==c.level&&actor.isAlive()&&actor.menuSession()==session
                &&actor.menuAge()>=NpcMenuReview.SUMMON&&NpcMenuReview.reveal(actor.menuAge())>0&&!actor.isInvisibleTo(c.player);
        }
    }
    private static final java.util.Map<java.util.UUID,DrawnCard> BOUNDS=new java.util.HashMap<>();
    private static ClientLevel renderedLevel;
    private static long renderedTick;
    private static int renderedWidth,renderedHeight;
    private static boolean currentFrame(Minecraft c){
        return c.player!=null&&c.level!=null&&c.level==renderedLevel&&MenuPreferences.npcMenus&&!c.options.hideGui
            &&c.level.getGameTime()>=renderedTick&&c.level.getGameTime()-renderedTick<=1
            &&c.getWindow().getGuiScaledWidth()==renderedWidth&&c.getWindow().getGuiScaledHeight()==renderedHeight;
    }
    static ProjectedBounds bounds(java.util.UUID id){
        var c=Minecraft.getInstance();var card=BOUNDS.get(id);
        return currentFrame(c)&&card!=null&&card.current(c)?card.bounds():null;
    }
    /** Optional overlays yield only to cards that were actually drawn in this live viewport. */
    static boolean overlaps(AincradHud.HudBounds bounds){
        var c=Minecraft.getInstance();
        return bounds!=null&&currentFrame(c)&&BOUNDS.values().stream().anyMatch(card->card.current(c)&&card.bounds().overlaps(bounds));
    }
    private AincradWorldMenu(){}
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        BOUNDS.clear();
        var c=Minecraft.getInstance();MenuPreferences.load();
        if(!MenuPreferences.npcMenus||c.player==null||c.level==null||c.options.hideGui)return;
        int w=c.getWindow().getGuiScaledWidth(),h=c.getWindow().getGuiScaledHeight();
        renderedLevel=c.level;renderedTick=c.level.getGameTime();renderedWidth=w;renderedHeight=h;
        var fixedHud=new java.util.ArrayList<AincradHud.HudBounds>();
        if(c.screen==null&&AincradHud.active()){
            fixedHud.add(AincradHud.vitalsBounds(w));fixedHud.add(AincradHud.hotbarBounds(w,h));
            var target=AincradHud.targetBounds(w);if(target!=null)fixedHud.add(target);
        }
        var camera=event.getCamera();var cam=camera.getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var visible=new java.util.ArrayList<CityNpc>();
        for(var e:c.level.entitiesForRendering())if(e instanceof CityNpc npc&&npc.isAlive()&&npc.menuAge()>=NpcMenuReview.SUMMON
            &&npc.distanceToSqr(cam.x,cam.y,cam.z)<=18*18&&!npc.isInvisibleTo(c.player))visible.add(npc);
        visible.sort(java.util.Comparator.comparingDouble(n->n.distanceToSqr(cam.x,cam.y,cam.z)));
        if(visible.isEmpty())return;
        c.getMainRenderTarget().bindWrite(false);RenderSystem.setShaderColor(1,1,1,1);
        var inverse=new Matrix4f(RenderSystem.getModelViewMatrix()).invert();
        int drawn=0;
        for(var npc:visible){
            if(drawn>=4)break;
            int age=npc.menuAge();var kind=NpcMenuReview.kind(npc.menuSession());if(kind==null)continue;
            float reveal=NpcMenuReview.reveal(age);if(reveal<=0)continue;
            double yaw=Math.toRadians(Mth.rotLerp(partial,npc.yBodyRotO,npc.yBodyRot));
            double px=Mth.lerp(partial,npc.xOld,npc.getX()),py=Mth.lerp(partial,npc.yOld,npc.getY()),pz=Mth.lerp(partial,npc.zOld,npc.getZ());
            // Front-of-body anchor with modest side offset; billboard for readable observers.
            double ax=px-Math.sin(yaw)*.85-Math.cos(yaw)*.42,ay=py+ANCHOR_HEIGHT,az=pz+Math.cos(yaw)*.85-Math.sin(yaw)*.42;
            var anchor=new net.minecraft.world.phys.Vec3(ax,ay,az);
            if(c.level.clip(new net.minecraft.world.level.ClipContext(cam,anchor,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,c.player)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS)continue;
            double distance=Math.sqrt(npc.distanceToSqr(cam.x,cam.y,cam.z));
            // Distant cards retain a capped physical size; only nearby reviews get a readable screen minimum.
            float scale=(float)(.0060+Math.min(.0014,Math.max(0,distance-3)*.00035))*reveal;
            var anchorMatrix=new Matrix4f(event.getModelViewMatrix()).translate((float)(ax-cam.x),(float)(ay-cam.y),(float)(az-cam.z)).rotate(camera.rotation());
            var matrix=cardMatrix(anchorMatrix,scale);
            var bounds=project(matrix,event.getProjectionMatrix(),w,h);if(bounds==null)continue;
            float projectedScale=bounds.height()/AincradMenu.NPC_H;
            float near=(float)Math.min(1,Math.max(0,(8-distance)/2));
            float desired=Math.max(projectedScale,.74f*near*reveal);
            desired=Math.min(desired,Math.min(w*.75f/AincradMenu.NPC_W,h*.60f/AincradMenu.NPC_H));
            matrix=cardMatrix(anchorMatrix,scale*desired/projectedScale);
            bounds=project(matrix,event.getProjectionMatrix(),w,h);if(bounds==null)continue;
            var placed=fit(bounds,fixedHud,w,h);if(placed==null)continue;
            matrix.translate((placed.left()-bounds.left())/(bounds.width()/AincradMenu.NPC_W),
                (placed.top()-bounds.top())/(bounds.height()/AincradMenu.NPC_H),0);
            bounds=project(matrix,event.getProjectionMatrix(),w,h);if(bounds==null)continue;
            // The nearest visible review takes priority when a crowd shares the same screen area.
            var submittedBounds=bounds;
            if(BOUNDS.values().stream().anyMatch(card->submittedBounds.overlaps(card.bounds())))continue;
            var submitted=new Matrix4f(inverse).mul(matrix);
            AincradMenu.drawNpc(new WorldPainter(c.font,submitted),npc,kind);BUFFERS.endBatch();drawn++;
            BOUNDS.put(npc.getUUID(),new DrawnCard(npc,npc.menuSession(),bounds));
        }
    }
    private static Matrix4f cardMatrix(Matrix4f anchor,float scale){
        return new Matrix4f(anchor).scale(scale,-scale,scale).translate(-AincradMenu.NPC_W/2f,-AincradMenu.NPC_H/2f,0);
    }
    private static ProjectedBounds project(Matrix4f matrix,Matrix4f projection,int width,int height){
        var clip=new Matrix4f(projection).mul(matrix);
        var point=clip.transform(new Vector4f(AincradMenu.NPC_W/2f,AincradMenu.NPC_H/2f,0,1));
        if(point.w<=.05f||Math.abs(point.x/point.w)>1.3||Math.abs(point.y/point.w)>1.3)return null;
        var a=clip.transform(new Vector4f(0,0,0,1));var b=clip.transform(new Vector4f(AincradMenu.NPC_W,AincradMenu.NPC_H,0,1));
        if(a.w<=.05f||b.w<=.05f)return null;
        float ax=(a.x/a.w+1)*.5f*width,ay=(1-a.y/a.w)*.5f*height;
        float bx=(b.x/b.w+1)*.5f*width,by=(1-b.y/b.w)*.5f*height;
        if(!Float.isFinite(ax)||!Float.isFinite(ay)||!Float.isFinite(bx)||!Float.isFinite(by))return null;
        var bounds=new ProjectedBounds(Math.min(ax,bx),Math.min(ay,by),Math.max(ax,bx),Math.max(ay,by));
        return bounds.width()>0&&bounds.height()>0?bounds:null;
    }
    private static ProjectedBounds fit(ProjectedBounds bounds,java.util.List<AincradHud.HudBounds> fixed,int width,int height){
        float bw=bounds.width(),bh=bounds.height(),maxX=width-bw-4,maxY=height-bh-4;
        if(maxX<4||maxY<4)return null;
        var xs=new java.util.ArrayList<Float>();var ys=new java.util.ArrayList<Float>();
        xs.add(Mth.clamp(bounds.left(),4,maxX));ys.add(Mth.clamp(bounds.top(),4,maxY));
        xs.add(4f);xs.add(maxX);ys.add(4f);ys.add(maxY);
        for(var card:fixed){
            xs.add(Mth.clamp(card.x()-bw-4,4,maxX));xs.add(Mth.clamp(card.right()+4,4,maxX));
            ys.add(Mth.clamp(card.y()-bh-4,4,maxY));ys.add(Mth.clamp(card.bottom()+4,4,maxY));
        }
        ProjectedBounds best=null;float score=Float.POSITIVE_INFINITY,maxShift=Math.min(width,height)*.45f;
        for(float x:xs)for(float y:ys){
            var candidate=new ProjectedBounds(x,y,x+bw,y+bh);
            float dx=x-bounds.left(),dy=y-bounds.top(),movement=dx*dx+dy*dy;
            if(movement>=score||movement>maxShift*maxShift||fixed.stream().anyMatch(candidate::overlaps))continue;
            best=candidate;score=movement;
        }
        return best;
    }
    private static final class WorldPainter implements AincradMenu.Painter{
        private final Font font;private final Matrix4f matrix;private int layer;
        WorldPainter(Font f,Matrix4f m){font=f;matrix=m;}
        private float z(){return ++layer*.08f;}
        public void rect(int x,int y,int w,int h,int c){if(w>0&&h>0)quad(x,y,w,h,c,28f/256,28f/256,29f/256,29f/256);}
        public void tile(int t,int x,int y,int size,int c){float u=t%4*64f/256,v=t/4*64f/256;quad(x,y,size,size,c,u,v,u+.25f,v+.25f);}
        private void quad(float x,float y,float w,float h,int c,float u0,float v0,float u1,float v1){
            var out=BUFFERS.getBuffer(ICONS);float z=z();vertex(out,x,y+h,z,u0,v1,c);vertex(out,x+w,y+h,z,u1,v1,c);vertex(out,x+w,y,z,u1,v0,c);vertex(out,x,y,z,u0,v0,c);
        }
        private void vertex(VertexConsumer out,float x,float y,float z,float u,float v,int c){out.addVertex(matrix,x,y,z).setColor(c).setUv(u,v).setLight(LightTexture.FULL_BRIGHT);}
        public void text(String s,int x,int y,int c,int max){if(max>0)font.drawInBatch(Component.literal(AincradUi.fit(font,s,max)),x,y,c,false,new Matrix4f(matrix).translate(0,0,z()),BUFFERS,Font.DisplayMode.SEE_THROUGH,0,LightTexture.FULL_BRIGHT);}
        public int width(String s){return font.width(s);}
    }
}
