package dev.anjo7778.sao.network;

import dev.anjo7778.sao.simulation.CharacterProgress.*;
import dev.anjo7778.sao.world.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

/** Only server-owned character state is synchronized. No client-authoritative XP or attributes. */
public final class ProfileNetwork {
    private ProfileNetwork(){}
    private static final Map<ServerPlayer,Long> LAST_ALLOCATION=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> LAST_READ=new WeakHashMap<>();
    private static volatile Snapshot clientSnapshot;
    private static volatile IdentitySnapshot identitySnapshot;
    private static final Map<ServerPlayer,Long> LAST_IDENTITY=new WeakHashMap<>();
    public static IdentitySnapshot identitySnapshot(){return identitySnapshot;}
    public static void requestIdentity(){PacketDistributor.sendToServer(new IdentityRequest(0,"",""));}
    public static void beginAdventure(){PacketDistributor.sendToServer(new IdentityRequest(2,"",""));}
    public static void confirmIdentity(dev.anjo7778.sao.simulation.CharacterIdentity identity){
        PacketDistributor.sendToServer(new IdentityRequest(1,identity.name(),identity.starter().id));
    }
    private static long actionSequence;
    public static Snapshot clientSnapshot(){return clientSnapshot;}
    public static void clearClient(){clientSnapshot=null;identitySnapshot=null;}
    public static void request(){PacketDistributor.sendToServer(new Request(0,-1));}
    public static void allocate(Attribute a){PacketDistributor.sendToServer(new Request(++actionSequence,a.ordinal()));}
    public record Request(long sequence,int attribute) implements CustomPacketPayload{
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","profile_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,p)->{b.writeLong(p.sequence());b.writeVarInt(p.attribute());},
            b->new Request(b.readLong(),b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record Snapshot(UUID owner,boolean available,String name,long floor,long level,long xp,long into,long required,long unspent,
                           List<Long> attributes,List<Long> masteries,List<Long> masteryXp,List<Integer> swordUses,int testMastery,List<Integer> testRanks) implements CustomPacketPayload{
        public Snapshot{
            attributes=List.copyOf(attributes);masteries=List.copyOf(masteries);masteryXp=List.copyOf(masteryXp);swordUses=List.copyOf(swordUses);testRanks=List.copyOf(testRanks);
            if(owner==null||name==null||name.length()>80||attributes.size()!=Attribute.values().length
                ||masteries.size()!=Mastery.values().length||masteryXp.size()!=Mastery.values().length
                ||swordUses.size()!=dev.anjo7778.sao.simulation.SwordActions.Skill.values().length
                ||swordUses.stream().anyMatch(n->n<0||n>dev.anjo7778.sao.simulation.SwordSkillProgress.MAX_USES)
                ||testMastery< -1||testMastery>1000||testRanks.size()!=swordUses.size()||testRanks.stream().anyMatch(n->n<0||n>5))throw new IllegalArgumentException("Invalid profile snapshot");
        }
        public Snapshot(UUID owner,boolean available,String name,long floor,long level,long xp,long into,long required,long unspent,
                        List<Long> attributes,List<Long> masteries,List<Long> masteryXp){
            this(owner,available,name,floor,level,xp,into,required,unspent,attributes,masteries,masteryXp,dev.anjo7778.sao.simulation.SwordSkillProgress.EMPTY.uses(),-1,Collections.nCopies(dev.anjo7778.sao.simulation.SwordActions.Skill.values().length,0));
        }
        public Snapshot(UUID owner,boolean available,String name,long floor,long level,long xp,long into,long required,long unspent,
                        List<Long> attributes,List<Long> masteries,List<Long> masteryXp,List<Integer> swordUses){
            this(owner,available,name,floor,level,xp,into,required,unspent,attributes,masteries,masteryXp,swordUses,-1,Collections.nCopies(swordUses.size(),0));
        }
        public boolean swordTest(){return testMastery>=1;}
        public long effectiveSwordMastery(){return swordTest()?testMastery:mastery(Mastery.SWORD);}
        public int effectiveSwordRank(dev.anjo7778.sao.simulation.SwordActions.Skill skill){
            return swordTest()?testRanks.get(skill.ordinal()):dev.anjo7778.sao.simulation.SwordSkillProgress.rank(swordUses,skill,mastery(Mastery.SWORD));
        }
        public long attribute(Attribute a){return attributes.get(a.ordinal());}
        public long mastery(Mastery m){return masteries.get(m.ordinal());}
        public long experience(Mastery m){return masteryXp.get(m.ordinal());}
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","profile_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of(
            (b,p)->{
                b.writeUUID(p.owner());b.writeBoolean(p.available());b.writeUtf(p.name(),80);
                b.writeVarLong(p.floor());b.writeVarLong(p.level());b.writeVarLong(p.xp());b.writeVarLong(p.into());
                b.writeVarLong(p.required());b.writeVarLong(p.unspent());
                for(long n:p.attributes())b.writeVarLong(n);
                for(long n:p.masteries())b.writeVarLong(n);
                for(long n:p.masteryXp())b.writeVarLong(n);
                for(int n:p.swordUses())b.writeVarInt(n);
                b.writeVarInt(p.testMastery());for(int n:p.testRanks())b.writeVarInt(n);
            },
            b->new Snapshot(b.readUUID(),b.readBoolean(),b.readUtf(80),b.readVarLong(),b.readVarLong(),b.readVarLong(),
                b.readVarLong(),b.readVarLong(),b.readVarLong(),read(b,Attribute.values().length),
                read(b,Mastery.values().length),read(b,Mastery.values().length),readUses(b),b.readVarInt(),readUses(b)));
        private static List<Integer> readUses(RegistryFriendlyByteBuf b){
            var out=new ArrayList<Integer>();for(var skill:dev.anjo7778.sao.simulation.SwordActions.Skill.values())out.add(b.readVarInt());return out;
        }
        private static List<Long> read(RegistryFriendlyByteBuf b,int count){
            var out=new ArrayList<Long>(count);for(int i=0;i<count;i++)out.add(b.readVarLong());return out;
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record IdentityRequest(int action,String name,String starter) implements CustomPacketPayload{
        public static final Type<IdentityRequest> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","identity_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,IdentityRequest> CODEC=StreamCodec.of(
            (b,p)->{b.writeVarInt(p.action());b.writeUtf(p.name(),48);b.writeUtf(p.starter(),64);},
            b->new IdentityRequest(b.readVarInt(),b.readUtf(48),b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record IdentitySnapshot(UUID owner,boolean confirmed,String name,String starter,boolean onboarding,boolean claimed,String result) implements CustomPacketPayload{
        public static final Type<IdentitySnapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","identity_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf,IdentitySnapshot> CODEC=StreamCodec.of(
            (b,p)->{b.writeUUID(p.owner());b.writeBoolean(p.confirmed());b.writeUtf(p.name(),48);b.writeUtf(p.starter(),64);b.writeBoolean(p.onboarding());b.writeBoolean(p.claimed());b.writeUtf(p.result(),32);},
            b->new IdentitySnapshot(b.readUUID(),b.readBoolean(),b.readUtf(48),b.readUtf(64),b.readBoolean(),b.readBoolean(),b.readUtf(32)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static void handleIdentity(IdentityRequest req,IPayloadContext context){
        context.enqueueWork(()->{
            if(!(context.player() instanceof ServerPlayer p))return;
            var level=p.serverLevel();var server=level.getServer();
            if(!FloorTravel.isAincrad(server)||!CityRules.hasRegionalSettlements(level)
                ||!SaoWorldData.get(server).isUnlocked(FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ())))return;
            long now=server.overworld().getGameTime(),last=LAST_IDENTITY.getOrDefault(p,-100L);
            if(now>=last&&now-last<5)return;LAST_IDENTITY.put(p,now);
            var data=CharacterIdentityData.get(server);
            if(req.action()<0||req.action()>2)return;
            if(req.action()==1){
                try{
                    var proposed=new dev.anjo7778.sao.simulation.CharacterIdentity(req.name(),
                        dev.anjo7778.sao.simulation.CharacterIdentity.Starter.byId(req.starter()));
                    data.confirm(p.getUUID(),proposed);
                }catch(IllegalArgumentException ignored){}
            }
            var value=data.identity(p.getUUID());
            var result=req.action()==2?StarterKit.claim(p):StarterKit.Result.READY;
            PacketDistributor.sendToPlayer(p,new IdentitySnapshot(p.getUUID(),value!=null,
                value==null?"":value.name(),value==null?"":value.starter().id,
                StarterKit.eligible(p),StarterKit.claimed(p),result.name()));
            if(req.action()==1&&value!=null)push(p);
        });
    }
    public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("5");
        registrar.playToServer(Request.TYPE,Request.CODEC,ProfileNetwork::handleRequest);
        registrar.playToServer(IdentityRequest.TYPE,IdentityRequest.CODEC,ProfileNetwork::handleIdentity);
        registrar.playToClient(IdentitySnapshot.TYPE,IdentitySnapshot.CODEC,(payload,context)->context.enqueueWork(()->identitySnapshot=payload));
        // This handler deliberately references no Minecraft client classes, so dedicated servers can load it.
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(payload,context)->context.enqueueWork(()->clientSnapshot=payload));
    }
    private static void handleRequest(Request request,IPayloadContext context){
        context.enqueueWork(()->{
            if(!(context.player() instanceof ServerPlayer p))return;
            var level=p.serverLevel();var server=level.getServer();
            long floor=FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ());
            boolean available=CityRules.hasRegionalSettlements(level)&&SaoWorldData.get(server).isUnlocked(floor);
            if(request.attribute()<-1||request.attribute()>=Attribute.values().length)return;
            if(request.attribute()==-1){
                long now=server.overworld().getGameTime();
                long last=LAST_READ.getOrDefault(p,-100L);
                if(now>=last&&now-last<5)return;
                LAST_READ.put(p,now);
            }
            var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID());
            var data=available?CharacterProgressData.get(server):null;
            var test=available?DeveloperSwordTest.session(p):null;
            if(data!=null&&test==null&&request.attribute()>=0&&request.sequence()>LAST_ALLOCATION.getOrDefault(p,0L)){
                LAST_ALLOCATION.put(p,request.sequence());
                data.allocate(owner,Attribute.values()[request.attribute()],1);
            }
            sendSnapshot(p,available,owner,data,test,floor);
        });
    }
    /** Immediate server-owned refresh after explicit local developer commands. */
    public static void push(ServerPlayer p){
        var level=p.serverLevel();var server=level.getServer();
        long floor=FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ());
        boolean available=CityRules.hasRegionalSettlements(level)&&SaoWorldData.get(server).isUnlocked(floor);
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID());
        sendSnapshot(p,available,owner,available?CharacterProgressData.get(server):null,available?DeveloperSwordTest.session(p):null,floor);
    }
    private static void sendSnapshot(ServerPlayer p,boolean available,CharacterProgressData.Owner owner,
            CharacterProgressData data,DeveloperSwordTest.Session test,long floor){
        var server=p.serverLevel().getServer();
        var s=data==null?dev.anjo7778.sao.simulation.CharacterProgress.EMPTY:data.state(owner);
        var identity=available?CharacterIdentityData.get(server).identity(p.getUUID()):null;
        String name=identity==null?p.getName().getString():identity.name();
        if(name.length()>80)name=name.substring(0,80);
        PacketDistributor.sendToPlayer(p,new Snapshot(p.getUUID(),available,name,available?floor:0,s.level(),s.xp(),s.xpIntoLevel(),s.xpForNextLevel(),s.unspent(),
            Arrays.stream(Attribute.values()).map(s::attribute).toList(),
            Arrays.stream(Mastery.values()).map(s::mastery).toList(),
            Arrays.stream(Mastery.values()).map(s::masteryExperience).toList(),
            available?SwordSkillData.get(server).state(owner).uses():dev.anjo7778.sao.simulation.SwordSkillProgress.EMPTY.uses(),
            test==null?-1:test.mastery,test==null?Collections.nCopies(dev.anjo7778.sao.simulation.SwordActions.Skill.values().length,0):test.rankList()));
    }
}
