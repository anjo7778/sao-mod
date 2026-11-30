package dev.anjo7778.sao.simulation;

/** Native GUI coordinates; large model stage, bounded option panel and footer.
 * Independent of frame rate and framebuffer scaling. */
public record CreatorLayout(int width,int height,int margin,int top,int bottom,
                            int navX,int navW,int stageX,int stageW,int optionsX,int optionsW,int row) {
    public static CreatorLayout of(int w,int h){
        boolean compact=w<600||h<360;
        int margin=Math.max(5,Math.min(14,w/70)),gap=compact?5:10;
        int available=w-2*margin-2*gap;
        int nav=compact?Math.max(64,Math.min(124,available*18/100)):Math.max(116,Math.min(136,available*18/100));
        int options=compact?Math.max(105,Math.min(252,available*35/100)):Math.max(220,Math.min(280,available*34/100));
        int stage=Math.max(20,available-nav-options);
        int top=compact?31:58,bottom=Math.max(top+28,h-(compact?44:68));
        int row=compact?Math.max(10,Math.min(23,(bottom-top-28)/7-2)):Math.max(20,Math.min(32,(bottom-top-64)/6-6));
        return new CreatorLayout(w,h,margin,top,bottom,margin,nav,margin+nav+gap,stage,
            margin+nav+gap+stage+gap,options,row);
    }
    public int panelHeight(){return bottom-top;}
    public int previewCenterX(){return stageX+stageW/2;}
    public int previewCenterY(){return top+panelHeight()/2;}
    public int optionLeft(){return optionsX+(width<600||height<360?5:14);}
    public int optionWidth(){return optionsW-(width<600||height<360?10:28);}
    public int optionTop(){return top+(width<600||height<360?26:54);}
}
