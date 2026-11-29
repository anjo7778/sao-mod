package dev.anjo7778.sao.network;

import dev.anjo7778.sao.simulation.SwordActions;
import dev.anjo7778.sao.simulation.SkillWheelStatus;
import dev.anjo7778.sao.world.SwordCombat;
import dev.anjo7778.sao.diagnostics.LocalActionTrace;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

/** Client sends only an action intent and target/direction; the server owns timing, damage and stamina. */
public final class CombatNetwork {
    private static volatile Snapshot client;
    private static volatile ImportedMotion importedMotion;
    private CombatNetwork(){}
    public static Snapshot snapshot(){return client;}
    public static void clear(){client=null;importedMotion=null;}
    public static ImportedMotion importedMotion(){return importedMotion;}
    public static final int DIRECT_SKILL=7, GUARD_HOLD=8, GUARD_RELEASE=9;
    public static void cast(dev.anjo7778.sao.simulation.SwordActions.Skill skill,long trace){
        if(skill!=null)intent(DIRECT_SKILL,skill.ordinal(),trace);
    }
    public static void intent(int action,int direction){intent(action,direction,0);}
    public static void intent(int action,int direction,long trace){PacketDistributor.sendToServer(new Intent(action,direction,trace));}
    public record Intent(int action,int direction,long trace) implements CustomPacketPayload{
        public Intent(int action,int direction){this(action,direction,0);}
        public static final Type<Intent> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","combat_intent"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Intent> CODEC=StreamCodec.of(
            (b,p)->{b.writeVarInt(p.action());b.writeVarInt(p.direction());b.writeVarLong(p.trace());},b->new Intent(b.readVarInt(),b.readVarInt(),b.readVarLong()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server-to-client only: a bounded native root-curve allowance for an
     * already paid strike. Never authorizes damage or arbitrary displacement. */
    public record ImportedMotion(UUID owner,int skill,int strike,boolean active,
                                 double dirX,double dirZ,double scale,double min,double max) implements CustomPacketPayload{
        public ImportedMotion{
            var s=SwordActions.Skill.fromIndex(skill);
            if(owner==null||s==null||strike<0||strike>=s.move.hits
                ||!Double.isFinite(dirX)||!Double.isFinite(dirZ)||Math.abs(Math.hypot(dirX,dirZ)-1)>.001
                ||!Double.isFinite(scale)||scale<0||scale>2
                ||!Double.isFinite(min)||!Double.isFinite(max)||min<-.3||min>0||max<0||max>2.05)
                throw new IllegalArgumentException("Invalid imported movement grant");
        }
        public double clamp(double x){return Math.max(min,Math.min(max,x));}
        public static final Type<ImportedMotion> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","imported_motion"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ImportedMotion> CODEC=StreamCodec.of(
            (b,p)->{b.writeUUID(p.owner());b.writeVarInt(p.skill());b.writeVarInt(p.strike());b.writeBoolean(p.active());
                b.writeDouble(p.dirX());b.writeDouble(p.dirZ());b.writeDouble(p.scale());b.writeDouble(p.min());b.writeDouble(p.max());},
            b->new ImportedMotion(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble()));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public static void sendImportedMotion(ServerPlayer p,ImportedMotion grant){PacketDistributor.sendToPlayer(p,grant);}
    public static void stopImportedMotion(ServerPlayer p){
        sendImportedMotion(p,new ImportedMotion(p.getUUID(),0,0,false,0,1,0,0,0));
    }
    public record Snapshot(UUID owner,boolean available,int stamina,int phase,int move,int combo,int skillCooldown,boolean skillUnlocked,int pose,int selectedSkill,int landedHits,int reaction,SkillWheelStatus wheel) implements CustomPacketPayload{
        public Snapshot{
            if(wheel==null||owner==null||stamina<0||stamina>SwordActions.MAX_STAMINA||phase<0||phase>=SwordActions.Phase.values().length
                ||move<0||move>=SwordActions.Move.values().length||combo<0||combo>2||skillCooldown<0||skillCooldown>SwordActions.MAX_SKILL_COOLDOWN
                ||SwordActions.Skill.fromIndex(selectedSkill)==null||landedHits<0||landedHits>SwordActions.Move.values()[move].hits)
                throw new IllegalArgumentException("Invalid combat snapshot");
        }
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sao","combat_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of(
            (b,p)->{b.writeUUID(p.owner());b.writeBoolean(p.available());b.writeVarInt(p.stamina());b.writeVarInt(p.phase());
                b.writeVarInt(p.move());b.writeVarInt(p.combo());b.writeVarInt(p.skillCooldown());b.writeBoolean(p.skillUnlocked());b.writeInt(p.pose());b.writeVarInt(p.selectedSkill());b.writeVarInt(p.landedHits());b.writeInt(p.reaction());writeWheel(b,p.wheel());},
            b->new Snapshot(b.readUUID(),b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readInt(),b.readVarInt(),b.readVarInt(),b.readInt(),readWheel(b)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static void writeWheel(RegistryFriendlyByteBuf b,SkillWheelStatus wheel){
        for(int n:wheel.cooldowns())b.writeVarInt(n);
        b.writeVarInt(wheel.learnedMask());b.writeVarInt(wheel.readyMask());b.writeVarInt(wheel.connectMask());b.writeVarInt(wheel.queued());
    }
    private static SkillWheelStatus readWheel(RegistryFriendlyByteBuf b){
        var cooldowns=new java.util.ArrayList<Integer>();for(var skill:SwordActions.Skill.values())cooldowns.add(b.readVarInt());
        return new SkillWheelStatus(cooldowns,b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt());
    }
    public static void send(ServerPlayer p,boolean available,int stamina,SwordActions.Phase phase,SwordActions.Move move,
            int combo,int skillCooldown,boolean skillUnlocked,int pose,int selectedSkill,int landedHits,int reaction,SkillWheelStatus wheel){
        PacketDistributor.sendToPlayer(p,new Snapshot(p.getUUID(),available,stamina,phase.ordinal(),move.ordinal(),combo,skillCooldown,skillUnlocked,pose,selectedSkill,landedHits,reaction,wheel));
    }
    public static void register(RegisterPayloadHandlersEvent event){
        var r=event.registrar("6");
        r.playToServer(Intent.TYPE,Intent.CODEC,(payload,context)->context.enqueueWork(()->{
            boolean valid=switch(payload.action()){
                case 0,3,4->payload.direction()==0;
                case 1->payload.direction()>=0&&payload.direction()<=3;
                case 5,DIRECT_SKILL->SwordActions.Skill.fromIndex(payload.direction())!=null;
                case GUARD_HOLD->payload.direction()==0||payload.direction()==1;
                case GUARD_RELEASE->payload.direction()==0;
                default->false;
            };
            if(context.player() instanceof ServerPlayer p&&valid)LocalActionTrace.server(p,payload.trace(),payload.action(),()->SwordCombat.intent(p,payload.action(),payload.direction()));
        }));
        r.playToClient(Snapshot.TYPE,Snapshot.CODEC,(payload,context)->context.enqueueWork(()->client=payload));
        r.playToClient(ImportedMotion.TYPE,ImportedMotion.CODEC,(payload,context)->context.enqueueWork(()->importedMotion=payload.active()?payload:null));
    }
}
