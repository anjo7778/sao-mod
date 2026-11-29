package dev.anjo7778.sao.simulation;

import java.util.Objects;

/** Versioned cosmetic choices. No combat, reach, health or entity size changes.
 * Enum names are stable on-disk IDs; never rename existing IDs. */
public record AvatarAppearance(Body body, Hair hair, Ancestry ancestry, Outfit outfit, Tone hairTone, Tone accessoryTone, Relief relief, StudioStyle studio) {
    public enum Body {
        STANDARD("Standard",1,1,1), LITHE("Lithe",.91f,1.02f,.92f),
        TALL("Tall",.96f,1.10f,.96f), STURDY("Sturdy",1.12f,.97f,1.08f),
        PETITE("Petite",.94f,.91f,.95f);
        public final String label; public final float width,height,depth;
        Body(String label,float width,float height,float depth){this.label=label;this.width=width;this.height=height;this.depth=depth;}
    }
    public enum Hair {
        SKIN("From skin"), BOB("Layered bob"), LONG("Long layers"), SPIKED("Swept spikes"), PONYTAIL("Ponytail");
        public final String label;Hair(String label){this.label=label;}
    }
    public enum Ancestry {
        HUMAN("Human"), WOLF("Wolfkin"), CAT("Catkin"), FOX("Foxkin"), RABBIT("Rabbitkin"),
        LION("Lionkin"), DEER("Deerkin"), BEAR("Bearkin"), TIGER("Tigerkin"), AVIAN("Avian");
        public final String label;Ancestry(String label){this.label=label;}
    }
    public enum Outfit {
        SKIN("From skin"), SCARF("Traveler scarf"), COAT("Split coat"), MANTLE("Shoulder mantle");
        public final String label;Outfit(String label){this.label=label;}
    }
    public enum Relief {
        OFF("Off",0), SUBTLE("Subtle",.22f), NORMAL("Normal",.48f), DEEP("Deep",.85f), CONNECTED("Solid",.35f), ARTWORK("Artwork",.14f);
        public final String label; public final float pixels;
        Relief(String label,float pixels){this.label=label;this.pixels=pixels;}
        public boolean connected(){return this==CONNECTED||this==ARTWORK;}
    }
    public enum Tone {
        OBSIDIAN("Obsidian",0xff302730), BROWN("Chestnut",0xff765044),
        GOLD("Gold",0xffb98a55), SILVER("Silver",0xffd2d1d8),
        CRIMSON("Crimson",0xff8e3345), IVORY("Ivory",0xffe7d6bc),
        INDIGO("Indigo",0xff435375), TEAL("Teal",0xff3d847f);
        public final String label; public final int color;
        Tone(String label,int color){this.label=label;this.color=color;}
    }
    public static final AvatarAppearance DEFAULT=new AvatarAppearance(Body.STANDARD,Hair.SKIN,Ancestry.HUMAN,Outfit.SKIN,Tone.OBSIDIAN,Tone.CRIMSON);
    public AvatarAppearance(Body body,Hair hair,Ancestry ancestry,Outfit outfit,Tone hairTone,Tone accessoryTone){
        this(body,hair,ancestry,outfit,hairTone,accessoryTone,Relief.NORMAL);
    }
    public AvatarAppearance(Body body,Hair hair,Ancestry ancestry,Outfit outfit,Tone hairTone,Tone accessoryTone,Relief relief){
        this(body,hair,ancestry,outfit,hairTone,accessoryTone,relief,StudioStyle.DEFAULT);
    }
    public AvatarAppearance {
        Objects.requireNonNull(body);Objects.requireNonNull(hair);Objects.requireNonNull(ancestry);
        Objects.requireNonNull(outfit);Objects.requireNonNull(hairTone);Objects.requireNonNull(accessoryTone);Objects.requireNonNull(relief);Objects.requireNonNull(studio);
    }
    public boolean hasGeometry(){return hair!=Hair.SKIN||ancestry!=Ancestry.HUMAN||outfit!=Outfit.SKIN||studio.motion().accessories()!=0;}
    /** Texture-first choice. Explicit race attachments remain unchanged. */
    public AvatarAppearance artwork(){
        return withHair(Hair.SKIN).withOutfit(Outfit.SKIN).withRelief(Relief.ARTWORK)
            .withStudio(studio.withMotion(studio.motion().artwork()));
    }
    public AvatarAppearance withBody(Body b){return new AvatarAppearance(b,hair,ancestry,outfit,hairTone,accessoryTone,relief,studio);}
    public AvatarAppearance withHair(Hair h){return new AvatarAppearance(body,h,ancestry,outfit,hairTone,accessoryTone,relief,studio);}
    public AvatarAppearance withAncestry(Ancestry a){return new AvatarAppearance(body,hair,a,outfit,hairTone,accessoryTone,relief,studio);}
    public AvatarAppearance withOutfit(Outfit o){return new AvatarAppearance(body,hair,ancestry,o,hairTone,accessoryTone,relief,studio);}
    public AvatarAppearance withHairTone(Tone t){return new AvatarAppearance(body,hair,ancestry,outfit,t,accessoryTone,relief,studio);}
    public AvatarAppearance withAccessoryTone(Tone t){return new AvatarAppearance(body,hair,ancestry,outfit,hairTone,t,relief,studio);}
    public AvatarAppearance withRelief(Relief r){return new AvatarAppearance(body,hair,ancestry,outfit,hairTone,accessoryTone,r,studio);}
    public AvatarAppearance withStudio(StudioStyle s){return new AvatarAppearance(body,hair,ancestry,outfit,hairTone,accessoryTone,relief,s);}
    public static <E extends Enum<E>> E step(E value,int delta){var options=value.getDeclaringClass().getEnumConstants();return options[Math.floorMod(value.ordinal()+delta,options.length)];}
}
