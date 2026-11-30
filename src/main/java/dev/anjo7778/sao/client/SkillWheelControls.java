package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.network.chat.Component;

/** Inert compatibility surface for historical favorites and input mixins.
 * Player progression uses WeaponMasteryScreen; no F10 binding, pointer capture,
 * hotbar interception, HUD, or cast is registered here. Saved favorites stay intact. */
public final class SkillWheelControls {
    private SkillWheelControls(){}
    public static boolean held(){return false;}
    static boolean visible(){return false;}
    static int selectedSlot(){return -1;}
    static String binding(){return "Weapon mastery";}
    static boolean learned(Skill skill){return false;}
    public static boolean keyboard(long window,int key,int scan,int action){return false;}
    public static boolean mouse(long window,int button,int action){return false;}
    public static boolean motion(double x,double y){return false;}
    static String label(Skill skill){return skill==null?"Empty":Component.translatable("skill.sao."+skill.name().toLowerCase(java.util.Locale.ROOT)).getString();}
    static long renderedFrames(){return 0;}
    static int renderedSlot(){return -1;}
}
