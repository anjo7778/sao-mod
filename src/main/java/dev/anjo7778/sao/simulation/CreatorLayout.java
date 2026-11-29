package dev.anjo7778.sao.simulation;

/** Native GUI coordinates; large model stage, bounded option panel and footer.
 * Independent of frame rate and framebuffer scaling. */
public record CreatorLayout(int width,int height,int margin,int top,int bottom,
                            int navX,int navW,int stageX,int stageW,int optionsX,int optionsW,int row) {
    public static CreatorLayout of(int w,int h){
        int margin=Math.max(5,Math.min(14,w/70)),gap=5;
        int available=w-2*margin-2*gap;
        int nav=Math.max(64,Math.min(124,available*18/100));
        int options=Math.max(105,Math.min(252,available*35/100));
        int stage=Math.max(20,available-nav-options);
        int top=31,bottom=Math.max(top+28,h-35);
        int row=Math.max(10,Math.min(23,(bottom-top-28)/7-2));
        return new CreatorLayout(w,h,margin,top,bottom,margin,nav,margin+nav+gap,stage,
            margin+nav+gap+stage+gap,options,row);
    }
    public int panelHeight(){return bottom-top;}
    public int previewCenterX(){return stageX+stageW/2;}
    public int previewCenterY(){return top+panelHeight()/2;}
    public int optionLeft(){return optionsX+5;}
    public int optionWidth(){return optionsW-10;}
    public int optionTop(){return top+26;}
}
