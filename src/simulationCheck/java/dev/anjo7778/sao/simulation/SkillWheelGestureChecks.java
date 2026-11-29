package dev.anjo7778.sao.simulation;

public final class SkillWheelGestureChecks {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var g=new SkillWheelGesture();
        g.press();g.point(0,-50,20);require(g.release()==-1,"Quick tap cannot cast");
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4;
            g.press();g.tick();g.tick();g.tick();require(g.visible(),"Reveal after hold");
            g.point(Math.sin(a)*40,-Math.cos(a)*40,20);
            require(g.selected()==i&&g.release()==i&&g.release()==-1,"One radial release per slot");
        }
        g.press();g.tick();g.tick();g.tick();g.point(0,-50,20);g.point(0,0,20);
        require(g.release()==-1,"Neutral release");
        g.press();require(g.numberPressed(3)==3&&g.numberPressed(3)==-1,"Direct key, no auto-repeat");
        require(g.numberPressed(5)==5,"Second manual chain");
        g.numberReleased(3);require(g.numberPressed(3)==3,"Repress is a new intent");
        g.tick();g.tick();g.tick();g.point(0,-50,20);
        require(!g.visible()&&g.release()==-1,"Chord suppresses wheel/release cast");
        g.press();g.tick();g.tick();g.tick();g.point(40,0,20);g.cancel();require(g.release()==-1,"Focus/screen cancellation");
        require(SkillWheelGesture.sector(Double.NaN,0,20)==-1&&SkillWheelGesture.sector(5,0,0)==-1,"Invalid samples fail closed");
        System.out.println("SAO_SKILL_WHEEL_GESTURE_PASS");
    }
}
