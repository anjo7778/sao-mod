package dev.anjo7778.sao.simulation;

import java.util.UUID;
import java.util.SplittableRandom;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;

/** Version one bootstrap appearance. Existing UUID-derived base skins are unchanged.
 * Explicit saved choices take precedence; never seed from location, time or projection. */
public final class NpcAvatarDefaults {
    private NpcAvatarDefaults(){}
    public static final int SKIN_POOL_SIZE=32;
    public static int skinSlot(UUID id){return Math.floorMod(id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),29),SKIN_POOL_SIZE);}
    public static int sharedSkinSlot(UUID id){return Math.floorMod(id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),29),2048);}
    /** Choose among installed entries, not holes in the 2048-slot address space.
     * The final mix also disperses sequential UUIDs. Saved identities take priority. */
    public static int sharedSkinIndex(UUID id,int count){
        if(count<=0)throw new IllegalArgumentException("Empty skin library");
        long hash=id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),29);
        hash=(hash^(hash>>>30))*0xbf58476d1ce4e5b9L;
        hash=(hash^(hash>>>27))*0x94d049bb133111ebL;
        return (int)Long.remainderUnsigned(hash^(hash>>>31),count);
    }
    public static Integer availableSharedSlot(UUID id,java.util.NavigableSet<Integer> slots){
        if(slots.isEmpty())return null;
        int index=sharedSkinIndex(id,slots.size());
        for(int slot:slots)if(index--==0)return slot;
        throw new IllegalStateException("Skin slots changed during selection");
    }
    public static boolean femininePresentation(UUID id){return (id.getMostSignificantBits() & (1L<<35))!=0;}
    public static boolean preferredSlim(UUID id){return (id.getLeastSignificantBits() & (1L<<37))!=0;}
    public static AvatarAppearance v1(UUID id){
        var random=new SplittableRandom(id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),29)^0x65A61D438DF927B3L);
        // Keep existing base skin hair and body proportions until representative NPC
        // asset/rig captures pass. No automatic fantasy ancestry before world-mode approval.
        Outfit outfit=switch(random.nextInt(5)){
            case 0->Outfit.SCARF;case 1->Outfit.COAT;case 2->Outfit.MANTLE;default->Outfit.SKIN;
        };
        Tone tone=switch(random.nextInt(8)){
            case 0->Tone.OBSIDIAN;case 1->Tone.BROWN;case 2->Tone.GOLD;case 3->Tone.SILVER;
            case 4->Tone.CRIMSON;case 5->Tone.IVORY;case 6->Tone.INDIGO;default->Tone.TEAL;
        };
        return new AvatarAppearance(Body.STANDARD,Hair.SKIN,Ancestry.HUMAN,outfit,Tone.OBSIDIAN,tone,Relief.NORMAL);
    }
}
