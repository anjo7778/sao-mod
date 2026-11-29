package dev.anjo7778.sao.diagnostics;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.server.level.ServerPlayer;
import java.nio.file.*;
import java.util.*;

/** Bounded, optional integrated-server diagnostics. Trace IDs are correlation only:
 * never used to authorize a skill, award XP, charge stamina or change animation state.
 * No typed text, arbitrary keys, credentials, world names, UUIDs or desktop input. */
public final class LocalActionTrace {
    private static final int MAX_EVENTS=4096;
    private static final long MAX_BYTES=2L*1024*1024;
    private static final Set<String> ACTIONS=Set.of("menu","skill","cycle","select","guard","dodge","avatar","manual");
    private static final Map<Long,String> REQUESTS=new HashMap<>();
    private static final Set<Long> RECEIPTS=new HashSet<>(), QUEUED=new HashSet<>();
    private static final Map<Long,Skill> VISUALS=new LinkedHashMap<>();
    private static final ThreadLocal<Long> CURRENT=ThreadLocal.withInitial(()->0L);
    private static Path file;
    private static long next,bytes;
    private static int count;
    private LocalActionTrace(){}
    public static synchronized void activate(Path destination)throws java.io.IOException{
        if(file!=null)return;
        Files.createFile(destination);
        file=destination;
    }
    public static synchronized boolean enabled(){return file!=null;}
    public static synchronized long begin(String action,String binding,Skill skill,int stamina,int cooldown){
        if(file==null||count>=MAX_EVENTS-1||!ACTIONS.contains(action))return 0;
        long id=++next;
        REQUESTS.put(id,action);
        var j=event(id,"input",action,skill);
        j.addProperty("binding",binding);
        if(skill!=null&&action.equals("skill"))j.addProperty("expected_hits",skill.move.hits);
        if(stamina>=0)j.addProperty("stamina_before",stamina);
        if(cooldown>=0)j.addProperty("cooldown_before_ticks",cooldown);
        write(j);return id;
    }
    private static JsonObject event(long id,String stage,String code,Skill skill){
        var j=new JsonObject();j.addProperty("schema",1);j.addProperty("id",id);
        j.addProperty("at_ms",System.currentTimeMillis());j.addProperty("stage",stage);j.addProperty("code",code);
        if(skill!=null)j.addProperty("skill",skill.name());return j;
    }
    private static void write(JsonObject j){
        if(file==null||count>=MAX_EVENTS)return;
        String line=j.toString()+"\n";
        int size=line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        if(bytes+size>MAX_BYTES)return;
        try{
            if(Files.isSymbolicLink(file))throw new java.io.IOException("Linked action trace");
            Files.writeString(file,line,StandardOpenOption.APPEND);
            bytes+=size;count++;
        }catch(Exception ex){
            LogUtils.getLogger().warn("Local action trace stopped",ex);
            file=null;VISUALS.clear();
        }
    }
    public static synchronized void note(long id,String stage,String code,Skill skill,int hits,double damage){
        if(file==null||!REQUESTS.containsKey(id))return;
        var j=event(id,stage,code,skill);
        if(hits>=0)j.addProperty("hits",hits);
        if(Double.isFinite(damage)&&damage>=0)j.addProperty("damage",damage);
        write(j);
    }
    public static void note(long id,String stage,String code){note(id,stage,code,null,-1,-1);}
    public static synchronized void clip(long id,String name){
        if(file==null||!REQUESTS.containsKey(id))return;
        var j=event(id,"capture","linked",null);j.addProperty("clip",name);write(j);
    }
    public static long current(){return CURRENT.get();}
    public static synchronized void receipt(String code,Skill skill){
        long id=current();if(id==0||!REQUESTS.containsKey(id))return;
        if(!RECEIPTS.add(id))return;
        if("queued_skill_connect".equals(code))QUEUED.add(id);
        note(id,"server",code,skill,-1,-1);
    }
    public static void notice(String reason){
        receipt(switch(reason){
            case "selected"->"selected";
            case "test_preview"->"preview_accepted";
            default->"rejected_"+reason;
        },null);
    }
    public static synchronized void visual(long id,Skill skill){
        if(id>0&&REQUESTS.containsKey(id)&&skill!=null)VISUALS.put(id,skill);
    }
    public static synchronized Map<Long,Skill> visualRequests(){return Map.copyOf(VISUALS);}
    public static synchronized void done(long id,String code,Skill skill,int hits,double damage){
        note(id,"outcome",code,skill,hits,damage);VISUALS.remove(id);QUEUED.remove(id);
    }
    private static synchronized boolean claimQueued(long id){
        return file!=null&&REQUESTS.containsKey(id)&&QUEUED.remove(id)&&RECEIPTS.remove(id);
    }
    /** Called only by the server-owned queue, not a network packet. Reuse the
     * original trace for dispatch, paid animation, confirmed hit and outcome. */
    public static void resumeQueued(ServerPlayer player,long id,Runnable actual){
        var server=player.serverLevel().getServer();
        if(id<=0||server.isDedicatedServer()||!server.isSingleplayerOwner(player.getGameProfile())
            ||server.getPlayerList().getPlayerCount()!=1||!claimQueued(id)){actual.run();return;}
        long before=CURRENT.get();CURRENT.set(id);
        note(id,"server","connect_dispatched");
        try{actual.run();}
        finally{
            synchronized(LocalActionTrace.class){
                if(!RECEIPTS.contains(id))receipt("returned_without_explicit_result",null);
            }
            CURRENT.set(before);
        }
    }
    private static synchronized boolean matches(long id,int action){
        if(file==null||id<=0)return false;
        String expected=switch(action){
            case 0,8->"guard";case 1->"dodge";case 3->"cycle";case 4,7->"skill";case 5->"select";default->"";
        };
        return expected.equals(REQUESTS.get(id))&&!RECEIPTS.contains(id);
    }
    /** Only the local integrated owner can attach a correlation ID. The action
     * itself executes identically when tracing is off, absent, or invalid. */
    public static void server(ServerPlayer player,long id,int action,Runnable actual){
        var server=player.serverLevel().getServer();
        if(!enabled()||id==0||server.isDedicatedServer()||!server.isSingleplayerOwner(player.getGameProfile())
            ||server.getPlayerList().getPlayerCount()!=1||!matches(id,action)){actual.run();return;}
        long before=CURRENT.get();CURRENT.set(id);
        note(id,"server","received");
        try{actual.run();}
        finally{
            synchronized(LocalActionTrace.class){
                if(!RECEIPTS.contains(id))receipt("returned_without_explicit_result",null);
            }
            CURRENT.set(before);
        }
    }
}
