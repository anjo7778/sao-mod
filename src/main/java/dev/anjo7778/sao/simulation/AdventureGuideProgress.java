package dev.anjo7778.sao.simulation;

/** An optional local guide. No inventory or progression rewards.
 * FAVORITES retains its historical save key for the new mastery-screen step. */
public enum AdventureGuideProgress {
    MOVE("Move around the town"), EQUIP("Equip a weapon"), MENU("Open your SAO menu"),
    FAVORITES("Open your weapon mastery tree"), FIELD("Explore outside the safe zone"),
    COMPLETE("Guide completed"), SKIPPED("Guide dismissed");
    public final String title;
    AdventureGuideProgress(String title){this.title=title;}
    public boolean active(){return ordinal()<COMPLETE.ordinal();}
    public AdventureGuideProgress next(){return active()?values()[ordinal()+1]:this;}
}
