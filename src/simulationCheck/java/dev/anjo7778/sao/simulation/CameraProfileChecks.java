package dev.anjo7778.sao.simulation;

public final class CameraProfileChecks {
    private static void require(boolean b){if(!b)throw new AssertionError("Camera profile check failed");}
    public static void main(String[] args){
        for(var mode:CameraProfile.Mode.values())for(int zoom=6;zoom<=10;zoom++)for(int y=-1;y<=2;y++){
            var p=new CameraProfile(mode,zoom,y);require(p.distance()>=3&&p.distance()<=5);
            require(p.withZoom(100).zoom()==10&&p.withZoom(-1).zoom()==6);
            require(p.withElevation(100).elevation()==2&&p.withElevation(-100).elevation()==-1);
        }
        require(CameraProfile.DEFAULT.withMode(CameraProfile.Mode.LEFT).shoulder()==5);
        require(CameraProfile.DEFAULT.withMode(CameraProfile.Mode.RIGHT).shoulder()==-5);
        float current=5;
        current=CameraProfile.recover(current,.7f,.016);require(current==.7f);
        for(int i=0;i<200;i++){
            float next=CameraProfile.recover(current,5,.016);require(next>=current&&next<=5);current=next;
        }
        require(current>4.99f&&CameraProfile.recover(current,.2f,.016)==.2f);
        require(CameraProfile.recover(Float.NaN,4,.02)==4&&CameraProfile.recover(4,Float.NaN,.02)==0);
        System.out.println("SAO_CAMERA_PROFILE_PASS safe distance and obstruction recovery");
    }
}
