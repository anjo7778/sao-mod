package dev.anjo7778.sao.world;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.item.NativeSteelSword;
import dev.anjo7778.sao.simulation.CharacterProgress;
import dev.anjo7778.sao.simulation.FloorLayout;
import dev.anjo7778.sao.simulation.FloorProgress;
import dev.anjo7778.sao.simulation.MaterialRules.CraftQuality;
import dev.anjo7778.sao.simulation.NpcRoster;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/** Opt-in real dedicated-server save/reopen test; excluded from every release JAR. */
@EventBusSubscriber(modid="sao")
public final class ExpansionPersistenceProbe {
    private static final Logger LOG=LogUtils.getLogger();
    public static final String WORLD="mts-expansion-test";
    private static final UUID GUARDIAN=new UUID(1000,59),MAKER=new UUID(59,1000);
    private static final CharacterProgressData.Owner OWNER=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,MAKER);
    private ExpansionPersistenceProbe(){}
    @SubscribeEvent public static void started(ServerStartedEvent event){
        String phase=System.getProperty("sao.expansionPhase","off");
        if(phase.equals("off"))return;
        var server=event.getServer();
        require(server.isDedicatedServer()&&WORLD.equals(server.getWorldData().getLevelName())
            &&FloorTravel.isAincrad(server)&&server.getPlayerList().getPlayers().isEmpty(),"Isolated dedicated Aincrad fixture only");
        var data=SaoWorldData.get(server);
        var upper=server.getLevel(FloorTravel.UPPER);
        require(upper!=null,"Missing upper realm");
        if(phase.equals("write")){
            require(data.highestUnlocked()==1&&data.availableLimit()==1000&&!data.contentComplete(),"Fresh base campaign");
            // Explicit fixture setup; this is not a thousand real boss fights.
            for(long floor=1;floor<1000;floor++)
                require(data.recordVictory(floor,FloorProgress.Victor.PLAYER),"Fixture progress "+floor);
            require(data.beginGuardian(1000,GUARDIAN)&&data.completeGuardian(1000,GUARDIAN),"Terminal guardian transaction");
            require(data.contentComplete()&&!data.isUnlocked(1001)&&data.highestUnlocked()==1000,"No unavailable floor unlock");
            var pos=marker();
            upper.getChunk(pos.getX()>>4,pos.getZ()>>4);
            require(upper.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState()),"Real terrain modification");
            require(upper.getBlockEntity(pos) instanceof BarrelBlockEntity,"Real barrel");
            var barrel=(BarrelBlockEntity)upper.getBlockEntity(pos);
            barrel.setItem(0,expectedSword());barrel.setChanged();
            require(NpcPopulationData.get(server).discover(1000,42),"Persisted old-floor NPC roster");
            require(CharacterProgressData.get(server).awardNext(OWNER,CharacterProgress.Source.QUEST,1200,CharacterProgress.Mastery.SWORD,850),"Fixture progression award");
            LOG.info("SAO_EXPANSION_WRITE_OK cleared=1000");
        }else if(phase.equals("resume")){
            require(data.availableLimit()==10000&&data.highestUnlocked()==1001&&!data.contentComplete(),"Startup loader must resume completed campaign");
            require(data.isUnlocked(1000)&&data.isUnlocked(1001)&&!data.isUnlocked(1002)&&!data.isUnlocked(10001),"Only next floor unlocked");
            require(data.activeGuardian()==null&&!data.completeGuardian(1000,GUARDIAN)&&!data.recordVictory(1000,FloorProgress.Victor.PLAYER),"Old victory cannot replay");
            verifyRetained(server);
            for(long floor:new long[]{1000,1001,10000}){
                var c=FloorLayout.center(floor);
                var arrival=FloorTravel.safeArrival(upper,c.x(),c.z());
                require(arrival!=null&&FloorTravel.isOutdoorArrival(upper,arrival)
                    &&FloorTravel.currentFloor(upper,arrival.getX(),arrival.getZ())==floor,"Actual generated safe landing "+floor);
                LOG.info("SAO_EXPANSION_LANDING_OK floor={}",floor);
            }
            require(upper.getForcedChunks().isEmpty(),"No permanent upper realm tickets");
            LOG.info("SAO_EXPANSION_RESUME_OK frontier=1001 limit=10000");
        }else throw new IllegalArgumentException("Unknown expansion probe phase");
        // Graceful shutdown flushes the actual saved data and chunk files.
        server.halt(false);
    }
    public static void verifyRetained(MinecraftServer server){
        var upper=server.getLevel(FloorTravel.UPPER);require(upper!=null,"Upper dimension");
        var pos=marker();upper.getChunk(pos.getX()>>4,pos.getZ()>>4);
        require(upper.getBlockState(pos).is(Blocks.BARREL)&&upper.getBlockEntity(pos) instanceof BarrelBlockEntity,"Old terrain and block entity retained");
        var barrel=(BarrelBlockEntity)upper.getBlockEntity(pos);
        require(ItemStack.matches(barrel.getItem(0),expectedSword()),"Exact named forged sword, maker, quality, wear and attributes retained");
        var npc=NpcRoster.generate(42,1000).getFirst().profile();
        var state=NpcPopulationData.get(server).state(1000,npc.id());
        require(state!=null&&state.profile().name().equals(npc.name()),"NPC identity retained");
        var xp=CharacterProgressData.get(server).state(OWNER);
        require(xp.xp()==1200&&xp.masteryExperience(CharacterProgress.Mastery.SWORD)==850,"Character progression retained");
        LOG.info("SAO_EXPANSION_RETAINED_OK terrain equipment npc mastery");
    }
    private static BlockPos marker(){var c=FloorLayout.center(1000);return new BlockPos(c.x()+12,60,c.z()+12);}
    private static ItemStack expectedSword(){
        var stack=NativeSteelSword.forged(CraftQuality.MASTERWORK,MAKER,"Expansion Test Smith");
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("Old World Oath"));
        stack.setDamageValue(37);return stack;
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
