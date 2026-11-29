package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.simulation.SwordSkillProgress;
import dev.anjo7778.sao.simulation.SwordSkillProgress.State;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Durable, bounded, per-identity technique counters. No client mutation. */
public final class SwordSkillData extends SavedData {
    private static final Factory<SwordSkillData> FACTORY=new Factory<>(SwordSkillData::new,SwordSkillData::load,null);
    private final Map<CharacterProgressData.Owner,State> records=new LinkedHashMap<>();
    public static SwordSkillData get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_sword_skills");
    }
    static CharacterProgressData.Owner owner(LivingEntity actor){
        return new CharacterProgressData.Owner(actor instanceof CityNpc?CharacterProgressData.Kind.NPC:CharacterProgressData.Kind.PLAYER,actor.getUUID());
    }
    public State state(CharacterProgressData.Owner owner){return records.getOrDefault(owner,SwordSkillProgress.EMPTY);}
    private static long mastery(LivingEntity actor,ServerLevel level){
        return CharacterProgressData.get(level.getServer()).state(owner(actor)).mastery(Mastery.SWORD);
    }
    public static boolean learned(LivingEntity actor,ServerLevel level,Skill skill){
        if(skill==null)return false;
        if(actor instanceof ServerPlayer p){
            var test=DeveloperSwordTest.session(p);
            if(test!=null)return test.rank(skill)>0;
        }
        return SwordSkillProgress.learned(get(level.getServer()).state(owner(actor)),skill,mastery(actor,level));
    }
    public static net.minecraft.network.chat.Component skillName(Skill skill){
        return net.minecraft.network.chat.Component.translatable("skill.sao."+skill.name().toLowerCase(Locale.ROOT));
    }
    public static net.minecraft.network.chat.Component lockedMessage(Skill skill,long mastery){
        if(!skill.unlocked(mastery))return net.minecraft.network.chat.Component.translatable("message.sao.control.mastery",skill.mastery);
        var parent=SwordSkillProgress.prerequisite(skill);
        return net.minecraft.network.chat.Component.translatable("message.sao.control.skill_prerequisite",
            parent==null?skillName(skill):skillName(parent),SwordSkillProgress.entryRank(skill));
    }
    static double damageMultiplier(LivingEntity actor,ServerLevel level,Skill skill){
        if(skill==null)return 1;
        if(actor instanceof ServerPlayer p){var test=DeveloperSwordTest.session(p);if(test!=null)return SwordSkillProgress.multiplier(test.rank(skill));}
        return SwordSkillProgress.multiplier(SwordSkillProgress.rank(get(level.getServer()).state(owner(actor)),skill,mastery(actor,level)));
    }
    static void complete(LivingEntity actor,ServerLevel level,Skill skill){
        if(!(actor instanceof ServerPlayer||actor instanceof CityNpc)||skill==null||actor instanceof ServerPlayer p&&p.isCreative())return;
        var data=get(level.getServer());
        var id=owner(actor);
        long mastery=mastery(actor,level);
        int oldRank=SwordSkillProgress.rank(data.state(id),skill,mastery);
        if(!data.recordConfirmed(id,skill,mastery,level.getServer().overworld().getGameTime()))return;
        int newRank=SwordSkillProgress.rank(data.state(id),skill,mastery);
        if(actor instanceof ServerPlayer p){
            dev.anjo7778.sao.network.ProfileNetwork.push(p);
            if(newRank>oldRank)p.displayClientMessage(net.minecraft.network.chat.Component.translatable("skill.sao."+skill.name().toLowerCase(Locale.ROOT))
                .append(net.minecraft.network.chat.Component.literal(" proficiency rank "+newRank+" reached!")),false);
        }
    }
    /** Server integration only; the resolver has already confirmed the complete action. */
    public boolean recordConfirmed(CharacterProgressData.Owner owner,Skill skill,long mastery,long tick){
        Objects.requireNonNull(owner);
        State before=state(owner),after=SwordSkillProgress.complete(before,skill,mastery,tick);
        if(after==before)return false;
        records.put(owner,after);setDirty();return true;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider regs){
        root.putInt("schema",1);
        var entries=new ListTag();
        records.forEach((id,state)->{
            var n=new CompoundTag();n.putString("kind",id.kind().name());n.putUUID("id",id.id());
            n.putLong("lastTick",state.lastTick());var counts=new CompoundTag();
            for(Skill skill:Skill.values())if(state.uses(skill)>0)counts.putInt(skill.name(),state.uses(skill));
            n.put("uses",counts);entries.add(n);
        });
        root.put("characters",entries);return root;
    }
    public static SwordSkillData load(CompoundTag root,HolderLookup.Provider regs){
        if(root.getInt("schema")!=1||!root.contains("characters",Tag.TAG_LIST))throw new IllegalArgumentException("Unknown sword technique schema");
        var result=new SwordSkillData();var entries=root.getList("characters",Tag.TAG_COMPOUND);
        for(int i=0;i<entries.size();i++){
            var n=entries.getCompound(i);
            if(!n.hasUUID("id")||!n.contains("lastTick",Tag.TAG_LONG)||!n.contains("uses",Tag.TAG_COMPOUND))
                throw new IllegalArgumentException("Invalid sword technique entry");
            var id=new CharacterProgressData.Owner(CharacterProgressData.Kind.valueOf(n.getString("kind")),n.getUUID("id"));
            var counts=new ArrayList<>(Collections.nCopies(Skill.values().length,0));
            var saved=n.getCompound("uses");
            for(String name:saved.getAllKeys()){
                Skill skill=Skill.valueOf(name);
                if(!saved.contains(name,Tag.TAG_INT))throw new IllegalArgumentException("Invalid sword use count");
                counts.set(skill.ordinal(),saved.getInt(name));
            }
            var state=new State(counts,n.getLong("lastTick"));
            if(state.empty()||result.records.put(id,state)!=null)throw new IllegalArgumentException("Invalid or duplicate sword identity");
        }
        return result;
    }
}
