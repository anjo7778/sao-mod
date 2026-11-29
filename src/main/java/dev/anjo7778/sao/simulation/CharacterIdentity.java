package dev.anjo7778.sao.simulation;

import java.util.Objects;

/** Character alias and a requested starter preference, never an inventory entitlement. */
public record CharacterIdentity(String name,Starter starter) {
    public enum Starter {
        SWORD("sao:sword","One-handed sword"), AXE("sao:axe","Axe"), BOW("sao:bow","Bow");
        public final String id,label;
        Starter(String id,String label){this.id=id;this.label=label;}
        public static Starter byId(String id){
            for(var s:values())if(s.id.equals(id))return s;
            throw new IllegalArgumentException("Unknown starter preference");
        }
    }
    public CharacterIdentity {
        Objects.requireNonNull(starter);
        if(name==null)throw new IllegalArgumentException("Missing character name");
        name=name.strip();
        int n=name.codePointCount(0,name.length());
        if(n<3||n>24||name.length()>48||!name.codePoints().anyMatch(Character::isLetterOrDigit)
            ||!name.codePoints().allMatch(cp->Character.isLetterOrDigit(cp)||cp==' '||cp=='-'||cp=='_'||cp=='\''))
            throw new IllegalArgumentException("Use 3–24 letters, digits, spaces, hyphens, underscores or apostrophes");
    }
}
