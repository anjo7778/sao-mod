package dev.anjo7778.sao.simulation;

/** Starter steel weapon balance and recipe metadata. Family mastery IDs are
 * already durable in CharacterProgress. Attack speed and damage are native
 * item attributes; the installed Epic Fight preset determines actual colliders. */
public enum SteelWeaponSpec {
    DAGGER(WeaponRules.Family.DAGGER,1,-1.8f,260,"dagger",0.5f),
    LONGSWORD(WeaponRules.Family.LONGSWORD,4,-2.7f,390,"longsword",1.3f),
    GREATSWORD(WeaponRules.Family.GREATSWORD,6,-3.0f,480,"greatsword",2f),
    SPEAR(WeaponRules.Family.SPEAR,3,-2.6f,350,"spear",1.15f);
    public final WeaponRules.Family family;
    public final int bonusDamage,durability;
    public final float speedModifier,impact;
    public final String epicType;
    SteelWeaponSpec(WeaponRules.Family family,int bonusDamage,float speedModifier,int durability,String epicType,float impact){
        this.family=family;this.bonusDamage=bonusDamage;this.speedModifier=speedModifier;
        this.durability=durability;this.epicType=epicType;this.impact=impact;
    }
    public String id(){return "steel_"+name().toLowerCase(java.util.Locale.ROOT);}
    public double attackSpeed(){return 4+speedModifier;}
}
