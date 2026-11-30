package dev.anjo7778.sao.world;

import dev.anjo7778.sao.network.MasteryNetwork;
import dev.anjo7778.sao.simulation.CharacterProgress.Attribute;
import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.CharacterProgress.Source;
import dev.anjo7778.sao.simulation.WeaponMasteryTree;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Status;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;
import java.util.function.Consumer;

/** Exercises the actual save format and packet codecs, including old worlds and failed/replayed requests. */
@GameTestHolder("sao")
@PrefixGameTestTemplate(false)
public final class WeaponMasteryTests {
    private static final String FUNDAMENTALS="sao:sword_fundamentals",EDGE="sao:sword_edge",
        STEADY="sao:sword_steady",RESOLVE="sao:sword_resolve",MASTER="sao:sword_master";

    @GameTest(template="empty")
    public static void legacySchemasPreserveEarnedProgress(GameTestHelper helper){
        var registries=helper.getLevel().registryAccess();
        UUID identity=UUID.randomUUID();
        var player=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,identity);
        var npc=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,identity);
        for(int schema=1;schema<=3;schema++){
            // Real historical shapes, not a schema-four object with only its version number changed.
            var root=new CompoundTag();root.putInt("schema",schema);var characters=new ListTag();
            var oldPlayer=legacyCharacter("PLAYER",identity,350,1400);
            var oldNpc=legacyCharacter("NPC",identity,120,50);
            if(schema>=2){
                oldPlayer.putLongArray("discoveries",new long[]{5,6});
                oldPlayer.putLong("craftDay",7);oldPlayer.putInt("craftOperations",8);
                oldNpc.putLongArray("discoveries",new long[]{5});
            }
            if(schema>=3){
                var windows=new CompoundTag();var mining=new CompoundTag();mining.putLong("day",7);mining.putInt("operations",32);
                var metallurgy=new CompoundTag();metallurgy.putLong("day",7);metallurgy.putInt("operations",16);
                windows.put("MINING",mining);windows.put("METALLURGY",metallurgy);oldPlayer.put("workWindows",windows);
            }
            characters.add(oldPlayer);characters.add(oldNpc);root.put("characters",characters);
            var loaded=CharacterProgressData.load(root,registries);
            helper.assertTrue(loaded.state(player).xp()==350&&loaded.state(player).masteryExperience(Mastery.SWORD)==1400
                &&loaded.state(player).mastery(Mastery.SWORD)==8&&loaded.state(player).attributes().get(Attribute.STRENGTH)==2
                &&loaded.state(player).watermarks().get(Source.COMBAT)==7,"Schema "+schema+" preserves earned player XP, attributes and replay watermark");
            helper.assertTrue(loaded.state(npc).xp()==120&&loaded.state(npc).masteryExperience(Mastery.SWORD)==50,
                "Schema "+schema+" preserves the NPC with the same UUID");
            helper.assertTrue(loaded.masteryAllocation(player).equals(WeaponMasteryTree.EMPTY)
                &&loaded.masteryAllocation(npc).equals(WeaponMasteryTree.EMPTY)
                &&WeaponMasteryTree.availablePoints(loaded.masteryAllocation(player),8)==7,"Legacy characters start with no purchases and only earned points");
            var saved=loaded.save(new CompoundTag(),registries);
            helper.assertTrue(saved.getInt("schema")==4,"Migrated progression writes schema four");
            var savedPlayer=entry(saved,"PLAYER",identity);
            for(String field:oldPlayer.getAllKeys())helper.assertTrue(oldPlayer.get(field).equals(savedPlayer.get(field)),
                "Schema "+schema+" preserves historical field "+field);
            var before=loaded.state(player);
            helper.assertTrue(loaded.purchaseMastery(player,FUNDAMENTALS,0).successful(),"Earned legacy sword mastery funds first purchase");
            var reloaded=CharacterProgressData.load(loaded.save(new CompoundTag(),registries),registries);
            helper.assertTrue(reloaded.state(player).equals(before)&&reloaded.masteryAllocation(player).rank(FUNDAMENTALS)==1
                &&reloaded.masteryAllocation(player).revision()==1&&reloaded.masteryAllocation(player).spent()==1,
                "Schema "+schema+" purchase survives reload without changing earned progression");
        }
        helper.succeed();
    }

    @GameTest(template="empty")
    public static void purchasesAreAtomicDurableAndOwnerIsolated(GameTestHelper helper){
        var data=new CharacterProgressData();UUID id=UUID.randomUUID();
        var player=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,id);
        var npc=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,id);
        var other=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,UUID.randomUUID());
        helper.assertTrue(data.purchaseMastery(player,FUNDAMENTALS,0).status()==Status.MASTERY_REQUIRED,"No free point at Sword mastery one");
        helper.assertTrue(data.awardNext(player,Source.COMBAT,300,Mastery.SWORD,300),"Authenticated fixture award reaches Sword mastery four");
        var earned=data.state(player);
        helper.assertTrue(data.purchaseMastery(player,EDGE,0).status()==Status.PREREQUISITE,"Prerequisite checked on server");
        helper.assertTrue(data.purchaseMastery(player,FUNDAMENTALS,0).successful(),"First purchase spends one earned point");
        helper.assertTrue(data.purchaseMastery(player,EDGE,1).successful(),"First edge rank");
        helper.assertTrue(data.purchaseMastery(player,EDGE,1).status()==Status.STALE&&data.masteryAllocation(player).rank(EDGE)==1,
            "Replay of rank-one request cannot buy rank two");
        helper.assertTrue(data.purchaseMastery(player,EDGE,2).successful(),"Second rank requires the new revision");
        var paid=data.masteryAllocation(player);
        helper.assertTrue(paid.revision()==3&&paid.spent()==3&&paid.rank(EDGE)==2,"Revision counts ranks and budget counts costs");
        helper.assertTrue(data.purchaseMastery(player,EDGE,3).status()==Status.MAX_RANK,"Rank cap enforced");
        helper.assertTrue(data.purchaseMastery(player,STEADY,3).status()==Status.NO_POINTS,"Already-spent points cannot be reused");
        helper.assertTrue(data.purchaseMastery(player,MASTER,3).status()==Status.MASTERY_REQUIRED,"Mastery threshold enforced independently of prerequisites");
        helper.assertTrue(data.purchaseMastery(player,"sao:not_a_node",3).status()==Status.UNKNOWN_NODE,"Unknown node cannot debit points");
        helper.assertTrue(data.masteryAllocation(player).equals(paid)&&data.state(player).equals(earned),"Every rejected request leaves all saved state unchanged");

        data.awardNext(npc,Source.COMBAT,300,Mastery.SWORD,1400);
        data.awardNext(other,Source.COMBAT,300,Mastery.SWORD,300);
        helper.assertTrue(data.purchaseMastery(npc,FUNDAMENTALS,0).status()==Status.INVALID_STATE
            &&data.masteryAllocation(npc).equals(WeaponMasteryTree.EMPTY),"First slice refuses NPC allocations despite the same UUID");
        helper.assertTrue(data.purchaseMastery(other,FUNDAMENTALS,0).successful()&&data.masteryAllocation(player).equals(paid),
            "Another player has an independent revision and allocation");

        data.awardNext(player,Source.COMBAT,0,Mastery.SWORD,1100);
        helper.assertTrue(data.state(player).mastery(Mastery.SWORD)==8&&data.purchaseMastery(player,MASTER,3).successful(),"Real additional mastery unlocks master research");
        helper.assertTrue(data.masteryAllocation(player).revision()==4&&data.masteryAllocation(player).spent()==5,
            "Two-point node spends exactly two points but one revision");
        helper.assertTrue(data.purchaseMastery(player,RESOLVE,4).successful()&&data.purchaseMastery(player,RESOLVE,5).successful(),"Remaining two points fund two ranks");
        var allocation=data.masteryAllocation(player);
        helper.assertTrue(WeaponMasteryTree.availablePoints(allocation,8)==0&&Math.abs(WeaponMasteryTree.bonus(allocation,8,.25)-.16)<1.0e-9,
            "The funded wounded branch reaches but never exceeds sixteen percent");
        var registries=helper.getLevel().registryAccess();
        var restored=CharacterProgressData.load(data.save(new CompoundTag(),registries),registries);
        helper.assertTrue(restored.masteryAllocation(player).equals(allocation)&&restored.masteryAllocation(other).rank(FUNDAMENTALS)==1
            &&restored.masteryAllocation(npc).equals(WeaponMasteryTree.EMPTY),"Ranks, revision, spent budget and owner separation survive NBT");
        helper.assertTrue(restored.state(player).equals(data.state(player))&&restored.state(npc).equals(data.state(npc)),"Player and NPC XP survive alongside allocations");
        helper.assertTrue(restored.purchaseMastery(player,RESOLVE,4).status()==Status.STALE&&restored.masteryAllocation(player).equals(allocation),
            "Pre-reload packet cannot replay after world reopen");
        helper.succeed();
    }

    @GameTest(template="empty")
    public static void corruptedAllocationsAreRejectedAndUnknownIdsStayInert(GameTestHelper helper){
        var registries=helper.getLevel().registryAccess();var data=new CharacterProgressData();UUID id=UUID.randomUUID();
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,id);
        data.awardNext(owner,Source.COMBAT,300,Mastery.SWORD,1400);data.purchaseMastery(owner,FUNDAMENTALS,0);
        var valid=data.save(new CompoundTag(),registries);
        var future=valid.copy();var futureTree=tree(future,id);
        futureTree.putLong("revision",2);futureTree.putLong("spent",3);futureTree.getCompound("ranks").putInt("sao:future_sword_trait",1);
        var futureData=CharacterProgressData.load(future,registries);
        helper.assertTrue(futureData.masteryAllocation(owner).rank("sao:future_sword_trait")==1
            &&WeaponMasteryTree.availablePoints(futureData.masteryAllocation(owner),8)==4
            &&Math.abs(WeaponMasteryTree.bonus(futureData.masteryAllocation(owner),8,.5)-.03)<1.0e-9,
            "Unknown stable IDs retain their paid budget but grant no effect");
        helper.assertTrue(CharacterProgressData.load(futureData.save(new CompoundTag(),registries),registries).masteryAllocation(owner)
            .equals(futureData.masteryAllocation(owner)),"Unknown IDs survive another save");
        reject(helper,valid,id,t->t.putLong("revision",-1),"Negative revision");
        reject(helper,valid,id,t->t.putLong("revision",0),"Revision lower than purchased ranks");
        reject(helper,valid,id,t->t.putLong("spent",-1),"Negative spent points");
        reject(helper,valid,id,t->t.putLong("spent",0),"Rank without its paid cost");
        reject(helper,valid,id,t->t.putLong("spent",8),"Spent points beyond earned mastery");
        reject(helper,valid,id,t->t.putLong("spent",2),"Invented extra spend for known nodes");
        reject(helper,valid,id,t->t.getCompound("ranks").putInt(FUNDAMENTALS,0),"Zero persisted rank");
        reject(helper,valid,id,t->t.getCompound("ranks").putInt(FUNDAMENTALS,2),"Rank beyond the node cap");
        reject(helper,valid,id,t->t.getCompound("ranks").putLong(FUNDAMENTALS,1),"Incorrect rank NBT type");
        reject(helper,valid,id,t->{t.getCompound("ranks").remove(FUNDAMENTALS);t.getCompound("ranks").putInt(EDGE,1);},"Missing prerequisite");
        reject(helper,valid,id,t->t.remove("revision"),"Missing revision");
        reject(helper,valid,id,t->{for(int i=0;i<=WeaponMasteryTree.MAX_SAVED_NODES;i++)t.getCompound("ranks").putInt("sao:unknown_"+i,1);},"Oversized saved rank map");
        var wrongType=valid.copy();entry(wrongType,"PLAYER",id).putString("swordTree","corrupt");rejectRoot(helper,wrongType,"Wrong tree NBT type");
        var unearned=valid.copy();entry(unearned,"PLAYER",id).getCompound("mastery").remove("SWORD");rejectRoot(helper,unearned,"Allocation unsupported by real Sword XP");
        var duplicate=valid.copy();var list=duplicate.getList("characters",Tag.TAG_COMPOUND);list.add(list.getCompound(0).copy());rejectRoot(helper,duplicate,"Duplicate durable owner");
        helper.succeed();
    }

    @GameTest(template="empty")
    public static void snapshotsAndRequestsUseBoundedStableIds(GameTestHelper helper){
        var data=new CharacterProgressData();UUID id=UUID.randomUUID();var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,id);
        data.awardNext(owner,Source.COMBAT,0,Mastery.SWORD,150);data.purchaseMastery(owner,FUNDAMENTALS,0);
        var snapshot=new MasteryNetwork.Snapshot(id,true,true,3,150,1,data.masteryAllocation(owner),"Research purchased.");
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),helper.getLevel().registryAccess());
        try{
            MasteryNetwork.Snapshot.CODEC.encode(buffer,snapshot);
            helper.assertTrue(MasteryNetwork.Snapshot.CODEC.decode(buffer).equals(snapshot),"Snapshot round trip preserves exact server budget and named ranks");
            buffer.clear();var request=new MasteryNetwork.Request(WeaponMasteryTree.VERSION,EDGE,1);
            MasteryNetwork.Request.CODEC.encode(buffer,request);
            helper.assertTrue(MasteryNetwork.Request.CODEC.decode(buffer).equals(request),"Request contains only catalog, stable node ID and expected revision");
            buffer.clear();buffer.writeUUID(id);buffer.writeBoolean(true);buffer.writeBoolean(true);
            buffer.writeVarLong(3);buffer.writeVarLong(150);buffer.writeVarLong(1);buffer.writeVarLong(1);buffer.writeVarLong(1);
            buffer.writeVarInt(WeaponMasteryTree.MAX_SAVED_NODES+1);
            boolean rejected=false;try{MasteryNetwork.Snapshot.CODEC.decode(buffer);}catch(IllegalArgumentException expected){rejected=true;}
            helper.assertTrue(rejected,"Oversized payload rejected before allocating an attacker-controlled map");
        }finally{buffer.release();}
        helper.succeed();
    }

    private static CompoundTag legacyCharacter(String kind,UUID id,long xp,long swordXp){
        var n=new CompoundTag();n.putString("kind",kind);n.putUUID("id",id);n.putLong("xp",xp);
        var attributes=new CompoundTag();attributes.putLong("STRENGTH",2);n.put("attributes",attributes);
        var mastery=new CompoundTag();mastery.putLong("SWORD",swordXp);n.put("mastery",mastery);
        var watermarks=new CompoundTag();watermarks.putLong("COMBAT",7);n.put("watermarks",watermarks);return n;
    }
    private static CompoundTag entry(CompoundTag root,String kind,UUID id){
        var list=root.getList("characters",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){var n=list.getCompound(i);if(n.getString("kind").equals(kind)&&n.getUUID("id").equals(id))return n;}
        throw new IllegalArgumentException("Missing test character");
    }
    private static CompoundTag tree(CompoundTag root,UUID id){return entry(root,"PLAYER",id).getCompound("swordTree");}
    private static void reject(GameTestHelper helper,CompoundTag valid,UUID id,Consumer<CompoundTag> mutation,String message){
        var corrupt=valid.copy();mutation.accept(tree(corrupt,id));rejectRoot(helper,corrupt,message);
    }
    private static void rejectRoot(GameTestHelper helper,CompoundTag corrupt,String message){
        boolean rejected=false;
        try{CharacterProgressData.load(corrupt,helper.getLevel().registryAccess());}catch(IllegalArgumentException expected){rejected=true;}
        helper.assertTrue(rejected,message+" must not grant research");
    }
}
