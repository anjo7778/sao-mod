package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.compat.EpicCityNpcPatch;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.client.mesh.HumanoidMesh;
import yesman.epicfight.client.renderer.patched.entity.PHumanoidRenderer;
import yesman.epicfight.client.renderer.patched.layer.EmptyLayer;

/** Optional native combat renderer. The existing catalog still owns appearance;
 * Epic Fight supplies the animated mesh, item grips and armor transforms. */
public final class EpicCityNpcRenderer extends PHumanoidRenderer<CityNpc,EpicCityNpcPatch,
        PlayerModel<CityNpc>,CityNpcRenderer,HumanoidMesh> {
    private static boolean initialized;

    /** Called only from the existing client renderer registration, with Epic Fight present. */
    static void init(){
        if(initialized)return;
        initialized=true;
        EpicFightClientEventHooks.Registry.ADD_PATCHED_ENTITY.registerEvent(event->
            event.addPatchedEntityRenderer(SaoEntities.CITY_NPC.get(),type->
                new EpicCityNpcRenderer(event.getContext(),type).initLayerLast(event.getContext(),type)),
            "sao:city_npc_renderer");
        NeoForge.EVENT_BUS.addListener(EpicNpcSkinRelief::tick);
    }

    private EpicCityNpcRenderer(EntityRendererProvider.Context context,EntityType<?> type){
        super(Meshes.BIPED,context,type);
        // These two layers need their actual animated joints/skin triangles,
        // rather than Epic Fight's Root-only fallback for unknown vanilla layers.
        addPatchedLayer(CityNpcRenderer.CosmeticLayer.class,new EmptyLayer<>());
        addPatchedLayer(NpcReliefLayer.class,new EmptyLayer<>());
    }

    @Override public AssetAccessor<HumanoidMesh> getMeshProvider(EpicCityNpcPatch patch){
        return NpcSkinCatalog.slim(NpcSkinCatalog.skin(patch.getOriginal().getUUID()))?Meshes.ALEX:Meshes.BIPED;
    }

    @Override protected void renderLayer(LivingEntityRenderer<CityNpc,PlayerModel<CityNpc>> renderer,
            EpicCityNpcPatch patch,CityNpc actor,OpenMatrix4f[] poses,MultiBufferSource buffers,
            PoseStack pose,int light,float partial){
        super.renderLayer(renderer,patch,actor,poses,buffers,pose,light,partial);
        var camera=Minecraft.getInstance().getCameraEntity();
        if(actor.isInvisible()||camera==null||poses==null)return;
        if(actor.distanceToSqr(camera)<=24*24)cosmetics(actor,patch.getArmature(),poses,pose,buffers,light,partial);
        if(renderer instanceof CityNpcRenderer cityRenderer)
            EpicNpcSkinRelief.render(actor,cityRenderer.modelFor(actor),getMeshProvider(patch).get(),
                patch.getArmature(),poses,pose,buffers,light);
    }

    private static void cosmetics(CityNpc actor,Armature armature,OpenMatrix4f[] poses,
            PoseStack pose,MultiBufferSource buffers,int light,float partial){
        var appearance=actor.appearance();
        if(!appearance.hasGeometry())return;
        boolean drawn=false;
        var head=joint(armature,poses,"Head");
        if(head!=null){
            pose.pushPose();
            try{
                MathUtils.mulStack(pose,new OpenMatrix4f().scale(new Vec3f(-1,-1,1)).mulFront(head).translate(0,.02f,0));
                drawn|=AvatarGeometry.renderHead(actor,appearance,pose,buffers,light);
            }finally{pose.popPose();}
        }
        var chest=joint(armature,poses,"Chest");
        if(chest!=null){
            pose.pushPose();
            try{
                MathUtils.mulStack(pose,new OpenMatrix4f().scale(new Vec3f(-1,-1,1)).mulFront(chest));
                pose.translate(0,-.4,0);
                drawn|=AvatarGeometry.renderBody(actor,appearance,pose,buffers,light,partial);
            }finally{pose.popPose();}
        }
        if(drawn)CityNpcRenderer.cosmeticSubmitted(actor);
    }

    private static OpenMatrix4f joint(Armature armature,OpenMatrix4f[] poses,String name){
        var joint=armature.searchJointByName(name);
        return joint==null||joint.getId()<0||joint.getId()>=poses.length?null:poses[joint.getId()];
    }
}
