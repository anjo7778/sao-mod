package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.FrenzyBoar;
import dev.anjo7778.sao.item.SaoItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.*;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** First authored named field rewards. Normal monsters never drop these just for being killed. */
public final class NamedGearRewards {
    private static final String ELITE="sao_named_gear_elite";
    private static final ResourceLocation LEGENDARY=ResourceLocation.fromNamespaceAndPath("sao","wildwood_fang");
    private static final ResourceLocation UNIQUE=ResourceLocation.fromNamespaceAndPath("sao","eclipse_fang");
    private NamedGearRewards(){}
    static void promote(ServerLevel level,FrenzyBoar boar){
        long floor=FloorTravel.currentFloor(level,boar.getBlockX(),boar.getBlockZ());
        if(floor<25||boar.getRandom().nextInt(150)!=0)return;
        boolean unique=floor>=60&&boar.getRandom().nextInt(4)==0&&!UniqueGearData.get(level.getServer()).issued(UNIQUE);
        boar.getPersistentData().putString(ELITE,unique?"unique":"legendary");
        boar.setCustomName(Component.literal(unique?"Eclipse Boar":"Wildwood Alpha"));
        boar.setCustomNameVisible(true);
        var health=boar.getAttribute(Attributes.MAX_HEALTH);if(health!=null)health.setBaseValue(unique?64:48);
        var attack=boar.getAttribute(Attributes.ATTACK_DAMAGE);if(attack!=null)attack.setBaseValue(unique?8:6);
        boar.setHealth(boar.getMaxHealth());
    }
    static ItemStack reward(ServerLevel level,boolean unique){
        var stack=new ItemStack(SaoItems.STEEL_SWORD.get());
        var tag=new CompoundTag();var design=new CompoundTag();
        design.putString("id",(unique?UNIQUE:LEGENDARY).toString());
        design.putString("rarity",unique?"UNIQUE":"LEGENDARY");tag.put("sao_design",design);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(unique?"Eclipse Fang":"Wildwood Fang"));
        var registry=level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var enchants=new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchants.set(registry.getHolderOrThrow(Enchantments.SHARPNESS),unique?4:3);
        enchants.set(registry.getHolderOrThrow(Enchantments.UNBREAKING),unique?3:2);
        stack.set(DataComponents.ENCHANTMENTS,enchants.toImmutable());
        return stack;
    }
    public static void drops(LivingDropsEvent event){
        if(event.isCanceled()||!(event.getEntity() instanceof FrenzyBoar boar)||!(boar.level() instanceof ServerLevel level)
            ||DeveloperSwordTest.isDummy(boar)||!BoarSpawns.allowedArea(level,boar.getBlockX(),boar.getBlockZ()))return;
        String type=boar.getPersistentData().getString(ELITE);
        if(!type.equals("legendary")&&!type.equals("unique"))return;
        long floor=FloorTravel.currentFloor(level,boar.getBlockX(),boar.getBlockZ());
        if(floor<25||type.equals("unique")&&floor<60)return;
        var killer=event.getSource().getEntity();
        if(killer instanceof CityNpc npc){
            if(!NpcGearLoot.markedFor(boar,npc,level))return;
        }else if(!(killer instanceof ServerPlayer player)||player.isCreative()||player.isSpectator()
            ||player.serverLevel()!=level||FloorTravel.currentFloor(level,player.getBlockX(),player.getBlockZ())!=floor)return;
        boar.getPersistentData().remove(ELITE);
        boolean unique=type.equals("unique")&&UniqueGearData.get(level.getServer()).claim(UNIQUE);
        var item=reward(level,unique);
        event.getDrops().add(new ItemEntity(level,boar.getX(),boar.getY(),boar.getZ(),item));
    }
}
