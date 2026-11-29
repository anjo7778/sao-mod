package dev.anjo7778.sao.simulation;

/** Input-independent eight-sector gesture state. Caller owns physical key
 * edges, focus, actual slot contents, and the server-validated cast intent. */
public final class SkillWheelGesture {
    public static final int SLOTS=8, NONE=-1, REVEAL_TICKS=3;
    private boolean held,chord;
    private int age,selected=NONE,numberMask;
    public boolean held(){return held;}
    public boolean capturingPointer(){return held&&!chord;}
    public boolean visible(){return held&&!chord&&age>=REVEAL_TICKS;}
    public int selected(){return selected;}
    public void press(){
        if(held)return;
        held=true;chord=false;age=0;numberMask=0;selected=NONE;
    }
    public void tick(){if(held&&age<REVEAL_TICKS)age++;}
    /** Slot zero at top; clockwise numbering. Nonfinite or neutral samples cancel selection. */
    public static int sector(double dx,double dy,double deadzone){
        if(!Double.isFinite(dx)||!Double.isFinite(dy)||!Double.isFinite(deadzone)||deadzone<=0||Math.hypot(dx,dy)<deadzone)return NONE;
        double angle=Math.atan2(dx,-dy);
        return Math.floorMod((int)Math.floor(angle/(Math.PI/4)+.5),SLOTS);
    }
    public void point(double dx,double dy,double deadzone){
        if(held&&!chord)selected=sector(dx,dy,deadzone);
    }
    /** Number key physical press: suppress any radial release, even on an empty slot.
     * Auto-repeat of the same held key never dispatches twice. */
    public int numberPressed(int slot){
        if(!held||slot<0||slot>=SLOTS)return NONE;
        chord=true;selected=NONE;
        int bit=1<<slot;if((numberMask&bit)!=0)return NONE;
        numberMask|=bit;return slot;
    }
    public void numberReleased(int slot){if(slot>=0&&slot<SLOTS)numberMask&=~(1<<slot);}
    public int release(){
        int slot=held&&!chord&&visible()?selected:NONE;
        cancel();return slot;
    }
    public void cancel(){held=false;chord=false;age=0;selected=NONE;numberMask=0;}
}
