package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import org.slf4j.Logger;

/** Local singleplayer cosmetic only. No account skin modifications, packets,
 * remote assets, texture allocation or filesystem I/O from render callbacks.
 * One active full-resolution RGBA texture (at most 256 MiB decoded) plus a bounded import candidate. */
public final class HdAvatarSkins {
    private static final Logger LOG=LogUtils.getLogger();
    private static final int MAGIC=0x53414f01,MAGIC_MAPS=0x53414f02,MAGIC_FACE=0x53414f03;
    private static Path activePath;
    private static ResourceLocation texture;
    private static PlayerSkin.Model model=PlayerSkin.Model.WIDE;
    private static int size;
    private static byte[] current;
    private static StudioMaps.Asset mapAsset=StudioMaps.Asset.EMPTY;
    private static StudioMaterial.Maps surfaceMaps;
    static StudioMaterial.Maps surfaceMaps(){return surfaceMaps;}
    private static StudioFaceOverrides.Prepared faceOverrides;
    static StudioFaceOverrides.Prepared faceOverrides(){return faceOverrides;}
    private static long serial;
    private HdAvatarSkins(){}
    public static boolean allowed(Minecraft c){
        var s=ProfileNetwork.clientSnapshot();
        return c.player!=null&&c.level!=null&&c.getSingleplayerServer()!=null
            &&s!=null&&s.available()&&s.owner().equals(c.player.getUUID())
            &&(c.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                ||c.level.dimension().equals(dev.anjo7778.sao.world.FloorTravel.UPPER));
    }
    private static Path path(Minecraft c){
        UUID id=c.player.getUUID();
        return c.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("sao-avatar").resolve(id+".avatar");
    }
    public static int size(){return size;}
    public static PlayerSkin.Model model(){return model;}
    static ResourceLocation baseTexture(){return texture;}
    public static ResourceLocation texture(){return StudioTextures.visible(texture);}
    public static PlayerSkin override(AbstractClientPlayer entity,PlayerSkin original){
        var c=Minecraft.getInstance();
        if(entity!=c.player||!allowed(c)||texture==null)return original;
        var visible=texture();StudioTextures.noteSkinRead(visible);
        return new PlayerSkin(visible,null,original.capeTexture(),original.elytraTexture(),model,false);
    }
    /** Called on client ticks, not in render. Reload only on world/profile change. */
    public static void sync(Minecraft c){
        if(!allowed(c)){
            if(activePath!=null||texture!=null){release(c);activePath=null;}
            return;
        }
        Path next=path(c);
        if(next.equals(activePath))return;
        release(c);activePath=next;
        if(!Files.isRegularFile(next))return;
        try(var in=new DataInputStream(Files.newInputStream(next))){
            int magic=in.readInt();if(magic!=MAGIC&&magic!=MAGIC_MAPS&&magic!=MAGIC_FACE)throw new IOException("Invalid avatar format");
            boolean slim=in.readBoolean();
            int len=in.readInt();
            if(len<33||len>SkinPngRules.MAX_BYTES)throw new IOException("Invalid saved skin size");
            byte[] bytes=new byte[len];in.readFully(bytes);
            var maps=magic==MAGIC_MAPS||magic==MAGIC_FACE?StudioMaps.read(in):StudioMaps.Asset.EMPTY;
            if(magic==MAGIC_FACE)maps=new StudioMaps.Asset(maps.normal(),maps.material(),StudioFaceOverrides.read(in));
            if(in.read()!=-1)throw new IOException("Oversized avatar");
            install(c,bytes,slim?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE,false,maps);
        }catch(Exception ex){LOG.warn("Invalid saved SAO avatar; retaining normal skin",ex);}
    }
    public static void importSkin(Minecraft c,Path file,PlayerSkin.Model selected)throws IOException{
        if(!allowed(c))throw new IOException("Open an Aincrad singleplayer world first");
        if(!Files.isRegularFile(file)||!file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png"))
            throw new IOException("Select a PNG skin");
        byte[] bytes=readPng(file);
        sync(c);install(c,bytes,selected,true);
    }
    /** Staged import: upload one validated candidate, leave the saved PNG unchanged. */
    static void previewImport(Minecraft c,Path file,PlayerSkin.Model selected)throws IOException{
        if(!allowed(c)||!Files.isRegularFile(file)||!file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png"))
            throw new IOException("Select a PNG skin in Aincrad");
        byte[] bytes=readPng(file);
        sync(c);install(c,bytes,selected,false);
    }
    static void previewProject(Minecraft c,StudioAppearanceProject project)throws IOException{
        if(!allowed(c))throw new IOException("Open an Aincrad singleplayer world first");
        sync(c);
        install(c,project.png(),project.slim()?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE,false,project.maps());
    }
    static void previewModel(Minecraft c,PlayerSkin.Model selected)throws IOException{
        if(!allowed(c))throw new IOException("No active avatar");
        sync(c);changeActiveModel(c,selected,false);
    }
    static void previewAccount(Minecraft c)throws IOException{
        if(!allowed(c))throw new IOException("No active avatar");
        sync(c);release(c);activePath=path(c);
    }
    static void commitPreview(Minecraft c)throws IOException{
        if(!allowed(c))throw new IOException("No active avatar");
        sync(c);if(current==null)Files.deleteIfExists(path(c));else persist(path(c),current,model,mapAsset);
    }
    public static void changeModel(Minecraft c,PlayerSkin.Model selected)throws IOException{
        if(!allowed(c))throw new IOException("No active Aincrad avatar");
        sync(c);changeActiveModel(c,selected,true);
    }
    public static void reset(Minecraft c)throws IOException{
        if(!allowed(c))throw new IOException("No active Aincrad avatar");
        Files.deleteIfExists(path(c));release(c);activePath=path(c);
    }
    private static byte[] readPng(Path file)throws IOException{
        long length=Files.size(file);SkinPngRules.validateLength(length,SkinPngRules.MAX_BYTES);
        byte[] bytes=new byte[(int)length];
        try(var in=new DataInputStream(Files.newInputStream(file))){in.readFully(bytes);if(in.read()!=-1)throw new IOException("Skin file changed while reading");}
        return bytes;
    }
    private static void changeActiveModel(Minecraft c,PlayerSkin.Model selected,boolean save)throws IOException{
        if(current==null||selected==model)return;
        var active=c.getTextureManager().getTexture(texture);
        if(!(active instanceof DynamicTexture dynamic)||dynamic.getPixels()==null)throw new IOException("Active texture unavailable");
        // Classic/slim changes reuse the original GPU/CPU image; do not decode
        // or upload a second 8K allocation just to change the UV mesh.
        var relief=SkinReliefRenderer.prepare(dynamic.getPixels(),selected==PlayerSkin.Model.SLIM);
        if(save)persist(path(c),current,selected,mapAsset);
        model=selected;SkinReliefRenderer.activate(relief);
    }
    private static void install(Minecraft c,byte[] bytes,PlayerSkin.Model selected,boolean save)throws IOException{
        install(c,bytes,selected,save,StudioMaps.Asset.EMPTY);
    }
    private static void install(Minecraft c,byte[] bytes,PlayerSkin.Model selected,boolean save,StudioMaps.Asset maps)throws IOException{
        int n=SkinPngRules.dimension(bytes);
        int gpuLimit=com.mojang.blaze3d.systems.RenderSystem.maxSupportedTextureSize();
        if(n>gpuLimit)throw new IOException("GPU texture limit is "+gpuLimit+" pixels; choose a smaller skin");
        NativeImage image=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes));
        DynamicTexture candidate=null;
        ResourceLocation id=ResourceLocation.fromNamespaceAndPath("sao","avatar/local/"+(++serial));
        boolean registered=false;
        try{
            if(image.getWidth()!=n||image.getHeight()!=n)throw new IOException("Decoded dimensions differ from PNG header");
            // Base face/torso pixels must not be entirely transparent. Overlay transparency is preserved.
            int scale=n/64;
            boolean face=false,body=false;
            faceScan:for(int y=8*scale;y<16*scale;y++)for(int x=8*scale;x<16*scale;x++)
                if((image.getPixelRGBA(x,y)>>>24)!=0){face=true;break faceScan;}
            torsoScan:for(int y=20*scale;y<32*scale;y++)for(int x=20*scale;x<28*scale;x++)
                if((image.getPixelRGBA(x,y)>>>24)!=0){body=true;break torsoScan;}
            if(!face||!body)throw new IOException("Missing base face or torso; use a correctly UV-mapped Minecraft skin");
            var relief=SkinReliefRenderer.prepare(image,selected==PlayerSkin.Model.SLIM);
            var preparedMaps=StudioMaps.prepare(image,maps);
            var authoredEyes=StudioFaceOverrides.prepare(image,maps.eyes());
            candidate=new StudioPbrSkinTexture(image);
            image=null; // owned by DynamicTexture
            c.getTextureManager().register(id,candidate);registered=true;
            if(save)persist(path(c),bytes,selected,maps);
            release(c);texture=id;model=selected;size=n;current=bytes;mapAsset=maps;surfaceMaps=preparedMaps;faceOverrides=authoredEyes;SkinReliefRenderer.activate(relief);
            registered=false;candidate=null;
        }finally{
            if(registered)c.getTextureManager().release(id);
            else if(candidate!=null)candidate.close();
            if(image!=null)image.close();
        }
    }
    private static void persist(Path target,byte[] bytes,PlayerSkin.Model model,StudioMaps.Asset maps)throws IOException{
        Files.createDirectories(target.getParent());
        Path tmp=Files.createTempFile(target.getParent(),"avatar-",".tmp");
        try{
            try(var out=new DataOutputStream(Files.newOutputStream(tmp))){
                out.writeInt(maps.eyes().present()?MAGIC_FACE:maps.present()?MAGIC_MAPS:MAGIC);out.writeBoolean(model==PlayerSkin.Model.SLIM);out.writeInt(bytes.length);out.write(bytes);
                if(maps.present())StudioMaps.write(out,maps);
                if(maps.eyes().present())StudioFaceOverrides.write(out,maps.eyes());
            }
            try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private static void release(Minecraft c){
        StudioTextures.clear(c);
        if(texture!=null)c.getTextureManager().release(texture);
        texture=null;current=null;mapAsset=StudioMaps.Asset.EMPTY;surfaceMaps=null;faceOverrides=null;size=0;model=PlayerSkin.Model.WIDE;SkinReliefRenderer.activate(null);
    }
    /** Reload test and explicit recovery; no per-frame texture loading. */
    static void reload(Minecraft c){release(c);activePath=null;sync(c);}
}
