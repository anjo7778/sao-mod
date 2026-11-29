package dev.anjo7778.sao.simulation;

public final class PostRenderCaptureChecks {
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        var w=new PostRenderCaptureWindow(40);
        require(!w.ready(),"Wait for the first new game tick");
        for(int tick=1;tick<=160;tick++){
            w.tick();if(w.ready()){w.captured();require(!w.ready(),"No duplicate on another render in same tick");}
        }
        require(w.frames()==40&&!w.active(),"Exact 40-frame upper bound");
        w=new PostRenderCaptureWindow(40);
        for(int tick=0;tick<100;tick++)w.tick();
        require(w.ready(),"Missed renders are not queued");
        w.captured();require(w.frames()==1&&!w.ready(),"Only one fresh sample after skipped ticks");
        for(int tick=0;tick<60;tick++)w.tick();
        require(w.ready(),"May sample final eligible render");w.captured();
        require(w.frames()==2&&!w.active(),"Skipped renders cannot extend lifetime");
        w=new PostRenderCaptureWindow(10);
        for(int tick=0;tick<8;tick++){w.tick();if(w.ready())w.captured();}
        w.extend(40);
        for(int tick=8;tick<200;tick++){w.tick();if(w.ready())w.captured();}
        require(w.frames()==40&&!w.active(),"Menu-to-skill overlap stays within cap");
        w=new PostRenderCaptureWindow(10);
        for(int i=0;i<41;i++)w.tick();
        require(w.frames()==0&&!w.active()&&!w.ready(),"No-render clip expires, no capture later");
        w=new PostRenderCaptureWindow(10);w.tick();w.close();w.extend(40);
        require(!w.active()&&!w.ready(),"Closed clip cannot restart");
        require(LocalCaptureBudget.frames("skill",SwordActions.Skill.HORIZONTAL)==11,"Short attack uses bounded short clip");
        require(LocalCaptureBudget.frames("skill",SwordActions.Skill.ECLIPSE)==40,"Long combo retains full capture");
        require(LocalCaptureBudget.frames("menu",null)==10&&LocalCaptureBudget.frames("manual",null)==40,"Existing menu/manual sizes");
        require(LocalCaptureBudget.frames("guard",null)==10&&LocalCaptureBudget.frames("dodge",null)==10,"Short defensive actions");
        long used=0;
        for(int i=0;i<LocalCaptureBudget.MAX_CLIPS;i++){
            long quota=LocalCaptureBudget.share(used,i);
            require(quota>0&&quota<=LocalCaptureBudget.MAX_BYTES-used,"Every clip retains budget");
            require(LocalCaptureBudget.firstFrameTarget(quota,40)>0,"Positive per-frame target");
            used+=quota;
        }
        require(used==LocalCaptureBudget.MAX_BYTES,"All slots share hard session cap");
        require(LocalCaptureBudget.share(used,12)==0,"No thirteenth slot");
        long original=LocalCaptureBudget.share(0,0);
        require(LocalCaptureBudget.share(original/2,1)>original,"Unused budget redistributed");
        int width=960;while(width>320){int next=LocalCaptureBudget.smaller(width);require(next<width&&next>=320,"Monotonic fixed-width selection");width=next;}
        require(LocalCaptureBudget.smaller(320)==320&&LocalCaptureBudget.smaller(200)==200,"No forced upscaling");
        System.out.println("SAO_POST_RENDER_CAPTURE_PASS");
    }
}
