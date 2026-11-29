package dev.anjo7778.sao.simulation;

import java.util.Objects;
import java.util.Properties;

/** Bounded, local appearance data. No hitbox, attribute or animation changes.
 * Browser lighting, normal maps and material shaders are NOT executable assets. */
public record StudioStyle(Shape shape,Eyes eyes,Grade grade,Motion motion,boolean armorFit,StudioMaterial.Settings surface) {
    public static final Shape DEFAULT_SHAPE=new Shape(false,.85f,1,7.8f,.06f,1.08f,1.02f,.12f);
    public static final Eyes DEFAULT_EYES=new Eyes(false,EyeLayer.BASE,null,null,null,null);
    public static final Grade DEFAULT_GRADE=new Grade(false,1,1,0);
    public static final Motion DEFAULT_MOTION=new Motion(false,1,1,.25f,-1,-1,-1,0);
    public static final StudioStyle DEFAULT=new StudioStyle(DEFAULT_SHAPE,DEFAULT_EYES,DEFAULT_GRADE,DEFAULT_MOTION);
    public StudioStyle(Shape shape,Eyes eyes,Grade grade,Motion motion){this(shape,eyes,grade,motion,false);}
    public StudioStyle(Shape shape,Eyes eyes,Grade grade,Motion motion,boolean armorFit){this(shape,eyes,grade,motion,armorFit,StudioMaterial.Settings.DEFAULT);}
    public StudioStyle{Objects.requireNonNull(shape);Objects.requireNonNull(eyes);Objects.requireNonNull(grade);Objects.requireNonNull(motion);Objects.requireNonNull(surface);}
    public StudioStyle withShape(Shape v){return new StudioStyle(v,eyes,grade,motion,armorFit,surface);}
    public StudioStyle withEyes(Eyes v){return new StudioStyle(shape,v,grade,motion,armorFit,surface);}
    public StudioStyle withGrade(Grade v){return new StudioStyle(shape,eyes,v,motion,armorFit,surface);}
    public StudioStyle withMotion(Motion v){return new StudioStyle(shape,eyes,grade,v,armorFit,surface);}
    public StudioStyle withArmorFit(boolean v){return new StudioStyle(shape,eyes,grade,motion,v,surface);}
    public StudioStyle withSurface(StudioMaterial.Settings v){return new StudioStyle(shape,eyes,grade,motion,armorFit,v);}
    public enum EyeLayer {BASE,OUTER,BOTH}
    public record Shape(boolean enabled,float chest,float width,float height,float waist,float hips,float shoulders,float taper){
        public Shape{bound(chest,0,1.8f);bound(width,.75f,1.25f);bound(height,6.75f,8.75f);bound(waist,0,.18f);bound(hips,.85f,1.35f);bound(shoulders,.85f,1.35f);bound(taper,0,.35f);}
        public Shape toggle(){return new Shape(!enabled,chest,width,height,waist,hips,shoulders,taper);}
        public Shape chestBy(float n){return new Shape(true,clamp(chest+n,0,1.8f),width,height,waist,hips,shoulders,taper);}
        public Shape waistBy(float n){return new Shape(true,chest,width,height,clamp(waist+n,0,.18f),hips,shoulders,taper);}
    }
    public record Box(float x,float y,float w,float h){
        public Box{bound(x,0,1);bound(y,0,1);bound(w,.015f,.75f);bound(h,.015f,.6f);if(x+w>1.00001f||y+h>1.00001f)throw new IllegalArgumentException("Eye outside face");}
        public float cx(){return x+w/2;} public float cy(){return y+h/2;}
    }
    public record Sample(float x,float y){public Sample{bound(x,0,1);bound(y,0,1);}}
    public record Eyes(boolean enabled,EyeLayer layer,Box left,Box right,Sample leftTone,Sample rightTone){
        public Eyes{
            Objects.requireNonNull(layer);
            if(left!=null&&right!=null&&left.x()<right.x()+right.w()&&right.x()<left.x()+left.w()&&left.y()<right.y()+right.h()&&right.y()<left.y()+left.h())
                throw new IllegalArgumentException("Overlapping eye calibration");
        }
        public boolean calibrated(){return left!=null&&right!=null;}
        public Eyes toggle(){return new Eyes(!enabled,layer,left,right,leftTone,rightTone);}
        public Eyes withoutCalibration(){return new Eyes(enabled,EyeLayer.BASE,null,null,null,null);}
    }
    public record Grade(boolean enabled,float contrast,float saturation,float warmth){
        public Grade{bound(contrast,.7f,1.5f);bound(saturation,.5f,1.6f);bound(warmth,-.3f,.3f);}
        public Grade toggle(){return new Grade(!enabled,contrast,saturation,warmth);}
    }
    public static final int COLLAR=1,BELT=2,CUFFS=4,BOOTS=8,CAPE=16;
    /** Color is 0xRRGGBB or -1 for the existing wardrobe palette. */
    public record Motion(boolean enabled,float length,float volume,float sway,int hairColor,int clothColor,int trimColor,int accessories,boolean hairPhysics,boolean sampleHair){
        public Motion(boolean enabled,float length,float volume,float sway,int hairColor,int clothColor,int trimColor,int accessories){this(enabled,length,volume,sway,hairColor,clothColor,trimColor,accessories,true,false);}
        public Motion{bound(length,.55f,1.5f);bound(volume,.6f,1.4f);bound(sway,0,1);color(hairColor);color(clothColor);color(trimColor);if((accessories&~31)!=0)throw new IllegalArgumentException("Invalid accessories");}
        public Motion toggle(){return new Motion(!enabled,length,volume,sway,hairColor,clothColor,trimColor,accessories,hairPhysics,sampleHair);}
        public Motion artwork(){return new Motion(enabled,length,volume,sway,-1,-1,-1,0,hairPhysics,false);}
        public Motion withPaletteHair(){return new Motion(enabled,length,volume,sway,-1,clothColor,trimColor,accessories,hairPhysics,false);}
        public boolean has(int flag){return (accessories&flag)!=0;}
    }
    private static void color(int c){if(c< -1||c>0xffffff)throw new IllegalArgumentException("Invalid color");}
    private static void bound(float x,float lo,float hi){if(!Float.isFinite(x)||x<lo||x>hi)throw new IllegalArgumentException("Appearance parameter outside bounds");}
    private static float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
    private static String csv(Object... v){return java.util.Arrays.stream(v).map(String::valueOf).collect(java.util.stream.Collectors.joining(","));}
    private static String[] fields(String s,int n){String[] a=s.split(",",-1);if(a.length!=n)throw new IllegalArgumentException("Invalid studio field");return a;}
    private static float f(String[] a,int i){return Float.parseFloat(a[i]);}
    private static boolean b(String s){if(!s.equals("true")&&!s.equals("false"))throw new IllegalArgumentException("Invalid flag");return Boolean.parseBoolean(s);}
    private static String box(Box b){return b==null?"":csv(b.x,b.y,b.w,b.h);}
    private static Box box(String b){if(b.isEmpty())return null;var a=fields(b,4);return new Box(f(a,0),f(a,1),f(a,2),f(a,3));}
    private static String point(Sample p){return p==null?"":csv(p.x,p.y);}
    private static Sample point(String p){if(p.isEmpty())return null;var a=fields(p,2);return new Sample(f(a,0),f(a,1));}
    public void write(Properties p){
        if(equals(DEFAULT))return;
        p.setProperty("studioVersion","1");
        p.setProperty("studioArmorFit",String.valueOf(armorFit));
        p.setProperty("studioSurface",csv(surface.enabled(),surface.strength(),surface.detail(),surface.roughBias(),surface.metal()));
        p.setProperty("studioShape",csv(shape.enabled,shape.chest,shape.width,shape.height,shape.waist,shape.hips,shape.shoulders,shape.taper));
        p.setProperty("studioEyes",csv(eyes.enabled,eyes.layer));p.setProperty("studioLeft",box(eyes.left));p.setProperty("studioRight",box(eyes.right));
        p.setProperty("studioLeftTone",point(eyes.leftTone));p.setProperty("studioRightTone",point(eyes.rightTone));
        p.setProperty("studioGrade",csv(grade.enabled,grade.contrast,grade.saturation,grade.warmth));
        p.setProperty("studioMotion",csv(motion.enabled,motion.length,motion.volume,motion.sway,motion.hairColor,motion.clothColor,motion.trimColor,motion.accessories));
        p.setProperty("studioHairPhysics",String.valueOf(motion.hairPhysics));p.setProperty("studioSampleHair",String.valueOf(motion.sampleHair));
    }
    public static StudioStyle read(Properties p){
        if(p.getProperty("studioVersion")==null)return DEFAULT;
        if(!"1".equals(p.getProperty("studioVersion")))throw new IllegalArgumentException("Unknown studio profile");
        var s=fields(p.getProperty("studioShape",""),8);var e=fields(p.getProperty("studioEyes",""),2);
        var g=fields(p.getProperty("studioGrade",""),4);var m=fields(p.getProperty("studioMotion",""),8);
        var sf=fields(p.getProperty("studioSurface","false,0.65,0.35,0,0.75"),5);
        return new StudioStyle(new Shape(b(s[0]),f(s,1),f(s,2),f(s,3),f(s,4),f(s,5),f(s,6),f(s,7)),
            new Eyes(b(e[0]),EyeLayer.valueOf(e[1]),box(p.getProperty("studioLeft","")),box(p.getProperty("studioRight","")),point(p.getProperty("studioLeftTone","")),point(p.getProperty("studioRightTone",""))),
            new Grade(b(g[0]),f(g,1),f(g,2),f(g,3)),new Motion(b(m[0]),f(m,1),f(m,2),f(m,3),Integer.parseInt(m[4]),Integer.parseInt(m[5]),Integer.parseInt(m[6]),Integer.parseInt(m[7]),b(p.getProperty("studioHairPhysics","true")),b(p.getProperty("studioSampleHair","false"))),b(p.getProperty("studioArmorFit","false")),new StudioMaterial.Settings(b(sf[0]),f(sf,1),f(sf,2),f(sf,3),f(sf,4)));
    }
}
