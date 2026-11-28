package dev.anjo7778.sao.simulation;

/** Responsive GUI-pixel layout; never change Minecraft's global GUI scale. */
public final class HudLayout {
    public enum Size {
        COMPACT(168,.34,25,132,13,122),
        STANDARD(208,.43,29,150,15,138),
        CLASSIC(264,.54,0,150,16,150);
        public final int cap,compactHeight,statusCap,rowStep,targetCap;
        final double share;
        Size(int cap,double share,int compactHeight,int statusCap,int rowStep,int targetCap){
            this.cap=cap;this.share=share;this.compactHeight=compactHeight;
            this.statusCap=statusCap;this.rowStep=rowStep;this.targetCap=targetCap;
        }
        public static Size parse(String raw){
            try{return valueOf(raw);}catch(IllegalArgumentException|NullPointerException e){return COMPACT;}
        }
    }
    private HudLayout(){}
    public static int width(int screen,Size size){
        int usable=Math.max(1,screen-18);
        int nominal=Math.max(88,(int)Math.round(screen*size.share));
        return Math.min(usable,Math.min(size.cap,nominal));
    }
    public static int height(int width,Size size){
        if(size==Size.CLASSIC)return (int)Math.ceil(width*64/400.0);
        return size.compactHeight;
    }
    public static int statusWidth(int gaugeWidth,Size size){return Math.min(gaugeWidth,size.statusCap);}
    public static int targetWidth(int screen,Size size){
        return Math.max(1,Math.min(Math.max(1,screen-18-width(screen,size)-10),Math.min(size.targetCap,Math.max(70,screen/3))));
    }
    /** Stepped lower edge and angled right tip, recalling the Aincrad gauge silhouette. */
    public static int barRight(int width,int row,int rows){
        if(width<=0||rows<=0||row<0||row>=rows)return 0;
        return Math.max(1,row>=rows-2?(int)Math.round(width*.66):width-Math.max(0,row/2));
    }
}
