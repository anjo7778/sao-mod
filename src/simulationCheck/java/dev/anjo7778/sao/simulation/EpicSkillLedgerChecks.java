package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.SwordActions.Skill.*;

public final class EpicSkillLedgerChecks {
    private static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        var ledger=new EpicSkillLedger(null,null,100);
        require(!ledger.begin(100,2,100),"Mastery locked");
        require(!ledger.begin(100,3,25.99f),"Actual insufficient stamina");
        require(!ledger.begin(100,3,Float.NaN),"Invalid stamina");
        require(ledger.begin(100,3,26),"Exact paid skill");
        require(ledger.cooldown(HORIZONTAL,101)==99&&ledger.cooldown(SLANT,101)==29,"Personal and global cooldown");
        require(!ledger.begin(101,99,100),"No duplicate start");
        require(!ledger.select(SONIC_LEAP,6)&&!ledger.select(HORIZONTAL_SQUARE,8),"Unlearned skills unavailable");
        var advance=new EpicSkillLedger(null,null,100);
        require(advance.select(SONIC_LEAP,7)&&!advance.begin(100,7,33.9f)&&advance.begin(100,7,34),"Advancing skill mastery and exact stamina gate");
        require(advance.cooldown(SONIC_LEAP,100)==160,"Advancing skill retains original cooldown");
        require(!ledger.select(VERTICAL,4)&&ledger.select(SLANT,4),"Learned selection only");
        require(!ledger.begin(123,4,100)&&ledger.begin(130,4,20),"Global delay survives skill switch");
        var saved=ledger.save(131,80);
        var restored=new EpicSkillLedger(saved,ledger.selected(),132);
        require(restored.selected()==SLANT&&restored.cooldown(SLANT,132)==88&&restored.recovering(132),"Durable selection and recovery");
        require(restored.cooldown(HORIZONTAL,132)==68&&restored.next(5)==VERTICAL,"No reset of prior skill");
        require(!restored.begin(132,99,100),"Reload cannot replay a paid animation");
        require(restored.begin(220,99,100),"Cooldown expires");
        var test=new EpicSkillLedger(null,null,100);
        require(test.select(HORIZONTAL,100)&&test.begin(100,100,100,true),"Free isolated test action");
        require(test.cooldown(HORIZONTAL,101)==0,"Cooldown bypass is temporary ledger only");
        require(!test.begin(101,100,100,true),"Never bypass animation recovery");
        require(test.begin(140,100,100,false)&&test.cooldown(HORIZONTAL,140)>0,"Paid cooldown can be re-enabled");
        var direct=new EpicSkillLedger(null,null,200);
        require(!direct.beginSkill(SLANT,200,3,100,false)&&direct.selected()==HORIZONTAL,"Rejected direct mastery leaves selection unchanged");
        require(!direct.beginSkill(SLANT,200,4,19,false)&&direct.selected()==HORIZONTAL,"Rejected direct stamina leaves selection unchanged");
        require(direct.beginSkill(SLANT,200,4,20,false)&&direct.selected()==SLANT,"One direct action selects and reserves");
        require(!direct.beginSkill(VERTICAL,201,99,100,false)&&direct.selected()==SLANT,"No double dispatch in recovery");
        require(direct.cooldown(SLANT,201)==89&&direct.cooldown(VERTICAL,201)==29,"Same paid cooldown rules");
        System.out.println("SAO_EPIC_SKILL_LEDGER_PASS");
    }
}
