package dev.anjo7778.sao.simulation;

/** Pixel-independent combat overlay bounds. Coordinates are GUI-scaled pixels.
 * Keeps the artwork, title and one selected-skill panel inside the viewport. */
public record SkillWheelLayout(int cx,int cy,int radius,int titleY,int panelY,int panelWidth,
                               boolean compact,boolean title,boolean hints){
    public static final double INNER=.46, OUTER=.975, SLOT_CENTER=.735;
    public static SkillWheelLayout of(int width,int height){
        if(width<1||height<1)throw new IllegalArgumentException("Invalid viewport");
        boolean tiny=height<150||width<190;
        int top=tiny?4:19,bottom=tiny?25:39;
        int r=Math.max(1,Math.min(132,Math.min((width-12)/2,(height-top-bottom)/2)));
        int cy=top+(height-top-bottom)/2;
        cy=Math.max(r,Math.min(height-r,cy));
        int panelY=Math.min(Math.max(0,height-(tiny?20:31)),cy+r+5);
        return new SkillWheelLayout(width/2,cy,r,Math.max(1,cy-r-13),panelY,
            Math.max(1,Math.min(width-8,244)),r<79,!tiny,!tiny);
    }
    public static int offsetX(int slot,int radius){return (int)Math.round(Math.sin(slot*Math.PI/4)*radius*SLOT_CENTER);}
    public static int offsetY(int slot,int radius){return (int)Math.round(-Math.cos(slot*Math.PI/4)*radius*SLOT_CENTER);}
    public static int iconSize(int radius){return Math.max(8,Math.min(35,(int)(radius*(radius>=79?.30:.34))));}
    public static boolean showLabel(int radius){return radius>=68;}
}
