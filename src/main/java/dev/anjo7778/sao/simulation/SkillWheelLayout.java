package dev.anjo7778.sao.simulation;

/** Responsive command ring geometry shared by editor, renderer and tests. */
public record SkillWheelLayout(int cx,int cy,int radius,int titleY,int panelY,int panelWidth,
                               boolean compact,boolean title,boolean hints){
    public static final double INNER=.42,OUTER=.985,SLOT_CENTER=.71;
    public static SkillWheelLayout of(int width,int height){
        if(width<1||height<1)throw new IllegalArgumentException("Invalid viewport");
        boolean tiny=height<150||width<190;
        int top=tiny?4:19,bottom=tiny?25:37;
        int r=Math.max(1,Math.min(128,Math.min((width-12)/2,(height-top-bottom)/2)));
        int cy=top+(height-top-bottom)/2;
        cy=Math.max(r,Math.min(height-r,cy));
        int panelY=Math.min(Math.max(0,height-(tiny?20:31)),cy+r+5);
        return new SkillWheelLayout(width/2,cy,r,Math.max(1,cy-r-13),panelY,
            Math.max(1,Math.min(width-8,244)),r<66,!tiny,!tiny);
    }
    public static int offsetX(int slot,int radius){return (int)Math.round(Math.sin(slot*Math.PI/4)*radius*SLOT_CENTER);}
    public static int offsetY(int slot,int radius){return (int)Math.round(-Math.cos(slot*Math.PI/4)*radius*SLOT_CENTER);}
    public static int nodeRadius(int radius){return Math.max(2,(int)Math.floor(radius*.195));}
    public static int coreRadius(int radius){return Math.max(1,(int)(radius*.39));}
    public static int iconSize(int radius){return Math.max(6,(int)(nodeRadius(radius)*1.26));}
    public static boolean showLabel(int radius){return radius>=87;}
    /** The editor can select only a visible circular node, not the gaps. */
    public static int hitNode(double x,double y,int radius){
        if(!Double.isFinite(x)||!Double.isFinite(y))return -1;
        double range=nodeRadius(radius)*1.12+2;
        for(int i=0;i<8;i++)if(Math.hypot(x-offsetX(i,radius),y-offsetY(i,radius))<=range)return i;
        return -1;
    }
}
