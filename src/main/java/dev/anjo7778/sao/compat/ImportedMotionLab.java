package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.world.DeveloperSwordTest;
import dev.anjo7778.sao.world.EpicFightSkillBridge;
import dev.anjo7778.sao.world.SwordCombat;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.property.AnimationProperty.ActionAnimationProperty;
import yesman.epicfight.api.animation.types.ActionAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Local Creative motion comparison. These complete retargeted CC0 source
 * clips are not combat attacks. No damage, wear, mastery, or skill spending.
 * Epic Fight's local-player action movement is the only movement owner. */
public final class ImportedMotionLab {
    private static final String PREFIX="preview/ual2/";
    private static final String ASSETS="/assets/sao/animmodels/animations/"+PREFIX;
    private record Clip(String name,float duration,double min,double max,double minRight,double maxRight,boolean kaykit){
        Clip(String name,float duration,double min,double max){this(name,duration,min,max,0,0,false);}
        Clip{
            if(name==null||!name.matches("[a-z0-9_]+")||!Float.isFinite(duration)||duration<=0||duration>10
                ||!Double.isFinite(min)||!Double.isFinite(max)||!Double.isFinite(minRight)||!Double.isFinite(maxRight)
                ||min>0||max<0||minRight>0||maxRight<0
                ||Math.hypot(Math.max(-min,max),Math.max(-minRight,maxRight))>5.1)
                throw new IllegalArgumentException("Invalid imported preview "+name);
        }
        String path(){return (kaykit?"preview/kaykit/":PREFIX)+name;}
        String resource(){return "/assets/sao/animmodels/animations/"+path()+".json";}
    }
    private static final Clip[] CLIPS={
        new Clip("attack_a",1.4f,0,1.024),
        new Clip("attack_b",47f/30f,-.076,.287),
        new Clip("heavy_cut",2f,0,1.406),
        new Clip("dash",47f/30f,0,3.335),
        new Clip("regular_combo",3f,0,2.116),
        new Clip("heavy_combo",130f/30f,0,4.809),
        new Clip("block",37f/30f,0,0)
    };
    private static final Map<String,AnimationAccessor<ImportedAction>> ACTIONS=new LinkedHashMap<>();
    private ImportedMotionLab(){}
    public static void register(AnimationManager.AnimationBuilder builder){
        ACTIONS.clear();
        // Source-only compile candidate does not register dangling resource paths.
        // The test package bundles all seven original 30 Hz converted clips.
        boolean complete=true;
        for(Clip clip:CLIPS)if(ImportedMotionLab.class.getResource(clip.resource())==null)complete=false;
        if(complete)for(Clip clip:CLIPS)registerClip(builder,clip);
        var stream=ImportedMotionLab.class.getResourceAsStream("/assets/sao/preview/kaykit/catalog.json");
        if(stream==null)return;
        try(var reader=new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)){
            var root=com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            if(root.get("schema").getAsInt()!=1)throw new IllegalArgumentException("Unknown KayKit catalog");
            var entries=root.getAsJsonArray("entries");
            if(entries.size()!=34)throw new IllegalArgumentException("Incomplete KayKit expansion");
            for(var entry:entries){
                var e=entry.getAsJsonObject();
                var clip=new Clip(e.get("name").getAsString(),e.get("duration").getAsFloat(),
                    e.get("min").getAsDouble(),e.get("max").getAsDouble(),e.get("minRight").getAsDouble(),
                    e.get("maxRight").getAsDouble(),true);
                if(!clip.name().startsWith("kay_")||ImportedMotionLab.class.getResource(clip.resource())==null)
                    throw new IllegalStateException("Missing KayKit resource "+clip.name());
                registerClip(builder,clip);
            }
        }catch(Exception ex){throw new IllegalStateException("Invalid KayKit preview bundle",ex);}
    }
    private static void registerClip(AnimationManager.AnimationBuilder builder,Clip clip){
        if(ACTIONS.containsKey(clip.name()))throw new IllegalArgumentException("Duplicate preview "+clip.name());
        ACTIONS.put(clip.name(),builder.nextAccessor(clip.path(),a->new ImportedAction(a,clip)));
    }
    public static java.util.List<String> names(){return java.util.List.copyOf(ACTIONS.keySet());}
    private static Vec3 right(float yaw,double length){
        double angle=Math.toRadians(yaw);
        return new Vec3(-Math.cos(angle)*length,0,-Math.sin(angle)*length);
    }
    private static Vec3 forward(float yaw,double length){
        double angle=Math.toRadians(yaw);
        return new Vec3(-Math.sin(angle)*length,0,Math.cos(angle)*length);
    }
    public static String play(ServerPlayer p,String name){
        if(!DeveloperSwordTest.enabled(p))return "[TEST] Enable local Creative test mode first.";
        var clip=ACTIONS.get(name);
        if(clip==null)return "[TEST] Imported motion package missing or unknown clip.";
        var info=clip.get().clip;
        if(!EpicFightSkillBridge.canStartImportedPreview(p,!info.kaykit()))
            return "[TEST] Enter battle mode and finish your current action (UAL2 requires a sword).";
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(patch==null||!p.onGround()||p.getAbilities().flying||p.isInWater()||p.isPassenger())
            return "[TEST] Stand on flat ground outside town.";
        // Preflight both directions, including the small retreat in attack B.
        for(double z:new double[]{info.min(),info.max()})
            for(double x:new double[]{info.minRight(),info.maxRight()})
                if(!SwordCombat.clearImportedPreviewCorridor(p,forward(patch.getYRot(),z).add(right(patch.getYRot(),x))))
                    return "[TEST] Need a clear, supported corridor outside town (up to 5 blocks).";
        patch.setAttackTarget(null);
        patch.playAnimationSynchronized(clip,0);
        return "[TEST] Playing imported "+name+"; "+(info.max()-info.min()+info.maxRight()-info.minRight()>.01?"authored ground movement":"in-place source")+"; no combat damage.";
    }
    private static final class ImportedAction extends ActionAnimation {
        private final Clip clip;
        ImportedAction(AnimationAccessor<ImportedAction> id,Clip clip){
            super(.12f,id,Armatures.BIPED);
            this.clip=clip;
            addProperty(ActionAnimationProperty.MOVE_ON_LINK,false);
            addProperty(ActionAnimationProperty.MOVE_VERTICAL,false);
            addProperty(ActionAnimationProperty.STOP_MOVEMENT,true);
        }
        @Override public void loadAnimation(){
            super.loadAnimation();
            if(Math.abs(animationClip.getClipTime()-clip.duration())>.002f
                ||getProperty(ActionAnimationProperty.COORD).isEmpty())
                throw new IllegalStateException("Invalid imported native clip "+clip.name());
            if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)
                for(int i=0;i<Armatures.BIPED.get().getJointNumber();i++){
                    var joint=Armatures.BIPED.get().searchJointById(i);
                    if(joint!=null&&!animationClip.hasJointTransform(joint.getName()))
                        throw new IllegalStateException("Missing imported joint "+joint.getName());
                }
            com.mojang.logging.LogUtils.getLogger().info("SAO_IMPORTED_MOTION_LOADED {}",clip.name());
        }
        // The pelvis track is local, the separate Coord track is physical travel.
        @Override public void correctRootJoint(DynamicAnimation animation,Pose pose,LivingEntityPatch<?> actor,float time,float partialTicks){}
        @Override public void correctRawZCoord(LivingEntityPatch<?> actor,Pose pose,float time){}
        @Override public float getPlaySpeed(LivingEntityPatch<?> actor,DynamicAnimation animation){return 1f;}
        @Override protected Vec3 getCoordVector(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){
            if(!(actor.getOriginal() instanceof Player p)||!p.isCreative()||p.isPassenger()
                ||p.getAbilities().flying||!p.onGround()||p.isInWater()||animation.get().isLinkAnimation())return Vec3.ZERO;
            var player=actor.getAnimator().getPlayerFor(animation);
            if(player==null)return Vec3.ZERO;
            float prev=Math.max(0,Math.min(clip.duration(),player.getPrevElapsedTime()));
            float time=Math.max(0,Math.min(clip.duration(),player.getElapsedTime()));
            if(time<prev||time-prev>.101f)return Vec3.ZERO;
            var coord=getCoord();
            var a=coord.getInterpolatedTranslation(prev);
            var b=coord.getInterpolatedTranslation(time);
            // Native source -Z is forward. Derive exact per-tick movement
            // from source coordinates, not from generated sword trajectories.
            Vec3 step=forward(actor.getYRot(),a.z-b.z);
            if(clip.kaykit())step=step.add(right(actor.getYRot(),b.x-a.x));
            if(!Double.isFinite(step.lengthSqr())||step.lengthSqr()>1.2*1.2)return Vec3.ZERO;
            // Built-in Epic Fight move() applies ordinary entity collision.
            // Also reject newly obstructed/unsupported intermediate segments.
            var level=p.level();int n=Math.max(1,(int)Math.ceil(step.length()/.12));
            for(int i=1;i<=n;i++){
                var box=p.getBoundingBox().move(step.scale(i/(double)n));
                if(!level.getWorldBorder().isWithinBounds(box)||!level.noCollision(p,box))return Vec3.ZERO;
                for(double x:new double[]{box.minX+.01,box.maxX-.01})
                    for(double z:new double[]{box.minZ+.01,box.maxZ-.01}){
                        var pos=BlockPos.containing(x,box.minY+.01,z);
                        if(!level.hasChunkAt(pos)||!level.getFluidState(pos).isEmpty()
                            ||!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP))return Vec3.ZERO;
                    }
            }
            return step;
        }
    }
}
