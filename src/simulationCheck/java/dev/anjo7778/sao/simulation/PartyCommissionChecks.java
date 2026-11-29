package dev.anjo7778.sao.simulation;
import java.util.*;
import static dev.anjo7778.sao.simulation.AdventurerMarket.*;
public final class PartyCommissionChecks{
    private static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        for(int size=1;size<=4;size++){
            var before=new LinkedHashMap<UUID,Wallet>();
            for(int i=size;i>=1;i--)before.put(new UUID(1,i),NEW_WALLET);
            var paid=partyCommission(before,NEW_TREASURY);
            check(paid.paid()==10&&paid.treasury().col()==NEW_TREASURY.col()-10&&paid.treasury().partyCommissions()==1,"One bounty, not one per member");
            check(paid.wallets().values().stream().mapToInt(Wallet::partyEarned).sum()==10,"Exact integer remainder conservation");
            check(paid.wallets().get(new UUID(1,1)).partyEarned()==10/size+(10%size>0?1:0),"Stable remainder order");
            check(paid.wallets().values().stream().allMatch(w->w.huntKills()==0&&w.earned()==0),"No solo credit");
            var w=paid.wallets().get(new UUID(1,1));
            var t=paid.treasury();
            var scout=commission(w,t,0,1);check(scout.wallet().partyEarned()==w.partyEarned()&&scout.treasury().partyCommissions()==1,"Solo scouting preserves party earnings");
            var hunt=huntReward(scout.wallet(),scout.treasury());check(hunt.wallet().partyEarned()==w.partyEarned()&&hunt.treasury().partyCommissions()==1,"Solo hunt preserves party earnings");
            var goods=buyGoods(w,w.col(),2);check(goods!=null&&goods.col()==0&&goods.partyEarned()==w.partyEarned(),"Party earnings spendable exactly once");
            var material=payMaterials(w,3,3);check(material.wallet().partyEarned()==w.partyEarned(),"Material trade preserves party earnings");
            var dry=new Treasury(0,0,STARTING_TREASURY/SCOUT_COMMISSION,0);
            var none=partyCommission(before,dry);check(none.paid()==0&&none.wallets().equals(before)&&none.treasury().equals(dry),"Unfunded bounty produces no money");
        }
        System.out.println("SAO_PARTY_BOUNTY_CHECKS_PASS 1-4 contributions, conservation, spendability, unfunded rejection");
    }
}
