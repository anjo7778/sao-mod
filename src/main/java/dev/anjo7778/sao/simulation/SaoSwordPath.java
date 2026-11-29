package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Original, actor-relative sword arcs: +x right, +y up, -z forward in the
 * Epic Fight biped frame. Each strike owns an actual sweep plane and timing.
 * These curves define blade direction, never an independent damage source. */
public record SaoSwordPath(Plane plane,int direction,float pre,float contact,float duration,float turning) {
    public enum Plane { HORIZONTAL, DIAGONAL, VERTICAL, REVERSE_DIAGONAL;
        public boolean diagonal(){return this==DIAGONAL||this==REVERSE_DIAGONAL;}
    }
    public record Frame(float x,float y,float z,float yaw,float planeX,float planeY){}
    public SaoSwordPath {
        if(plane==null||Math.abs(direction)!=1||pre<.10f||contact<=pre||duration<=contact
            ||duration>.85f||!Float.isFinite(turning)||Math.abs(turning)>1)throw new IllegalArgumentException("Invalid sword path");
    }
    public static SaoSwordPath get(Skill skill,int strike){
        if(skill==null||strike<0||strike>=skill.move.hits)return null;
        return switch(skill){
            case HORIZONTAL->new SaoSwordPath(Plane.HORIZONTAL,1,.19f,.43f,.72f,.28f);
            case SLANT->new SaoSwordPath(Plane.DIAGONAL,1,.18f,.40f,.68f,.22f);
            case VERTICAL->new SaoSwordPath(Plane.VERTICAL,1,.23f,.46f,.77f,.05f);
            case SONIC_LEAP->new SaoSwordPath(Plane.VERTICAL,1,.22f,.44f,.72f,.04f);
            // Forehand, backhand, turn into second backhand, forehand.
            case HORIZONTAL_SQUARE->new SaoSwordPath(Plane.HORIZONTAL,strike==0||strike==3?1:-1,
                .13f,.34f,strike==3?.68f:.58f,strike==2?.64f:.30f);
            // Overhead down, two ascending cuts, final overhead cut.
            case VERTICAL_SQUARE->new SaoSwordPath(Plane.VERTICAL,strike==0||strike==3?1:-1,
                .14f,.36f,strike==3?.72f:.61f,.06f);
            // Expanded original techniques, not claims of anime-canonical choreography.
            case TWIN_FANG->strike==0?
                new SaoSwordPath(Plane.DIAGONAL,1,.12f,.31f,.53f,.27f):
                new SaoSwordPath(Plane.REVERSE_DIAGONAL,-1,.14f,.34f,.61f,.35f);
            case CROSS_SLASH->strike==0?
                new SaoSwordPath(Plane.DIAGONAL,1,.16f,.38f,.62f,.36f):
                new SaoSwordPath(Plane.REVERSE_DIAGONAL,1,.15f,.39f,.69f,.42f);
            case TEMPEST->switch(strike){
                case 0->new SaoSwordPath(Plane.HORIZONTAL,1,.11f,.30f,.53f,.48f);
                case 1->new SaoSwordPath(Plane.HORIZONTAL,-1,.11f,.30f,.53f,.60f);
                default->new SaoSwordPath(Plane.DIAGONAL,1,.17f,.40f,.70f,.42f);
            };
            case RISING_ARC->switch(strike){
                case 0->new SaoSwordPath(Plane.DIAGONAL,-1,.13f,.34f,.55f,.24f);
                case 1->new SaoSwordPath(Plane.REVERSE_DIAGONAL,1,.13f,.35f,.57f,.30f);
                case 2->new SaoSwordPath(Plane.VERTICAL,-1,.14f,.36f,.59f,.08f);
                default->new SaoSwordPath(Plane.VERTICAL,-1,.17f,.40f,.68f,.13f);
            };
            case STARFALL->switch(strike){
                case 0->new SaoSwordPath(Plane.VERTICAL,1,.15f,.36f,.59f,.10f);
                case 1->new SaoSwordPath(Plane.REVERSE_DIAGONAL,-1,.12f,.33f,.55f,.25f);
                case 2->new SaoSwordPath(Plane.DIAGONAL,1,.14f,.35f,.57f,.31f);
                case 3->new SaoSwordPath(Plane.REVERSE_DIAGONAL,-1,.14f,.36f,.58f,.40f);
                default->new SaoSwordPath(Plane.VERTICAL,1,.22f,.45f,.75f,.12f);
            };
            case ECLIPSE->switch(strike){
                case 0->new SaoSwordPath(Plane.HORIZONTAL,1,.12f,.33f,.55f,.41f);
                case 1->new SaoSwordPath(Plane.HORIZONTAL,-1,.12f,.33f,.55f,.55f);
                case 2->new SaoSwordPath(Plane.DIAGONAL,-1,.14f,.36f,.58f,.32f);
                case 3->new SaoSwordPath(Plane.REVERSE_DIAGONAL,-1,.14f,.36f,.58f,.36f);
                case 4->new SaoSwordPath(Plane.HORIZONTAL,1,.15f,.37f,.61f,.66f);
                default->new SaoSwordPath(Plane.VERTICAL,1,.23f,.46f,.76f,.15f);
            };
        };
    }
    private static float ease(float v){v=Math.max(0,Math.min(1,v));return v*v*(3-2*v);}
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    public Frame sample(float time){
        if(!Float.isFinite(time))throw new IllegalArgumentException("Invalid animation sample");
        time=Math.max(0,Math.min(duration,time));
        float start=1.12f*direction,end=-1.08f*direction,guard=.30f;
        float theta=time<pre?mix(guard,start,ease(time/pre)):
            time<=contact?mix(start,end,ease((time-pre)/(contact-pre))):
            mix(end,guard,ease((time-contact)/(duration-contact)));
        float alpha=switch(plane){case HORIZONTAL->0;case DIAGONAL->(float)Math.PI/4;case REVERSE_DIAGONAL->-(float)Math.PI/4;case VERTICAL->(float)Math.PI/2;};
        float sin=(float)Math.sin(theta),ca=(float)Math.cos(alpha),sa=(float)Math.sin(alpha);
        // Normal perpendicular to the slash plane keeps blade roll coherent.
        return new Frame(sin*ca,sin*sa,-(float)Math.cos(theta),turning*sin, -sa,ca);
    }
    public float recovery(){return duration-.05f;}
}
