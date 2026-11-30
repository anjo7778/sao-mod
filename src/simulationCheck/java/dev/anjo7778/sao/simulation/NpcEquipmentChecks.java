package dev.anjo7778.sao.simulation;

import java.util.*;
import static dev.anjo7778.sao.simulation.AdventurerMarket.*;
import static dev.anjo7778.sao.simulation.MaterialRules.CraftQuality.*;
import static dev.anjo7778.sao.simulation.NpcRoster.Ambition.*;

public final class NpcEquipmentChecks {
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args){
        check(NpcEquipmentChoice.upgrade(STANDARD,FINE,80,48,MASTERY),"Mastery buys a meaningful affordable upgrade");
        check(!NpcEquipmentChoice.upgrade(STANDARD,FINE,100,48,WEALTH),"Saver declines a marginal upgrade");
        check(!NpcEquipmentChoice.upgrade(STANDARD,MASTERWORK,50,40,MASTERY),"Reserve survives expensive purchase");
        check(!NpcEquipmentChoice.upgrade(FINE,STANDARD,100,20,MASTERY),"No inferior quality purchase");
        check(creditResale(NEW_WALLET,20,19)==null,"Cannot pay unfunded resale");
        check(creditResale(NEW_WALLET,0,100)==null,"No zero-value ledger");
        var w=creditResale(NEW_WALLET,20,20);
        check(w.col()==120&&w.resaleEarned()==20&&w.goodsOrders()==0,"Actual resale funds work before first purchase");
        var paid=buyGoods(w,80,1);
        check(paid!=null&&paid.col()==40&&paid.resaleEarned()==20,"Resale income spendable and preserved");
        check(buyGoods(paid,41,2)==null,"No overspending");
        check(buyGoods(paid,1,1)==null,"Purchase replay rejected");
        var materials=payMaterials(paid,6,6).wallet();
        check(materials.col()==46&&materials.resaleEarned()==20,"Materials preserve resale ledger");
        var scout=commission(materials,NEW_TREASURY,0,1);
        check(scout.wallet().col()==56&&scout.wallet().resaleEarned()==20,"Scouting preserves resale ledger");
        var hunt=huntReward(scout.wallet(),scout.treasury());
        check(hunt.wallet().col()==66&&hunt.wallet().resaleEarned()==20,"Hunt preserves resale ledger");
        var id=new UUID(0,1);var party=partyCommission(Map.of(id,hunt.wallet()),hunt.treasury());
        check(party.wallets().get(id).col()==76&&party.wallets().get(id).resaleEarned()==20,"Party preserves resale ledger");
        var supplies=buy(new AdventurerMind.Needs(100,20,100,0,0),party.wallets().get(id),new Shop(Service.SUPPLIES,0),2,true);
        check(supplies!=null&&supplies.wallet().col()==64&&supplies.wallet().resaleEarned()==20,"Service purchase preserves resale ledger");
        System.out.println("SAO_NPC_EQUIPMENT_CHECKS_PASS");
    }
}
