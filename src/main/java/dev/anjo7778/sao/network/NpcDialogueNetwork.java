package dev.anjo7778.sao.network;

import dev.anjo7778.sao.entity.CityNpc;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Bounded server-authored conversation presentation. No requests, purchases or client classes. */
public final class NpcDialogueNetwork {
    private static final int NAME_LIMIT=128,ROLE_LIMIT=64,SECTION_LIMIT=32,LINE_LIMIT=2048;
    private static final int MAX_LINES=dev.anjo7778.sao.simulation.CharacterProgress.Mastery.values().length+2;
    private static volatile Snapshot clientInbox;
    private NpcDialogueNetwork(){}
    public static void clearClient(){clientInbox=null;}
    public static Snapshot takeClient(){var value=clientInbox;clientInbox=null;return value;}
    public static String label(String value){
        String s=value.toLowerCase(Locale.ROOT).replace('_',' ');return s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    public record Snapshot(UUID owner,UUID npc,int entityId,String name,String role,long level,String section,List<String> lines)
        implements CustomPacketPayload {
        public Snapshot{
            Objects.requireNonNull(owner);Objects.requireNonNull(npc);Objects.requireNonNull(lines);lines=List.copyOf(lines);
            if(entityId<0||level<1||invalid(name,NAME_LIMIT)||invalid(role,ROLE_LIMIT)||invalid(section,SECTION_LIMIT)
                ||lines.isEmpty()||lines.size()>MAX_LINES||lines.stream().anyMatch(v->invalid(v,LINE_LIMIT)))
                throw new IllegalArgumentException("Invalid NPC dialogue snapshot");
        }
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","npc_dialogue"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.owner());b.writeUUID(p.npc());b.writeVarInt(p.entityId());b.writeUtf(p.name(),NAME_LIMIT);
            b.writeUtf(p.role(),ROLE_LIMIT);b.writeVarLong(p.level());b.writeUtf(p.section(),SECTION_LIMIT);
            b.writeVarInt(p.lines().size());for(String line:p.lines())b.writeUtf(line,LINE_LIMIT);
        },b->new Snapshot(b.readUUID(),b.readUUID(),b.readVarInt(),b.readUtf(NAME_LIMIT),b.readUtf(ROLE_LIMIT),b.readVarLong(),
            b.readUtf(SECTION_LIMIT),readLines(b)));
        private static List<String> readLines(RegistryFriendlyByteBuf b){
            int count=b.readVarInt();if(count<1||count>MAX_LINES)throw new IllegalArgumentException("Oversized NPC dialogue");
            var lines=new ArrayList<String>(count);for(int i=0;i<count;i++)lines.add(b.readUtf(LINE_LIMIT));return lines;
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static boolean invalid(String value,int maximum){return value==null||value.isBlank()||value.length()>maximum;}
    public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("1").playToClient(Snapshot.TYPE,Snapshot.CODEC,(payload,context)->context.enqueueWork(()->clientInbox=payload));
    }
    public static void show(ServerPlayer player,CityNpc npc,String section,long level,List<String> lines){
        var profile=npc.boundProfile();
        if(profile==null||!npc.isAlive()||!player.isAlive()||npc.level()!=player.level()||npc.distanceToSqr(player)>144)return;
        PacketDistributor.sendToPlayer(player,new Snapshot(player.getUUID(),npc.getUUID(),npc.getId(),profile.name(),
            label(profile.occupation().name()),level,section,lines));
    }
}
