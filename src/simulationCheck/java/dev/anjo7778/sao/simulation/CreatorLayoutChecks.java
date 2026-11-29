package dev.anjo7778.sao.simulation;
public final class CreatorLayoutChecks{
    public static void main(String[] args){
        for(int w:new int[]{320,427,640,854,1280,1920})for(int h:new int[]{180,240,360,480,720,1080}){
            var l=CreatorLayout.of(w,h);
            if(l.navX()<0||l.stageX()<l.navX()+l.navW()||l.optionsX()<l.stageX()+l.stageW()
                ||l.optionsX()+l.optionsW()>w||l.bottom()>h-20||l.previewCenterX()<=l.stageX()
                ||l.previewCenterX()>=l.stageX()+l.stageW()||l.row()<10)
                throw new AssertionError("Creator layout overlap at "+w+"x"+h);
        }
        System.out.println("SAO_RPG_CREATOR_LAYOUT_PASS 36 viewport sizes");
    }
}
