package dev.anjo7778.sao.item;

import net.minecraft.world.item.Item;

public final class AccessoryItem extends Item {
    public enum Kind { RING, AMULET }
    private final Kind kind;
    public AccessoryItem(Kind kind){super(new Item.Properties().stacksTo(1));this.kind=kind;}
    public Kind kind(){return kind;}
    public int price(){return kind==Kind.RING?24:20;}
}
