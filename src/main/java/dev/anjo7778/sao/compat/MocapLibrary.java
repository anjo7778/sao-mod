package dev.anjo7778.sao.compat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.world.DeveloperSwordTest;
import dev.anjo7778.sao.world.EpicFightSkillBridge;
import dev.anjo7778.sao.world.CityRules;
import dev.anjo7778.sao.world.FloorTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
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

/** Additional catalog only. Existing combat bindings and Motion Lab stay intact.
 * Unvalidated candidates can be read solely by the opt-in disposable probe.
 */
public final class MocapLibrary {
    public record Spec(String id,String path,String category,float duration,float blend,double minX,double maxX,double minZ,double maxZ,double endX,double endZ){}
    private static final Map<String,AnimationAccessor<LibraryAction>> CLIPS=new LinkedHashMap<>();
    private static final Map<String,Spec> SPECS=new LinkedHashMap<>();
    private MocapLibrary(){}

    public static void register(AnimationManager.AnimationBuilder builder){
        CLIPS.clear();SPECS.clear();
        JsonObject catalog;
        try {
            String external=System.getProperty("sao.mocapReviewCatalog","");
            if(!external.isEmpty()){
                if(!Boolean.getBoolean("sao.mocapProbe"))throw new IllegalStateException("Candidate catalog requires disposable mocap probe");
                var file=Path.of(external);
                if(Files.size(file)>1024*1024)throw new IllegalStateException("Oversized mocap catalog");
                catalog=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            }else{
                var stream=MocapLibrary.class.getResourceAsStream("/assets/sao/mocap/catalog.json");
                if(stream==null)return;
                try(var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
                    catalog=JsonParser.parseReader(reader).getAsJsonObject();
                }
            }
            if(catalog.get("schema").getAsInt()!=1)throw new IllegalStateException("Unsupported mocap catalog");
            boolean review=catalog.get("review_only").getAsBoolean();
            if(review&&!Boolean.getBoolean("sao.mocapProbe"))throw new IllegalStateException("Review assets cannot load in a normal build");
            var entries=catalog.getAsJsonArray("animations");
            if(entries.size()>64)throw new IllegalStateException("Mocap active-set limit is 64 clips");
            for(var entry:entries){
                var o=entry.getAsJsonObject();String id=o.get("id").getAsString(),path=o.get("path").getAsString();
                if(!id.matches("[a-z0-9_]+/[a-z0-9_]+")||!path.equals("mocap/"+id)||SPECS.containsKey(id))
                    throw new IllegalStateException("Invalid or duplicate mocap ID "+id);
                if(!review&&!o.get("in_game_validated").getAsBoolean())throw new IllegalStateException("Unvalidated mocap "+id);
                if(!review&&(!o.has("validation_scope")||!o.get("validation_scope").getAsString().equals("player_body_motion_preview")))
                    throw new IllegalStateException("Unsupported mocap validation scope "+id);
                if(!review&&o.get("license").getAsString().contains("ND"))throw new IllegalStateException("ND derivative cannot be distributed");
                float duration=o.get("duration").getAsFloat(),blend=o.get("transition_seconds").getAsFloat();
                if(!Float.isFinite(duration)||duration<=0||duration>60||!Float.isFinite(blend)||blend<.05||blend>.5)
                    throw new IllegalStateException("Invalid mocap duration/blend");
                var m=o.getAsJsonObject("metrics");var min=m.getAsJsonArray("travel_bounds_min");var max=m.getAsJsonArray("travel_bounds_max");
                var end=m.getAsJsonArray("end_travel");
                var spec=new Spec(id,path,o.get("category").getAsString(),duration,blend,min.get(0).getAsDouble(),max.get(0).getAsDouble(),min.get(2).getAsDouble(),max.get(2).getAsDouble(),end.get(0).getAsDouble(),end.get(2).getAsDouble());
                SPECS.put(id,spec);CLIPS.put(id,builder.nextAccessor(path,a->new LibraryAction(a,spec)));
            }
            LogUtils.getLogger().info("SAO_MOCAP_REGISTERED count={} review={}",CLIPS.size(),review);
        }catch(Exception ex){throw new IllegalStateException("Invalid SAO mocap bundle",ex);}
    }
    public static List<String> ids(){return List.copyOf(SPECS.keySet());}
    public static Spec spec(String id){return SPECS.get(id);}
    public static AnimationAccessor<LibraryAction> accessor(String id){return CLIPS.get(id);}

