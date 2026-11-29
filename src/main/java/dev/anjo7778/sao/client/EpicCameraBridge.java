package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.CameraProfile;
import yesman.epicfight.config.ClientConfig;
import yesman.epicfight.config.ClientConfig.TPSActivationType;

/** Use Epic Fight's existing TPS controller, collision and target alignment.
 * Never replace its camera transform or create a second lock-on owner. */
final class EpicCameraBridge {
    private EpicCameraBridge(){}
    record Live(TPSActivationType mode,int horizontal,int vertical,int zoom){}
    static Live snapshot(){return new Live(ClientConfig.tpsType,ClientConfig.cameraHorizontalLocation,ClientConfig.cameraVerticalLocation,ClientConfig.cameraZoom);}
    static CameraProfile profile(){
        var s=snapshot();
        var mode=s.mode()==null||s.mode()==TPSActivationType.DISABLED?CameraProfile.Mode.VANILLA:
            s.mode()==TPSActivationType.ON_AIMING?CameraProfile.Mode.AIM_ONLY:
            s.horizontal()==0?CameraProfile.Mode.CENTER:s.horizontal()<0?CameraProfile.Mode.RIGHT:CameraProfile.Mode.LEFT;
        return new CameraProfile(mode,Math.max(6,Math.min(10,s.zoom())),Math.max(-1,Math.min(2,s.vertical())));
    }
    static void restore(Live s){
        ClientConfig.tpsType=s.mode();ClientConfig.cameraHorizontalLocation=s.horizontal();
        ClientConfig.cameraVerticalLocation=s.vertical();ClientConfig.cameraZoom=s.zoom();
    }
    static void preview(CameraProfile p){
        ClientConfig.tpsType=switch(p.mode()){
            case VANILLA->TPSActivationType.DISABLED;
            case AIM_ONLY->TPSActivationType.ON_AIMING;
            default->TPSActivationType.ALWAYS;
        };
        if(p.mode()!=CameraProfile.Mode.VANILLA){
            ClientConfig.cameraHorizontalLocation=p.shoulder();
            ClientConfig.cameraVerticalLocation=p.elevation();
            ClientConfig.cameraZoom=p.zoom();
        }
    }
    /** An explicit Apply changes only Epic Fight's corresponding client config. */
    static void apply(CameraProfile p){
        var before=snapshot();
        try{
            preview(p);
            ClientConfig.TPS_TYPE.set(ClientConfig.tpsType);ClientConfig.TPS_TYPE.save();
            if(p.mode()!=CameraProfile.Mode.VANILLA){
                ClientConfig.CAMERA_HORIZONTAL_LOCATION.set(ClientConfig.cameraHorizontalLocation);ClientConfig.CAMERA_HORIZONTAL_LOCATION.save();
                ClientConfig.CAMERA_VERTICAL_LOCATION.set(ClientConfig.cameraVerticalLocation);ClientConfig.CAMERA_VERTICAL_LOCATION.save();
                ClientConfig.CAMERA_ZOOM.set(ClientConfig.cameraZoom);ClientConfig.CAMERA_ZOOM.save();
            }
        }catch(RuntimeException|LinkageError ex){
            restore(before);throw ex;
        }
    }
    static boolean active(){return yesman.epicfight.api.client.camera.EpicFightCameraAPI.getInstance().isTPSMode();}
}
