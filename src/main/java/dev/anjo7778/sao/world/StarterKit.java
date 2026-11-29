package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.CharacterIdentity.Starter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.util.*;

/** Explicit new-adventure opt-in; the claim marker lives in player NBT alongside inventory.
 * All validation and item insertion run on the server thread, with no drops or replacement. */
public final class StarterKit {
    private static final String CLAIMED="sao_starter_kit_claimed_v1";
    public enum Result { READY, GRANTED, ALREADY_CLAIMED, NO_SPACE, INELIGIBLE, IDENTITY_REQUIRED }
    private StarterKit(){}
    public static boolean adventure(MinecraftServer server){
        return !server.isDedicatedServer()&&FloorTravel.isAincrad(server)
            &&server.overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise
            &&noise.getBiomeSource() instanceof FloorBiomeSource source&&source.adventureOnboarding();
    }
    public static boolean claimed(ServerPlayer p){return p.getPersistentData().getBoolean(CLAIMED);}
    public static boolean eligible(ServerPlayer p){
        var level=p.serverLevel();
        return adventure(level.getServer())&&level.dimension().equals(Level.OVERWORLD)
            &&CityRules.isCity(level,p.getBlockX(),p.getBlockZ())&&p.isAlive()&&!p.isCreative()&&!p.isSpectator()
            &&p.containerMenu==p.inventoryMenu;
    }
    public static List<ItemStack> items(Starter starter){
        var kit=new ArrayList<ItemStack>();
        kit.add(new ItemStack(switch(starter){case SWORD->Items.STONE_SWORD;case AXE->Items.STONE_AXE;case BOW->Items.BOW;}));
        if(starter==Starter.BOW)kit.add(new ItemStack(Items.ARROW,16));
        kit.add(new ItemStack(Items.LEATHER_CHESTPLATE));kit.add(new ItemStack(Items.LEATHER_BOOTS));
        kit.add(new ItemStack(Items.BREAD,8));return List.copyOf(kit);
    }
    /** Returns a copy of all main slots or no plan. Never overwrites, merges or drops items. */
    public static Optional<List<ItemStack>> plan(List<ItemStack> before,Starter starter){
        if(before.size()!=36)return Optional.empty();
        var result=new ArrayList<ItemStack>(36);before.forEach(s->result.add(s.copy()));
        var free=new ArrayList<Integer>();for(int i=0;i<36;i++)if(result.get(i).isEmpty())free.add(i);
        var kit=items(starter);if(free.size()<kit.size())return Optional.empty();
        for(int i=0;i<kit.size();i++)result.set(free.get(i),kit.get(i));
        return Optional.of(List.copyOf(result));
    }
    public static Result claim(ServerPlayer p){
        if(!eligible(p))return Result.INELIGIBLE;
        if(claimed(p))return Result.ALREADY_CLAIMED;
        var identity=CharacterIdentityData.get(p.serverLevel().getServer()).identity(p.getUUID());
        if(identity==null)return Result.IDENTITY_REQUIRED;
        var inv=p.getInventory();var before=new ArrayList<ItemStack>(36);
        for(int i=0;i<36;i++)before.add(inv.getItem(i));
        var result=plan(before,identity.starter());if(result.isEmpty())return Result.NO_SPACE;
        var after=result.get();for(int i=0;i<36;i++)if(before.get(i).isEmpty()&&!after.get(i).isEmpty())inv.setItem(i,after.get(i));
        p.getPersistentData().putBoolean(CLAIMED,true);
        inv.setChanged();p.containerMenu.broadcastChanges();
        return Result.GRANTED;
    }
    public static void copyOnRespawn(PlayerEvent.Clone event){
        if(event.getOriginal().getPersistentData().getBoolean(CLAIMED))
            event.getEntity().getPersistentData().putBoolean(CLAIMED,true);
        if(event.getOriginal().getPersistentData().getBoolean("sao_epic_defense_initialized_v1"))
            event.getEntity().getPersistentData().putBoolean("sao_epic_defense_initialized_v1",true);
    }
}
