package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.StudioMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import java.lang.reflect.*;
import java.util.*;

/** Optional, version-checked bridge for Iris 1.21.1's internal PBR loader.
 * The mod still runs without Iris. Do not change global texture formats,
 * replace render types, or take ownership of other mods' dynamic textures.
 * The Iris holder owns companion texture lifetime after successful handoff. */
final class StudioIrisMaterials {
    private record Key(StudioMaterial.Maps maps,StudioMaterial.Settings settings,boolean slim,boolean protectFace){}
    private record Hooks(Object api,Method shaders,Method format,Method formatName,
                         Object manager,Method invalidate,Method load,Method notifyChange,
                         Method normal,Method specular){}
    private static Hooks hooks;
    private static boolean attempted,failed,active;
    private static Key key;
    private static StudioMaterial.LabPbr prepared;
    private static final Map<ResourceLocation,StudioPbrSkinTexture> configured=new HashMap<>();
    private static final Set<ResourceLocation> ready=new HashSet<>();
    private static String status="Vertex surface lighting";
    private StudioIrisMaterials(){}
    static String status(){return status;}
    static boolean shaderMapped(Minecraft c){
        return active&&!(c.screen instanceof HdAvatarScreen)&&ready.contains(HdAvatarSkins.texture());
    }
    private static Class<?> iris(String name)throws ClassNotFoundException{return Class.forName("net.irisshaders.iris."+name);}
    private static Hooks hooks()throws ReflectiveOperationException{
        Class<?> api=iris("api.v0.IrisApi"),format=iris("pbr.format.TextureFormat"),formats=iris("pbr.format.TextureFormatLoader");
        Class<?> manager=iris("pbr.texture.PBRTextureManager"),registry=iris("pbr.loader.PBRTextureLoaderRegistry"),loader=iris("pbr.loader.PBRTextureLoader");
        Class<?> consumer=iris("pbr.loader.PBRTextureLoader$PBRTextureConsumer");
        var resolved=new Hooks(api.getMethod("getInstance").invoke(null),api.getMethod("isShaderPackInUse"),
            formats.getMethod("getFormat"),format.getMethod("name"),
            manager.getField("INSTANCE").get(null),manager.getMethod("onDeleteTexture",int.class),
            manager.getMethod("getOrLoadHolder",int.class),manager.getMethod("notifyPBRTexturesChanged"),
            consumer.getMethod("acceptNormalTexture",AbstractTexture.class),consumer.getMethod("acceptSpecularTexture",AbstractTexture.class));
        Object proxy=Proxy.newProxyInstance(loader.getClassLoader(),new Class<?>[]{loader},(self,method,args)->{
            if(method.getDeclaringClass()==Object.class)return switch(method.getName()){
                case "toString"->"SAO Studio player LabPBR loader";case "hashCode"->System.identityHashCode(self);case "equals"->self==args[0];default->null;};
            if(!method.getName().equals("load")||args==null||args.length!=3||!(args[0] instanceof StudioPbrSkinTexture skin))return null;
            transfer(resolved,skin,args[2]);return null;
        });
        registry.getMethod("register",Class.class,loader).invoke(registry.getField("INSTANCE").get(null),StudioPbrSkinTexture.class,proxy);
        return resolved;
    }
    private static DynamicTexture map(StudioMaterial.LabPbr data,boolean normal){
        int n=data.size();NativeImage image=new NativeImage(n,n,false);
        try{
            for(int y=0;y<n;y++)for(int x=0;x<n;x++)image.setPixelRGBA(x,y,normal?data.normal(x,y):data.specular(x,y));
            var texture=new DynamicTexture(image);image=null;return texture;
        }finally{if(image!=null)image.close();}
    }
    private static void transfer(Hooks h,StudioPbrSkinTexture skin,Object consumer)throws ReflectiveOperationException{
        var data=skin.surface;if(data==null)return;
        DynamicTexture n=null,s=null;boolean transferred=false;
        try{
            n=map(data,true);s=map(data,false);
            h.normal.invoke(consumer,n);h.specular.invoke(consumer,s);
            skin.loaded=data;transferred=true;
        }finally{
            if(!transferred){if(n!=null)n.close();if(s!=null)s.close();}
        }
    }
    private static void invalidate(StudioPbrSkinTexture skin)throws ReflectiveOperationException{
        skin.loaded=null;hooks.invalidate.invoke(hooks.manager,skin.getId());
    }
    /** Tick-side preparation. A 512-square pair is at most 2 MiB. Four
     * player atlases (base, grade, half, closed) mean at most 8 MiB of
     * companion RGBA texture allocation, apart from source/eye textures.
     * A subsequent Iris resource reload can rebuild from the cached arrays. */
    static void sync(Minecraft c){
        if(!ModList.get().isLoaded("iris")||failed)return;
        try{
            if(!attempted){attempted=true;hooks=hooks();}
            Object format=hooks.format.invoke(null);
            boolean lab=format!=null&&"lab-pbr".equals(hooks.formatName.invoke(format));
            boolean shaders=Boolean.TRUE.equals(hooks.shaders.invoke(hooks.api));
            var style=c.screen instanceof HdAvatarScreen editor?editor.draft().studio():AvatarLooks.current().studio();
            Key next=HdAvatarSkins.allowed(c)&&HdAvatarSkins.surfaceMaps()!=null&&style.surface().enabled()&&lab&&shaders
                ?new Key(HdAvatarSkins.surfaceMaps(),style.surface(),HdAvatarSkins.model()==PlayerSkin.Model.SLIM,style.eyes().enabled()):null;
            var wanted=new LinkedHashMap<ResourceLocation,StudioPbrSkinTexture>();
            if(HdAvatarSkins.allowed(c)){
                var ids=new ArrayList<ResourceLocation>();if(HdAvatarSkins.baseTexture()!=null)ids.add(HdAvatarSkins.baseTexture());
                ids.addAll(StudioTextures.textureIds());
                for(var id:ids)if(c.getTextureManager().getTexture(id) instanceof StudioPbrSkinTexture skin)wanted.put(id,skin);
            }
            // Released source/eye textures are owned by Minecraft and Iris;
            // do not getId() on a deleted texture or recreate it.
            configured.keySet().retainAll(wanted.keySet());ready.retainAll(wanted.keySet());
            boolean changed=!Objects.equals(key,next);
            if(changed){key=next;prepared=next==null?null:StudioMaterial.labPbr(next.maps,next.settings,next.slim,next.protectFace);}
            boolean notified=false;
            for(var entry:wanted.entrySet()){
                var id=entry.getKey();var skin=entry.getValue();
                if(configured.get(id)==skin&&skin.surface==prepared)continue;
                skin.surface=prepared;invalidate(skin);ready.remove(id);configured.put(id,skin);
                if(prepared!=null){
                    // Ask Iris to create the real texture holder now, not
                    // on each frame. Its loader restores texture binding.
                    hooks.load.invoke(hooks.manager,skin.getId());
                    if(skin.loaded==prepared)ready.add(id);
                }
                notified=true;
            }
            if(notified)hooks.notifyChange.invoke(null);
            active=prepared!=null&&!ready.isEmpty();
            status=active?"Iris LabPBR linked":!shaders?"Vertex surface lighting":!lab?"LabPBR format required":"Vertex surface fallback";
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            failed=true;active=false;ready.clear();key=null;prepared=null;status="Iris unsupported; vertex fallback";
            for(var skin:configured.values()){
                skin.surface=null;
                try{if(hooks!=null)invalidate(skin);}catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
            }
            configured.clear();
            LogUtils.getLogger().warn("Optional SAO Iris material bridge unavailable; using existing vertex lighting",ex);
        }
    }
}
