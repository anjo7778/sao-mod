package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Fixed eight-slot sword-family loadout. Stable IDs; never grants mastery. */
public record SkillFavorites(List<String> ids) {
    public static final int SLOTS=8;
    public static final SkillFavorites DEFAULT=new SkillFavorites(List.of("sao:horizontal","","","","","","",""));
    public SkillFavorites{
        ids=List.copyOf(ids);
        if(ids.size()!=SLOTS)throw new IllegalArgumentException("Expected eight slots");
        for(var id:ids)if(!id.isEmpty()&&(id.length()>96||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")))
            throw new IllegalArgumentException("Invalid skill identifier");
    }
    public static String id(Skill skill){return skill==null?"":"sao:"+skill.name().toLowerCase(Locale.ROOT);}
    public Skill skill(int slot){
        if(slot<0||slot>=SLOTS)return null;
        for(var s:Skill.values())if(id(s).equals(ids.get(slot)))return s;
        return null;
    }
    public SkillFavorites with(int slot,Skill skill){
        if(slot<0||slot>=SLOTS)throw new IllegalArgumentException("Invalid slot");
        var copy=new ArrayList<>(ids);copy.set(slot,id(skill));return new SkillFavorites(copy);
    }
    public String encode(){return "1;"+String.join(";",ids);}
    public static SkillFavorites decode(String wire){
        if(wire==null||wire.length()>800)throw new IllegalArgumentException("Invalid loadout size");
        var fields=wire.split(";",-1);
        if(fields.length!=SLOTS+1||!"1".equals(fields[0]))throw new IllegalArgumentException("Invalid loadout schema");
        return new SkillFavorites(Arrays.asList(fields).subList(1,fields.length));
    }
}
