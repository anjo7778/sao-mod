package dev.anjo7778.sao.simulation;

import java.util.HashSet;
public final class SteelWeaponSpecChecks{
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var ids=new HashSet<String>();var masteries=new HashSet<CharacterProgress.Mastery>();
        for(var spec:SteelWeaponSpec.values()){
            require(ids.add(spec.id())&&masteries.add(spec.family.mastery),"Distinct identities and mastery tracks");
            require(spec.durability>0&&spec.attackSpeed()>0&&spec.impact>0,"Valid item stats");
        }
        require(SteelWeaponSpec.DAGGER.attackSpeed()>SteelWeaponSpec.LONGSWORD.attackSpeed()
            &&SteelWeaponSpec.LONGSWORD.attackSpeed()>SteelWeaponSpec.GREATSWORD.attackSpeed(),"Different attack speeds");
        require(SteelWeaponSpec.GREATSWORD.bonusDamage>SteelWeaponSpec.LONGSWORD.bonusDamage
            &&SteelWeaponSpec.LONGSWORD.bonusDamage>SteelWeaponSpec.DAGGER.bonusDamage,"Distinct damage balance");
        require(SteelWeaponSpec.SPEAR.family.reach>SteelWeaponSpec.DAGGER.family.reach,"Distinct weapon roles");
        var pair=WeaponRules.resolve(WeaponRules.Family.DAGGER,false,WeaponRules.Family.DAGGER,false);
        require(pair.style()==WeaponRules.Style.DUAL&&pair.mastery()==CharacterProgress.Mastery.DUAL_DAGGERS,"Dagger pairing metadata");
        require(!WeaponRules.resolve(WeaponRules.Family.GREATSWORD,false,WeaponRules.Family.SHIELD,false).compatible(),"Heavy grip rejects offhand weapon pairing");
        System.out.println("SAO_STEEL_WEAPON_SPEC_PASS");
    }
}
