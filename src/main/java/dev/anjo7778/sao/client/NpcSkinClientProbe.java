package dev.anjo7778.sao.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.*;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.world.NpcPopulationData;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.io.InputStreamReader;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Real graphical fixtures in a disposable save. Never included in a release JAR.
 * Pins appearances through the production assignment store; does not test NPC AI. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class NpcSkinClientProbe {
    private static final String PHASE=System.getProperty("sao.npcSkinPhase","off"),WORLD="sao-npc-skins-test";
    private static final UUID MISSING=new UUID(0x53414f,2047),LATE=new UUID(0x53414f,2046);
    private static final ResourceLocation MISSING_SKIN=ResourceLocation.fromNamespaceAndPath("sao","textures/npc/shared/2047.png");
    private static final List<Map<String,Object>> evidence=new ArrayList<>();
    private static final Map<UUID,ResourceLocation> expected=new LinkedHashMap<>();
    private static final Map<UUID,Integer> rendered=new HashMap<>();
    private static final Map<UUID,Integer> capturedWidths=new HashMap<>();
    private static final Set<UUID> frameActors=new HashSet<>();
    private static List<ResourceLocation> textures=List.of();
    private static List<UUID> actors=List.of();
    private static CompletableFuture<?> pending;
    private static int stage,ticks,batch,angle;
    private static long reloadGeneration;
    private static boolean opened,capturePending,captureDone,finished;
    private static String captureName;
    private static ResourceLocation playerTexture;
    private static final List<Double> frameTimes=new ArrayList<>();
    private static long lastFrame;
    private NpcSkinClientProbe(){}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(finished||!(PHASE.equals("write")||PHASE.equals("resume")))return;
        var c=Minecraft.getInstance();
        if(!opened&&c.screen instanceof TitleScreen title){
            opened=true;c.options.renderDistance().set(4);c.options.simulationDistance().set(4);c.options.hideGui=true;
            if(PHASE.equals("write")){
                require(!Files.exists(c.gameDirectory.toPath().resolve("saves/"+WORLD)),"Fresh disposable world required");
                var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
                c.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            }else c.createWorldOpenFlows().openWorld(WORLD,()->{throw new IllegalStateException("NPC test reopen canceled");});
            return;
        }
        if(c.screen instanceof BackupConfirmScreen screen){
            for(var child:screen.children())if(child instanceof Button button&&button.getMessage().getString().equals("I know what I'm doing!")){button.onPress();return;}
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null)return;
        require(++ticks<900,"NPC skin stage timed out: "+stage);
        require(NpcReliefLayer.cacheSize()<=12&&NpcReliefLayer.pendingSize()<=12,"Bounded NPC relief cache and queue");
        if(stage==0){
            var profile=ProfileNetwork.clientSnapshot();if(ticks<80||profile==null||!profile.available())return;
            if(PHASE.equals("resume")){
                readExpected(c);
                require(HdAvatarSkins.size()==1024,"Player custom skin survives NPC save restart");
                expected.forEach((id,skin)->require(skin.equals(NpcSkinCatalog.skin(id)),"Saved appearance restored: "+id));
                require(textures.getFirst().equals(NpcSkinAssignments.get(LATE)),"Logout flushed a new assignment before periodic save");
                evidence.add(Map.of("check","graceful_restart","result","passed","restored_assignments",expected.size()+1));
                LogUtils.getLogger().info("SAO_NPC_SKIN_RESTART_OK count={}",expected.size()+1);
                playerTexture=c.player.getSkin().texture();c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);next(7);return;
            }
            loadTextures(c);
            installPlayerFixture(c);playerTexture=c.player.getSkin().texture();
            require(playerTexture.equals(HdAvatarSkins.texture()),"Player fixture active on actual player");
            var roster=NpcRoster.generate(42,1);
            // Exercise the automatic path before pinning one fresh roster identity per texture.
            var automatic=new HashSet<ResourceLocation>();
            for(var s:roster.subList(0,Math.min(32,roster.size())))automatic.add(NpcSkinCatalog.skin(s.profile().id()));
            require(!automatic.contains(null)&&automatic.size()>12,"Actual small-library selection diversity");
            for(var s:roster){
                UUID id=s.profile().id();if(NpcSkinAssignments.get(id)!=null)continue;
                var skin=textures.get(expected.size());NpcSkinAssignments.remember(id,skin);
                require(skin.equals(NpcSkinCatalog.skin(id)),"Pinned production assignment");expected.put(id,skin);
                if(expected.size()==textures.size())break;
            }
            require(expected.size()==textures.size(),"Enough unassigned real roster identities for artwork fixtures");
            actors=List.copyOf(expected.keySet());
            NpcSkinAssignments.remember(MISSING,MISSING_SKIN);
            require(NpcSkinCatalog.skin(MISSING)==null,"Absent saved texture falls back without rerolling");
            evidence.add(Map.of("check","automatic_selection","result","passed","sample",32,"unique_skins",automatic.size()));
            writeExpected(c);action(c,NpcSkinClientProbe::setup);next(1);return;
        }
        require(playerTexture.equals(c.player.getSkin().texture())&&HdAvatarSkins.size()==1024,"NPCs do not replace player custom texture");
        if(stage==7&&ticks>=30){
            if(!capture(c,"player-1024-isolation-resumed"))return;
            evidence.add(Map.of("check","player_custom_skin_reopen","result","passed","size",1024));
            finish(c);return;
        }
        if(stage==1&&ticks>=20){
            rendered.clear();capturedWidths.clear();frameTimes.clear();lastFrame=0;
            action(c,p->placeBatch(p,batch));next(2);return;
        }
        if(stage==2){
            aim(c);
            if(ticks<45||!batchRendered())return;
            if(!capture(c,String.format(Locale.ROOT,"batch-%02d-%s",batch,angle==0?"front":"back")))return;
            if(angle==0){angle=1;action(c,p->faceBatch(p,180));next(2);return;}
            for(UUID id:batchIds()){
                require(rendered.getOrDefault(id,0)>=2,"Actual NPC renderer frames");
                int width=NpcSkinCatalog.slim(expected.get(id))?3:4;
                require(capturedWidths.getOrDefault(id,0)==width,"Correct arm mesh width for "+expected.get(id));
                evidence.add(Map.of("check","artwork_render","texture",expected.get(id).toString(),"result","observed",
                    "frames",rendered.get(id),"arm_width",width,"front_and_back_captured",true));
            }
            angle=0;
            if(++batch*6<actors.size()){next(1);return;}
            require(NpcReliefLayer.builds()>12,"LRU cache actually churned");
            require(NpcReliefLayer.submittedFrames()>0,"Opaque overlay relief submitted geometry");
            evidence.add(Map.of("check","relief_cache","result","passed","entries",NpcReliefLayer.cacheSize(),
                "builds",NpcReliefLayer.builds(),"submitted_frames",NpcReliefLayer.submittedFrames(),"max_build_ms",NpcReliefLayer.maxBuildNanos()/1e6));
            reloadGeneration=NpcSkinCatalog.generation();pending=c.reloadResourcePacks();next(3);return;
        }
        if(stage==3&&ticks>=20){
            require(NpcSkinCatalog.generation()>reloadGeneration,"Actual resource reload");
            expected.forEach((id,skin)->require(skin.equals(NpcSkinCatalog.skin(id)),"Reload preserves appearance"));
            require(NpcSkinCatalog.skin(MISSING)==null,"Reload preserves missing-asset fallback");
            createRestorePack(c);var packs=c.getResourcePackRepository();packs.reload();
            require(packs.addPack("file/npc-probe-restore"),"Enable isolated restored-asset pack");
            pending=c.reloadResourcePacks();next(4);return;
        }
        if(stage==4&&ticks>=20){
            require(MISSING_SKIN.equals(NpcSkinCatalog.skin(MISSING)),"Restored path recovers saved identity");
            evidence.add(Map.of("check","reload_and_missing_asset_restore","result","passed"));
            require(c.getResourcePackRepository().removePack("file/npc-probe-restore"),"Remove fixture pack");
            pending=c.reloadResourcePacks();next(5);return;
        }
        if(stage==5&&ticks>=20){
            require(NpcSkinCatalog.skin(MISSING)==null,"Removing restored texture falls back safely");
            c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            action(c,p->{require(p.teleportTo(p.serverLevel(),.5,CityPlan.GROUND+8,4.5,Set.of(),0,0),"Player isolation view");});
            next(6);return;
        }
        if(stage==6&&ticks>=20){
            if(!capture(c,"player-1024-isolation"))return;
            evidence.add(Map.of("check","player_custom_skin_isolation","result","passed","size",1024));
            // Add immediately before exit: this must survive LoggingOut, not the 100-tick timer.
            NpcSkinAssignments.remember(LATE,textures.getFirst());finish(c);
        }
    }
    @SubscribeEvent public static void actorRendered(RenderLivingEvent.Post<?,?> event){
        if(!PHASE.equals("write")||stage!=2||!(event.getEntity() instanceof CityNpc npc)||!batchIds().contains(npc.getUUID()))return;
        if(!(event.getRenderer().getModel() instanceof PlayerModel<?> model))throw new IllegalStateException("NPC player rig missing");
        int[] observed={0};model.rightArm.visit(new com.mojang.blaze3d.vertex.PoseStack(),
            (pose,path,index,cube)->observed[0]=Math.round(cube.maxX-cube.minX));int width=observed[0];
        capturedWidths.put(npc.getUUID(),width);rendered.merge(npc.getUUID(),1,Integer::sum);frameActors.add(npc.getUUID());
    }
    @SubscribeEvent public static void rendered(RenderFrameEvent.Post event){
        if(!(PHASE.equals("write")||PHASE.equals("resume"))||(stage!=2&&stage!=6&&stage!=7))return;
        var c=Minecraft.getInstance();
        long now=System.nanoTime();if(lastFrame!=0&&!capturePending)frameTimes.add((now-lastFrame)/1e6);lastFrame=now;
        if(capturePending&&c.screen==null&&c.getOverlay()==null&&(stage==6||stage==7||frameActors.containsAll(batchIds()))){
            try{
                var dir=c.gameDirectory.toPath().resolve("npc-skin-probe");Files.createDirectories(dir);
                try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){image.writeToFile(dir.resolve(captureName+".png"));}
                capturePending=false;captureDone=true;
            }catch(Exception ex){throw new IllegalStateException("NPC screenshot failed",ex);}
        }
        frameActors.clear();
    }
    private static List<UUID> batchIds(){return actors.subList(batch*6,Math.min(actors.size(),batch*6+6));}
    private static boolean batchRendered(){return batchIds().stream().allMatch(id->rendered.getOrDefault(id,0)>3);}
    private static boolean capture(Minecraft c,String label){
        if(captureDone&&label.equals(captureName)){captureDone=false;return true;}
        if(!capturePending){captureName=label;capturePending=true;}return false;
    }
    private static void loadTextures(Minecraft c){
        try(var in=c.getResourceManager().open(ResourceLocation.fromNamespaceAndPath("sao","npc-skins/catalog.json"));var reader=new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)){
            textures=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("skins").asList().stream()
                .map(x->ResourceLocation.parse(x.getAsJsonObject().get("texture").getAsString())).toList();
            require(textures.size()>=20,"Real bundled artwork required");
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();level.setDayTime(6000);int y=CityPlan.GROUND+8;
        for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
            var at=new BlockPos(x,y,z);level.setBlock(at.below(),(x%3==0&&z%3==0?Blocks.SEA_LANTERN:Blocks.SMOOTH_STONE).defaultBlockState(),2);
            for(int dy=0;dy<4;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
        }
        var pop=NpcPopulationData.get(level.getServer());pop.discover(1,42);
        for(UUID id:actors)if(level.getEntity(id) instanceof CityNpc npc)npc.discard();
        require(p.teleportTo(level,.5,y,9.5,Set.of(),180,0),"NPC observation camera");
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,20000,0,false,false));
    }
    private static void placeBatch(ServerPlayer p,int which){
        var level=p.serverLevel();var pop=NpcPopulationData.get(level.getServer());
        for(UUID id:actors)if(level.getEntity(id) instanceof CityNpc npc)npc.discard();
        int i=0;for(UUID id:batchIds()){
            var state=pop.state(1,id);require(state!=null,"Actual roster state");
            var npc=SaoEntities.CITY_NPC.get().create(level);require(npc!=null,"NPC entity creation");npc.bind(state);
            npc.setNoAi(true);npc.setNoGravity(true);npc.moveTo(-4.5+i*2,CityPlan.GROUND+8,.5,0,0);
            npc.yBodyRot=0;npc.yHeadRot=0;
            for(var slot:EquipmentSlot.values())npc.setItemSlot(slot,ItemStack.EMPTY);
            require(level.addFreshEntity(npc),"Actual NPC spawn");i++;
        }
    }
    private static void faceBatch(ServerPlayer p,float yaw){
        for(UUID id:batchIds())if(p.serverLevel().getEntity(id) instanceof CityNpc npc){npc.setYRot(yaw);npc.yBodyRot=yaw;npc.yHeadRot=yaw;}
    }
    private static void aim(Minecraft c){
        c.options.setCameraType(CameraType.FIRST_PERSON);c.player.setYRot(180);c.player.yRotO=180;c.player.setXRot(4);c.player.xRotO=4;
    }
    private static void installPlayerFixture(Minecraft c){
        try{
            var path=c.gameDirectory.toPath().resolve("npc-skin-probe/player-1024.png");Files.createDirectories(path.getParent());
            try(var in=c.getResourceManager().open(textures.getFirst());var original=NativeImage.read(in);var hd=new NativeImage(1024,1024,false)){
                original.resizeSubRectTo(0,0,64,64,hd);hd.writeToFile(path);
            }
            HdAvatarSkins.importSkin(c,path,net.minecraft.client.resources.PlayerSkin.Model.WIDE);
        }catch(Exception ex){throw new IllegalStateException("Player isolation fixture",ex);}
    }
    private static void createRestorePack(Minecraft c){
        try{
            var dir=c.gameDirectory.toPath().resolve("resourcepacks/npc-probe-restore");Files.createDirectories(dir);
            Files.writeString(dir.resolve("pack.mcmeta"),"{\"pack\":{\"pack_format\":34,\"description\":\"Disposable NPC restore fixture\"}}");
            var dest=dir.resolve("assets/sao/"+MISSING_SKIN.getPath());Files.createDirectories(dest.getParent());
            try(var in=c.getResourceManager().open(textures.getFirst())){Files.copy(in,dest,StandardCopyOption.REPLACE_EXISTING);}
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void writeExpected(Minecraft c){
        try{var dir=c.gameDirectory.toPath().resolve("npc-skin-probe");Files.createDirectories(dir);
            var values=new TreeMap<String,String>();expected.forEach((id,skin)->values.put(id.toString(),skin.toString()));
            Files.writeString(dir.resolve("expected.json"),new Gson().toJson(values));
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void readExpected(Minecraft c){
        loadTextures(c);
        try{var json=JsonParser.parseString(Files.readString(c.gameDirectory.toPath().resolve("npc-skin-probe/expected.json"))).getAsJsonObject();
            json.entrySet().forEach(e->expected.put(UUID.fromString(e.getKey()),ResourceLocation.parse(e.getValue().getAsString())));
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void finish(Minecraft c){
        try{
            var result=new LinkedHashMap<String,Object>();result.put("phase",PHASE);result.put("complete",true);result.put("evidence",evidence);
            result.put("scope","Actual NPC rendering, rig dimensions, reload and local appearance persistence; excludes AI/combat acceptance.");
            Files.writeString(c.gameDirectory.toPath().resolve("npc-skin-probe/"+PHASE+".json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));
        }catch(Exception ex){throw new IllegalStateException(ex);}
        LogUtils.getLogger().info("SAO_NPC_SKIN_PROBE_COMPLETE phase={} checks={}",PHASE,evidence.size());finished=true;c.stop();
    }
    private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> action){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(id);require(p!=null,"Server observer");action.accept(p);},server::execute);
    }
    private static void next(int value){stage=value;ticks=0;}
    private static void require(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
}