    public static void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("saomocap").requires(s->s.hasPermission(2))
            .then(Commands.literal("list").executes(c->{c.getSource().sendSuccess(()->Component.literal(String.join(", ",ids())),false);return SPECS.size();}))
            .then(Commands.literal("preview").then(Commands.argument("id",StringArgumentType.word())
                .suggests((c,b)->{ids().forEach(b::suggest);return b.buildFuture();})
                .executes(c->{String message=play(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"id"));
                    c.getSource().sendSuccess(()->Component.literal(message),false);return message.startsWith("Playing")?1:0;}))));
    }
    private static Vec3 local(float yaw,double x,double z){
        double angle=Math.toRadians(yaw),forward=-z;
        return new Vec3(x*Math.cos(angle)-forward*Math.sin(angle),0,x*Math.sin(angle)+forward*Math.cos(angle));
    }
    /** Reference pipeline's supported, collision-free ground corridor guard.
     * Kept in the lab so existing combat movement and bindings stay unchanged. */
    private static boolean clearPreviewCorridor(ServerPlayer p,Vec3 delta){
        if(!DeveloperSwordTest.enabled(p)||!p.onGround()||p.isInWater()||p.getAbilities().flying
            ||!Double.isFinite(delta.lengthSqr())||delta.lengthSqr()>5.1*5.1||Math.abs(delta.y)>.001)return false;
        var level=p.serverLevel();long floor=FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ());
        int samples=Math.max(1,(int)Math.ceil(delta.length()/.15));
        for(int i=0;i<=samples;i++){
            var box=p.getBoundingBox().move(delta.scale(i/(double)samples));
            if(!level.getWorldBorder().isWithinBounds(box))return false;
            for(double x:new double[]{box.minX+.01,(box.minX+box.maxX)*.5,box.maxX-.01})
                for(double z:new double[]{box.minZ+.01,(box.minZ+box.maxZ)*.5,box.maxZ-.01}){
                    BlockPos at=BlockPos.containing(x,box.minY+.01,z);
                    if(!level.hasChunkAt(at)||!level.getFluidState(at).isEmpty()
                        ||!level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)
                        ||CityRules.isSafeZone(level,at.getX(),at.getZ())
                        ||FloorTravel.currentFloor(level,at.getX(),at.getZ())!=floor)return false;
                }
            if(!level.noCollision(p,box))return false;
        }
        return true;
    }
    public static String play(ServerPlayer p,String id){
        if(!DeveloperSwordTest.enabled(p)||!EpicFightSkillBridge.canStartImportedPreview(p))return "Enable the existing single-player Creative sword test and finish your current action.";
        var clip=CLIPS.get(id);var info=SPECS.get(id);
        if(clip==null||info==null)return "Unknown or unpackaged mocap clip.";
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(patch==null||!p.onGround()||p.getAbilities().flying||p.isInWater()||p.isPassenger())return "Stand on supported dry ground.";
        for(double x:new double[]{info.minX(),info.maxX()})for(double z:new double[]{info.minZ(),info.maxZ()})
            if(!clearPreviewCorridor(p,local(patch.getYRot(),x,z)))return "Need a clear, supported preview area outside town.";
        patch.setAttackTarget(null);patch.playAnimationSynchronized(clip,0);
        LogUtils.getLogger().info("SAO_MOCAP_STARTED id={}",id);
        return "Playing "+id+" for review; no damage or gameplay binding.";
    }

    public static final class LibraryAction extends ActionAnimation {
        private final Spec spec;
        LibraryAction(AnimationAccessor<LibraryAction> id,Spec spec){
            super(spec.blend(),id,Armatures.BIPED);this.spec=spec;
            addProperty(ActionAnimationProperty.MOVE_ON_LINK,false);
            addProperty(ActionAnimationProperty.MOVE_VERTICAL,false);
            addProperty(ActionAnimationProperty.STOP_MOVEMENT,true);
        }
        @Override public void loadAnimation(){
            super.loadAnimation();
            if(Math.abs(animationClip.getClipTime()-spec.duration())>.002||getProperty(ActionAnimationProperty.COORD).isEmpty())
                throw new IllegalStateException("Invalid mocap duration/Coord "+spec.id());
            if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)
                for(int i=0;i<Armatures.BIPED.get().getJointNumber();i++){
                    var joint=Armatures.BIPED.get().searchJointById(i);
                    if(joint!=null&&!animationClip.hasJointTransform(joint.getName()))throw new IllegalStateException("Missing mocap joint "+joint.getName());
                }
            LogUtils.getLogger().info("SAO_MOCAP_LOADED id={} duration={}",spec.id(),spec.duration());
        }
        @Override public float getPlaySpeed(LivingEntityPatch<?> actor,DynamicAnimation animation){return 1;}
        @Override public void correctRootJoint(DynamicAnimation animation,Pose pose,LivingEntityPatch<?> actor,float time,float partialTicks){}
        @Override public void correctRawZCoord(LivingEntityPatch<?> actor,Pose pose,float time){}
        @Override protected Vec3 getCoordVector(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){
            if(!(actor.getOriginal() instanceof net.minecraft.world.entity.player.Player p)||!p.isCreative()||!p.onGround()
                ||p.isPassenger()||p.getAbilities().flying||p.isInWater()||animation.get().isLinkAnimation())return Vec3.ZERO;
            var player=actor.getAnimator().getPlayerFor(animation);if(player==null)return Vec3.ZERO;
            float a=Math.max(0,Math.min(spec.duration(),player.getPrevElapsedTime()));
            float b=Math.max(0,Math.min(spec.duration(),player.getElapsedTime()));
            if(b<a||b-a>.101)return Vec3.ZERO;
            var before=getCoord().getInterpolatedTranslation(a);var after=getCoord().getInterpolatedTranslation(b);
            var step=local(actor.getYRot(),after.x-before.x,after.z-before.z);
            if(Boolean.getBoolean("sao.mocapProbe")&&(int)(a*2)!=(int)(b*2))
                LogUtils.getLogger().info("SAO_MOCAP_STEP id={} server={} time={} coord={}/{} yaw={} step={}",spec.id(),actor.getOriginal() instanceof ServerPlayer,b,after.x,after.z,actor.getYRot(),step);
            if(!Double.isFinite(step.lengthSqr())||step.lengthSqr()>1.5*1.5)return Vec3.ZERO;
            // Reuse the existing per-step collision, support and town guard.
            // Physical travel has exactly one owner: Epic Fight's move().
            if(actor.getOriginal() instanceof ServerPlayer server&&!clearPreviewCorridor(server,step))return Vec3.ZERO;
            var box=p.getBoundingBox().move(step);
            return p.level().hasChunkAt(p.blockPosition())&&p.level().noCollision(p,box)?step:Vec3.ZERO;
        }
    }
}
