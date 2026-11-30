package dev.anjo7778.sao.network;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.compat.EpicMasteryBridge;
import dev.anjo7778.sao.simulation.CharacterProgress;
import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.WeaponMasteryTree;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Allocation;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Status;
import dev.anjo7778.sao.world.CharacterProgressData;
import dev.anjo7778.sao.world.CityRules;
import dev.anjo7778.sao.world.FloorTravel;
import dev.anjo7778.sao.world.SaoWorldData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.WeakHashMap;

/** Authenticated player requests and bounded authoritative snapshots. No client class is linked here. */
public final class MasteryNetwork {
    private static final int ID_LIMIT=160,VERSION_LIMIT=16,FEEDBACK_LIMIT=160;
    private static final Map<ServerPlayer,Long> LAST_PURCHASE=new WeakHashMap<>();
    private static volatile Snapshot clientSnapshot;
    private MasteryNetwork(){}

    public static Snapshot clientSnapshot(){return clientSnapshot;}
    public static void clearClient(){clientSnapshot=null;}
    public static void request(){PacketDistributor.sendToServer(new Request(WeaponMasteryTree.VERSION,"",0));}
    public static void purchase(String nodeId,long expectedRevision){
        PacketDistributor.sendToServer(new Request(WeaponMasteryTree.VERSION,nodeId,expectedRevision));
    }
    /** Empty node ID requests a refresh. Purchase requests contain no owner, XP, rank, cost or effect. */
    public record Request(String catalogVersion,String nodeId,long expectedRevision) implements CustomPacketPayload {
        public Request{
            if(catalogVersion==null||catalogVersion.isBlank()||catalogVersion.length()>VERSION_LIMIT
                ||nodeId==null||nodeId.length()>ID_LIMIT||expectedRevision<0)
                throw new IllegalArgumentException("Invalid mastery request");
        }
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","mastery_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,p)->{b.writeUtf(p.catalogVersion(),VERSION_LIMIT);b.writeUtf(p.nodeId(),ID_LIMIT);b.writeVarLong(p.expectedRevision());},
            b->new Request(b.readUtf(VERSION_LIMIT),b.readUtf(ID_LIMIT),b.readVarLong()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** points is the remaining, unspent sword budget; revision and spent are durable allocation counters. */
    public record Snapshot(UUID owner,boolean available,boolean backendReady,long swordMastery,long swordXp,long points,
                           Allocation allocation,String feedback) implements CustomPacketPayload {
        public Snapshot{
            Objects.requireNonNull(owner);Objects.requireNonNull(allocation);
            if(swordMastery<1||swordXp<0||points<0||feedback==null||feedback.length()>FEEDBACK_LIMIT
                ||!WeaponMasteryTree.valid(allocation,swordMastery)
                ||points!=WeaponMasteryTree.availablePoints(allocation,swordMastery))
                throw new IllegalArgumentException("Invalid mastery snapshot");
        }
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","mastery_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of(
            (b,p)->{
                b.writeUUID(p.owner());b.writeBoolean(p.available());b.writeBoolean(p.backendReady());
                b.writeVarLong(p.swordMastery());b.writeVarLong(p.swordXp());b.writeVarLong(p.points());
                b.writeVarLong(p.allocation().revision());b.writeVarLong(p.allocation().spent());
                b.writeVarInt(p.allocation().ranks().size());
                p.allocation().ranks().forEach((id,rank)->{b.writeUtf(id,ID_LIMIT);b.writeVarInt(rank);});
                b.writeUtf(p.feedback(),FEEDBACK_LIMIT);
            },b->new Snapshot(b.readUUID(),b.readBoolean(),b.readBoolean(),b.readVarLong(),b.readVarLong(),b.readVarLong(),
                readAllocation(b),b.readUtf(FEEDBACK_LIMIT)));
        private static Allocation readAllocation(RegistryFriendlyByteBuf b){
            long revision=b.readVarLong(),spent=b.readVarLong();int count=b.readVarInt();
            if(count<0||count>WeaponMasteryTree.MAX_SAVED_NODES)throw new IllegalArgumentException("Oversized mastery snapshot");
            var ranks=new TreeMap<String,Integer>();
            for(int i=0;i<count;i++)if(ranks.putIfAbsent(b.readUtf(ID_LIMIT),b.readVarInt())!=null)
                throw new IllegalArgumentException("Duplicate mastery snapshot node");
            return new Allocation(revision,spent,ranks);
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public static void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("1");
        registrar.playToServer(Request.TYPE,Request.CODEC,MasteryNetwork::handleRequest);
        registrar.playToClient(Snapshot.TYPE,Snapshot.CODEC,(payload,context)->context.enqueueWork(()->clientSnapshot=payload));
    }
    public static boolean available(ServerPlayer player){
        var level=player.serverLevel();var server=level.getServer();
        return FloorTravel.isAincrad(server)&&player.isAlive()&&!player.isSpectator()&&!player.isPassenger()
            &&CityRules.hasRegionalSettlements(level)
            &&SaoWorldData.get(server).isUnlocked(FloorTravel.currentFloor(level,player.getBlockX(),player.getBlockZ()));
    }
    private static boolean backendReady(ServerPlayer player){
        return CombatBackend.epicFightLoaded()&&EpicMasteryBridge.ready(player);
    }
    public static Snapshot snapshot(ServerPlayer player){return snapshot(player,"");}
    private static Snapshot snapshot(ServerPlayer player,String feedback){
        boolean available=available(player);
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,player.getUUID());
        var data=available?CharacterProgressData.get(player.serverLevel().getServer()):null;
        var state=data==null?CharacterProgress.EMPTY:data.state(owner);
        var allocation=data==null?WeaponMasteryTree.EMPTY:data.masteryAllocation(owner);
        long level=state.mastery(Mastery.SWORD);
        return new Snapshot(player.getUUID(),available,backendReady(player),level,state.masteryExperience(Mastery.SWORD),
            WeaponMasteryTree.availablePoints(allocation,level),allocation,feedback);
    }
    public static void push(ServerPlayer player){PacketDistributor.sendToPlayer(player,snapshot(player));}
    private static void handleRequest(Request request,IPayloadContext context){
        context.enqueueWork(()->{
            if(!(context.player() instanceof ServerPlayer player))return;
            String feedback="";
            if(!WeaponMasteryTree.VERSION.equals(request.catalogVersion()))feedback="Tree data changed. Reconnect before purchasing.";
            else if(!request.nodeId().isEmpty()){
                if(!available(player))feedback="Sword research is available on an unlocked Aincrad floor.";
                else if(!backendReady(player))feedback="Epic Fight must be ready before researching sword passives.";
                else{
                    long now=player.serverLevel().getServer().overworld().getGameTime();
                    long last=LAST_PURCHASE.getOrDefault(player,-100L);
                    if(now>=last&&now-last<4)feedback="Please wait a moment before another purchase.";
                    else{
                        LAST_PURCHASE.put(player,now);
                        var data=CharacterProgressData.get(player.serverLevel().getServer());
                        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,player.getUUID());
                        feedback=feedback(data.purchaseMastery(owner,request.nodeId(),request.expectedRevision()).status());
                    }
                }
            }
            // Even stale, rate-limited and unavailable valid requests receive current authoritative state.
            PacketDistributor.sendToPlayer(player,snapshot(player,feedback));
        });
    }
    private static String feedback(Status status){
        return switch(status){
            case PURCHASED->"Research purchased.";
            case STALE->"The tree changed. Review the updated ranks and try again.";
            case UNKNOWN_NODE->"That research node is unavailable.";
            case MAX_RANK->"That research is already complete.";
            case MASTERY_REQUIRED->"Earn more Sword mastery before researching this node.";
            case PREREQUISITE->"Complete the required research first.";
            case NO_POINTS->"Not enough Sword research points.";
            case INVALID_STATE->"This saved allocation cannot be changed.";
        };
    }
}
