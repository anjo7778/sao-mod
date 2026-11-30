package dev.anjo7778.sao.entity;

import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.NpcRoster.*;
import dev.anjo7778.sao.world.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.*;

import static dev.anjo7778.sao.simulation.NpcDailyPlan.*;

/**
 * Temporary visible representation of a durable roster profile. The roster is authoritative.
 * No item drops, permanent death, inventory economy or adventurer combat in this initial slice.
 */
public final class CityNpc extends PathfinderMob {
    private static final EntityDataAccessor<Integer> DISPLAY_ROLE=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DISPLAY_LEVEL=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MENU_SESSION=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> MENU_DETAIL=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> COMBAT_POSE=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REACTION_POSE=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> APPEARANCE=SynchedEntityData.defineId(CityNpc.class,EntityDataSerializers.STRING);
    private String cachedAppearanceCode="";
    private AvatarAppearance cachedAppearance=AvatarAppearance.DEFAULT;
    private static final Occupation[] ROLES=Occupation.values();
    private NpcMenuReview pendingMenu;
    private long pendingMenuUntil,nextMenuAt;
    private long floor;
    private Profile profile;
    private Plan plan;
    private List<Point> route=List.of();
    private int waypoint,failedAttempts,awayTicks;
    private boolean avoidLocalShortcuts;
    private double lastPathDistance=Double.POSITIVE_INFINITY;
    private long nextPath,lastGreeting=-1000,conversationUntil;
    private UUID conversationPeer;
    public CityNpc(EntityType<? extends CityNpc> type,Level level){super(type,level);}
    public static AttributeSupplier.Builder attributes(){return Mob.createMobAttributes()
        .add(Attributes.MAX_HEALTH,20).add(Attributes.ATTACK_DAMAGE,4).add(Attributes.MOVEMENT_SPEED,.27).add(Attributes.FOLLOW_RANGE,40);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder){
        super.defineSynchedData(builder);
        builder.define(DISPLAY_ROLE,-1);
        builder.define(DISPLAY_LEVEL,0);
        builder.define(MENU_SESSION,0);
        builder.define(MENU_DETAIL,"");
        builder.define(COMBAT_POSE,0);
        builder.define(REACTION_POSE,0);
        builder.define(APPEARANCE,"");
    }
    /** Read-only projection of authoritative role and RPG progression, including after migration. */
    public Occupation displayOccupation(){
        int i=entityData.get(DISPLAY_ROLE);return i>=0&&i<ROLES.length?ROLES[i]:null;
    }
    public int displayLevel(){return entityData.get(DISPLAY_LEVEL);}
    /** Decode only on a changed synchronized value, not once per render frame. */
    public AvatarAppearance appearance(){
        String wire=entityData.get(APPEARANCE);
        if(!wire.equals(cachedAppearanceCode)){
            cachedAppearance=AvatarProfileCodec.renderFallback(wire);cachedAppearanceCode=wire;
        }
        return cachedAppearance;
    }
    public int menuSession(){return entityData.get(MENU_SESSION);}
    public int combatPose(){return entityData.get(COMBAT_POSE);}
    public int reactionPose(){return entityData.get(REACTION_POSE);}
    public void setReactionPose(int pose){if(!level().isClientSide)entityData.set(REACTION_POSE,pose);}
    public void setCombatPose(int pose){if(!level().isClientSide)entityData.set(COMBAT_POSE,pose);}
    public String menuDetail(){return entityData.get(MENU_DETAIL);}
    public int menuAge(){return NpcMenuReview.age(menuSession(),level().getGameTime());}
    public boolean menuOpen(){return menuAge()>=0;}
    /** Called by successful authoritative actions, never by idle random animation. */
    public void reviewMenu(NpcMenuReview review){
        if(review==null||!(level() instanceof ServerLevel server)||!boundAdventurer()||!isAlive()
            ||!CityRules.hasRegionalSettlements(server))return;
        long now=server.getGameTime();
        if(menuOpen()||now<nextMenuAt)return;
        if(pendingMenu!=null&&pendingMenu.kind()==NpcMenuReview.Kind.ATTRIBUTES)return;
        pendingMenu=review;pendingMenuUntil=now+200;
    }
    private void closeMenu(){
        if(menuSession()!=0){entityData.set(MENU_SESSION,0);entityData.set(MENU_DETAIL,"");}
    }
    private boolean tickMenu(ServerLevel server){
        long now=server.getGameTime();
        if(!CityRules.isSafeZone(server,getBlockX(),getBlockZ())||hurtTime>0||isUsingItem()||getTarget()!=null||isInWater()||conversationPartner()!=null){
            closeMenu();return false;
        }
        if(menuOpen()){getNavigation().stop();getLookControl().setLookAt(getX()-Math.sin(Math.toRadians(yBodyRot)),getEyeY()-.18,getZ()+Math.cos(Math.toRadians(yBodyRot)),20,20);return true;}
        closeMenu();
        if(pendingMenu==null)return false;
        if(now>pendingMenuUntil){pendingMenu=null;return false;}
        if(now<nextMenuAt||plan==null||plan.activity()==Activity.REST||!atScheduledDestination()||!getNavigation().isDone())return false;
        entityData.set(MENU_DETAIL,pendingMenu.detail());entityData.set(MENU_SESSION,pendingMenu.encode(now));
        pendingMenu=null;nextMenuAt=now+120;
        getNavigation().stop();return true;
    }
    private void refreshDisplayProgress(ServerLevel server){
        if(profile==null)return;
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,profile.id());
        long level=CharacterProgressData.get(server.getServer()).state(owner).level();
        entityData.set(DISPLAY_ROLE,profile.occupation().ordinal());
        entityData.set(DISPLAY_LEVEL,(int)Math.min(Integer.MAX_VALUE,level));
    }
    private long partyFocusUntil=-1;
    private boolean partyFocus(){return level().getGameTime()<partyFocusUntil;}
    public void focusPartyCombat(Mob quarry){
        partyFocusUntil=level().getGameTime()+4;
        getLookControl().setLookAt(quarry,45,45);
    }
    @Override protected void registerGoals(){
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(5,new LookAtPlayerGoal(this,Player.class,8){
            @Override public boolean canUse(){return !partyFocus()&&super.canUse();}
            @Override public boolean canContinueToUse(){return !partyFocus()&&super.canContinueToUse();}
        });
        goalSelector.addGoal(6,new RandomLookAroundGoal(this){
            @Override public boolean canUse(){return !partyFocus()&&super.canUse();}
            @Override public boolean canContinueToUse(){return !partyFocus()&&super.canContinueToUse();}
        });
    }
    public void bind(State state){
        if(profile!=null)throw new IllegalStateException("Already bound");
        profile=state.profile();floor=profile.originFloor();
        setUUID(profile.id());
        setCustomName(Component.literal(profile.name()));
        setCustomNameVisible(false);
        if(level() instanceof ServerLevel server){
            refreshDisplayProgress(server);
            entityData.set(APPEARANCE,NpcPopulationData.get(server.getServer()).appearanceCode(profile));
        }
        setPersistenceRequired();
        setInvulnerable(true);
        setCanPickUpLoot(false);
        setHealth(getMaxHealth()*Math.max(1,state.needs().health())/100f);
        plan=level() instanceof ServerLevel serverLevel?AdventureSimulationData.plan(serverLevel,state):NpcDailyPlan.at(state,level().getDayTime());
        updateDisplayItem();
    }
    public long originFloor(){return floor;}
    public boolean boundAdventurer(){return profile!=null&&profile.occupation()==Occupation.ADVENTURER;}
    public Profile boundProfile(){return profile;}
    @Override protected void hurtArmor(DamageSource source,float amount){
        if(!(level() instanceof ServerLevel server)||!boundAdventurer())return;
        var slots=new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
        var before=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
        for(var slot:slots)before.put(slot,getItemBySlot(slot).copy());
        doHurtEquipment(source,amount,slots);
        var pop=NpcPopulationData.get(server.getServer());
        for(var slot:slots)pop.recordArmorWear(getUUID(),slot,before.get(slot),getItemBySlot(slot));
    }
    @Override public boolean hurt(DamageSource source,float amount){
        if(!(level() instanceof ServerLevel server)||!HuntService.canRetaliate(this,server,source)||!Float.isFinite(amount)||amount<=0)return false;
        // Prototype retreat: keep at least one HP, never create a permanent NPC death or free revival.
        var style=HuntStyle.of(profile.combatClass());
        float bounded=Math.min((float)(amount*style.incoming),Math.max(0,getHealth()-1));
        if(bounded<=0)return false;
        setInvulnerable(false);
        try{
            boolean hit=super.hurt(source,bounded);
            if(hit){HuntService.recordHealth(this,server);refreshOwnedArmor();}
            return hit;
        }finally{setInvulnerable(true);}
    }
    public boolean matchesPlan(Plan other){return plan!=null&&plan.equals(other);}
    public boolean atScheduledDestination(){
        if(plan==null)return false;
        var c=FloorLayout.center(floor);
        double x=c.x()+plan.destination().x()+.5,z=c.z()+plan.destination().z()+.5;
        if(level() instanceof ServerLevel level&&(plan.activity()==Activity.EXPLORE||plan.activity()==Activity.RETURN)){
            BlockPos target=ExpeditionGround.walkable(level,floor,(int)Math.floor(x),(int)Math.floor(z));
            return target!=null&&distanceToSqr(x,target.getY(),z)<=9;
        }
        return distanceToSqr(x,CityPlan.GROUND+1,z)<=16;
    }
    public String activity(){return plan==null?"unassigned":plan.activity().name();}
    public boolean canConverse(){
        return profile!=null&&isAlive()&&plan!=null&&
            (plan.activity()==Activity.SOCIALIZE||plan.activity()==Activity.PREPARE)
            &&!menuOpen()&&level().getGameTime()>=conversationUntil;
    }
    public UUID conversationPartner(){return level().getGameTime()<conversationUntil?conversationPeer:null;}
    public void beginConversation(CityNpc other){
        if(other==null||other==this||other.originFloor()!=floor||!canConverse())return;
        conversationPeer=other.getUUID();conversationUntil=level().getGameTime()+65;
        getNavigation().stop();getLookControl().setLookAt(other,30,30);
    }
    private void endConversation(){
        conversationPeer=null;conversationUntil=0;
    }
    public void updateDisplayItem(){
        if(profile==null)return;
        Item item=null;
        if(plan.activity()==Activity.TRAIN||plan.activity()==Activity.EXPLORE||plan.activity()==Activity.RETURN){
            item=switch(profile.combatClass()){
                case ARCHER -> Items.BOW;
                case MAGE,HEALER -> Items.BOOK;
                case KNIGHT -> Items.IRON_SWORD;
                default -> Items.WOODEN_SWORD;
            };
        }else if(plan.activity()==Activity.WORK){
            item=switch(profile.occupation()){
                case BLACKSMITH -> Items.IRON_PICKAXE;
                case GUILD_CLERK,QUEST_CLERK -> Items.BOOK;
                default -> null;
            };
        }
        ItemStack selected=item==null?ItemStack.EMPTY:new ItemStack(item);
        if(level() instanceof ServerLevel server&&boundAdventurer()&&(plan.activity()==Activity.TRAIN||plan.activity()==Activity.EXPLORE||plan.activity()==Activity.RETURN)){
            var owned=NpcPopulationData.get(server.getServer()).blade(getUUID());
            if(!owned.isEmpty())selected=owned;
        }
        setItemSlot(EquipmentSlot.MAINHAND,selected);
        setDropChance(EquipmentSlot.MAINHAND,0);
        refreshOwnedArmor();
    }
    public void refreshOwnedArmor(){
        if(level() instanceof ServerLevel server&&boundAdventurer()&&plan!=null){
            var pop=NpcPopulationData.get(server.getServer());
            boolean wear=plan.activity()==Activity.TRAIN||plan.activity()==Activity.EXPLORE||plan.activity()==Activity.RETURN||plan.activity()==Activity.PREPARE;
            var shield=wear?pop.shield(profile):ItemStack.EMPTY;
            setItemSlot(EquipmentSlot.OFFHAND,shield);setDropChance(EquipmentSlot.OFFHAND,0);
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
                setItemSlot(slot,wear?pop.armor(getUUID(),slot):ItemStack.EMPTY);
                setDropChance(slot,0);
            }
            refreshAccessories(pop,wear);
        }
    }
    private void refreshAccessories(NpcPopulationData pop,boolean wear){
        var ring=wear?pop.accessory(profile,dev.anjo7778.sao.item.AccessoryItem.Kind.RING):ItemStack.EMPTY;
        var amulet=wear?pop.accessory(profile,dev.anjo7778.sao.item.AccessoryItem.Kind.AMULET):ItemStack.EMPTY;
        accessoryBonus(getAttribute(Attributes.ATTACK_DAMAGE),"ring",ring.isEmpty()?0:.5);
        accessoryBonus(getAttribute(Attributes.ARMOR_TOUGHNESS),"amulet",amulet.isEmpty()?0:1);
        var counts=new HashMap<net.minecraft.resources.ResourceLocation,Integer>();
        if(wear)for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
            var set=dev.anjo7778.sao.item.GearIdentity.set(getItemBySlot(slot));
            if(set!=null)counts.merge(set,1,Integer::sum);
        }
        accessoryBonus(getAttribute(Attributes.ARMOR_TOUGHNESS),"set",counts.values().stream().anyMatch(n->n>=3)?1:0);
    }
    private static void accessoryBonus(AttributeInstance attribute,String name,double amount){
        if(attribute==null)return;
        var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sao","npc_"+name);
        attribute.removeModifier(id);
        if(amount>0)attribute.addTransientModifier(new AttributeModifier(id,amount,AttributeModifier.Operation.ADD_VALUE));
    }
    @Override public void tick(){
        super.tick();
        if(!(level() instanceof ServerLevel level)||!isAlive())return;
        if(profile==null||!CityRules.hasCities(level)||FloorTravel.currentFloor(level,getBlockX(),getBlockZ())!=floor){
            discard();return;
        }
        var centerCheck=FloorLayout.center(floor);
        var ledgerNow=AdventureSimulationData.get(level.getServer()).ledger(profile);
        var trip=ledgerNow==null?null:ledgerNow.trip();
        var population=NpcPopulationData.get(level.getServer());
        var partyRoute=population.partyNavigation(getUUID());
        var navigationTrip=partyRoute==null?trip:partyRoute;
        var region=AdventureSimulationData.get(level.getServer()).localSite(profile);
        if(region!=null){
            if(!CityRules.hasRegionalSettlements(level)||!region.contains(getBlockX()-centerCheck.x(),getBlockZ()-centerCheck.z())){discard();return;}
        }else if(!CityRules.isCity(level,getBlockX(),getBlockZ())&&
            (navigationTrip==null||!navigationTrip.active()||!ScoutingTrip.inRange(floor,getBlockX()-centerCheck.x(),getBlockZ()-centerCheck.z()))){
            discard();return;
        }
        if(tickCount%20==0){
            boolean near=level.players().stream().anyMatch(p->!p.isSpectator()&&p.distanceToSqr(this)<=100*100);
            awayTicks=near?0:awayTicks+20;
            if(awayTicks>=100){discard();return;}
        }
        if(tickCount%100==Math.floorMod(profile.id().hashCode(),100)){
            refreshDisplayProgress(level);
            var data=NpcPopulationData.get(level.getServer());
            State state=data.state(floor,getUUID());
            if(state==null){discard();return;}
            Plan next=AdventureSimulationData.plan(level,state);
            if(!next.equals(plan)){
                endConversation();closeMenu();plan=next;route=List.of();waypoint=0;getNavigation().stop();failedAttempts=0;
                avoidLocalShortcuts=false;lastPathDistance=Double.POSITIVE_INFINITY;updateDisplayItem();
            }
            var c=FloorLayout.center(floor);
            if(plan.activity()==Activity.REST&&distanceToSqr(c.x()+plan.destination().x()+.5,CityPlan.GROUND+1,c.z()+plan.destination().z()+.5)<16){
                int hp=state.needs().health();
                if(hp<100){
                    var n=state.needs();int nextHp=Math.min(100,hp+2);
                    data.updateNeeds(floor,getUUID(),new AdventurerMind.Needs(nextHp,n.supplies(),n.equipment(),n.partyReadiness(),n.danger()));
                    setHealth(getMaxHealth()*nextHp/100f);
                }
            }
            if(!menuOpen()&&plan.activity()==Activity.TRAIN&&atScheduledDestination()&&getNavigation().isDone()&&getRandom().nextInt(3)==0&&!getMainHandItem().isEmpty()){
                if(CityRules.hasLandmarks(level)){
                    var venue=CityCourts.at(floor,plan.destination().x(),plan.destination().z());
                    if(venue!=null&&venue.kind()==CityCourts.Kind.TRAINING_YARD)
                        getLookControl().setLookAt(c.x()+plan.destination().x()+.5,CityPlan.GROUND+2,c.z()+venue.z()+5.5);
                }
                swing(InteractionHand.MAIN_HAND);
            }
        }
        if(profile.occupation()==Occupation.BLACKSMITH&&tickCount%40==Math.floorMod(profile.id().hashCode(),40))
            NpcForgeWorkshop.tick(this,level);
        if(partyRoute!=null&&PartyHuntService.tick(this,level)){closeMenu();return;}
        if(partyRoute==null){
            if(NpcResourceService.tick(this,level,trip)){closeMenu();return;}
            if((trip==null||!trip.active())&&tickCount%20==Math.floorMod(getUUID().hashCode(),20)
                &&NpcEquipmentService.tick(this,level)){closeMenu();return;}
            if(HuntService.tick(this,level,trip)){closeMenu();return;}
        }
        if(isUsingItem())stopUsingItem();
        if(conversationPeer!=null){
            if(level.getGameTime()<conversationUntil&&level.getEntity(conversationPeer) instanceof CityNpc peer
                &&peer.isAlive()&&distanceToSqr(peer)<=49&&hasLineOfSight(peer)
                &&getUUID().equals(peer.conversationPartner())){
                getNavigation().stop();
                getLookControl().setLookAt(peer,30,30);
                return;
            }
            endConversation();
        }
        if(tickMenu(level))return;
        if(level.getGameTime()<nextPath)return;
        nextPath=level.getGameTime()+20;
        var center=FloorLayout.center(floor);
        Point here=new Point(getBlockX()-center.x(),getBlockZ()-center.z());
        if(route.isEmpty()||waypoint>=route.size()){
            double d=Math.hypot(here.x()-plan.destination().x(),here.z()-plan.destination().z());
            if(d<=2){
                if(!getNavigation().isDone()||plan.activity()==Activity.REST||plan.activity()==Activity.EXPLORE||plan.activity()==Activity.RETURN
                    ||plan.activity()==Activity.TRAIN&&CityRules.hasLandmarks(level)&&CityCourts.at(floor,plan.destination().x(),plan.destination().z())!=null)return;
                // Small local strolls at the current workplace/plaza, not fake long-distance movement.
                int x=plan.destination().x()+getRandom().nextInt(9)-4,z=plan.destination().z()+getRandom().nextInt(9)-4;
                Point dest=new Point(x,z);
                if(canWalk(level,center,dest)){
                    getNavigation().moveTo(center.x()+x+.5,CityPlan.GROUND+1,center.z()+z+.5,.8);
                    nextPath+=100;
                }
                return;
            }
            route=region==null?CityVenueRoutine.route(floor,here,plan.destination(),navigationTrip,CityRules.hasLandmarks(level),!avoidLocalShortcuts):RegionalNpcRoutine.route(region,here,plan.destination());waypoint=0;failedAttempts=0;lastPathDistance=Double.POSITIVE_INFINITY;
        }
        if(waypoint>=route.size())return;
        Point p=route.get(waypoint);
        if(Math.hypot(here.x()-p.x(),here.z()-p.z())<2){waypoint++;failedAttempts=0;lastPathDistance=Double.POSITIVE_INFINITY;return;}
        if(!getNavigation().isDone())return;
        BlockPos step=ExpeditionGround.walkable(level,floor,center.x()+p.x(),center.z()+p.z());
        // A partial vanilla path can report success without reaching its target.
        // Count repeated attempts with no physical progress; let improving partial paths continue.
        if(step==null)failedAttempts++;
        else{
            double remaining=Math.sqrt(distanceToSqr(step.getX()+.5,step.getY(),step.getZ()+.5));
            if(remaining+.75<lastPathDistance)failedAttempts=0;
            else if(Double.isFinite(lastPathDistance))failedAttempts++;
            lastPathDistance=remaining;
            if(!getNavigation().moveTo(step.getX()+.5,step.getY(),step.getZ()+.5,.9))failedAttempts++;
        }
        if(failedAttempts>=3){
            getNavigation().stop();route=List.of();waypoint=0;nextPath+=120;
            avoidLocalShortcuts=true;lastPathDistance=Double.POSITIVE_INFINITY;
        }
    }
    private boolean canWalk(ServerLevel level,FloorLayout.Center c,Point p){
        var region=AdventureSimulationData.get(level.getServer()).localSite(profile);
        if(region==null?!CityPlan.inside(floor,p.x(),p.z()):!region.contains(p.x(),p.z()))return false;
        var pos=new BlockPos(c.x()+p.x(),CityPlan.GROUND+1,c.z()+p.z());
        return level.hasChunkAt(pos)&&level.getBlockState(pos).getCollisionShape(level,pos).isEmpty()
            &&level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()
            &&!level.getBlockState(pos.below()).getCollisionShape(level,pos.below()).isEmpty();
    }
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand){
        if(hand==InteractionHand.MAIN_HAND&&player.isShiftKeyDown()&&displayOccupation()==Occupation.BLACKSMITH
            &&player.getItemInHand(hand).is(dev.anjo7778.sao.item.SaoItems.STEEL_INGOT.get())){
            if(player instanceof ServerPlayer p)ForgeService.commission(p,this);
            return level().isClientSide?InteractionResult.SUCCESS:InteractionResult.CONSUME;
        }
        if(!player.getItemInHand(hand).isEmpty())return InteractionResult.PASS;
        if(level().isClientSide)return InteractionResult.SUCCESS;
        if(!(player instanceof ServerPlayer p)||profile==null||hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        if(level().getGameTime()-lastGreeting<20)return InteractionResult.CONSUME;
        lastGreeting=level().getGameTime();
        var data=NpcPopulationData.get(p.serverLevel().getServer());var state=data.state(floor,getUUID());
        if(state==null)return InteractionResult.PASS;
        var progress=CharacterProgressData.get(p.serverLevel().getServer()).state(new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,getUUID()));
        if(p.isShiftKeyDown()){
            var lines=new java.util.ArrayList<String>();
            lines.add("Character experience: "+progress.xpIntoLevel()+" / "+progress.xpForNextLevel()+" XP");
            for(var m:progress.masteryXp().keySet())lines.add(dev.anjo7778.sao.network.NpcDialogueNetwork.label(m.name())
                +" mastery "+progress.mastery(m)+"  /  "+progress.masteryExperience(m)+" XP");
            if(lines.size()==1)lines.add("No weapon or profession experience recorded yet.");
            dev.anjo7778.sao.network.NpcDialogueNetwork.show(p,this,"Character profile",progress.level(),lines);
            return InteractionResult.CONSUME;
        }
        String line=NpcDialogue.greetingText(state,p.getUUID(),plan.activity());
        var ledger=AdventureSimulationData.get(p.serverLevel().getServer()).ledger(profile);
        if(ledger!=null&&plan.activity()==Activity.SOCIALIZE&&state.relationship(p.getUUID()).trust()>=50){
            var journal=ledger.journal();
            if(journal.surveyed()!=0)line+=" I've surveyed the "+SurveyJournal.directions(journal.surveyed())+" gate approaches.";
            else if(journal.reported()!=0)line+=" I've heard reports about the "+SurveyJournal.directions(journal.reported())+" gate approaches.";
        }
        var contract=data.hunt(getUUID());
        if(contract!=null&&contract.active()&&contract.matches(floor,ledger==null?null:ledger.trip()))line+=" I'm hunting a nearby monster for the guild.";
        var journey=AdventureSimulationData.get(p.serverLevel().getServer()).journey(profile);
        if(journey.visiting())line+=" I'm visiting "+RegionalSettlements.site(floor,journey.target()).name()+".";
        if(ledger!=null&&ledger.goal().active()&&state.relationship(p.getUUID()).trust()>=50)
            line+=" My current goal: "+AdventurerGoals.description(ledger.goal())+".";
        dev.anjo7778.sao.network.NpcDialogueNetwork.show(p,this,"Conversation",progress.level(),java.util.List.of(line));
        data.remember(floor,getUUID(),NpcDialogue.greeting(getUUID(),p.getUUID(),Math.max(0,level().getDayTime()/24000)));
        getLookControl().setLookAt(p,30,30);
        return InteractionResult.CONSUME;
    }
}
