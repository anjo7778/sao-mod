package dev.anjo7778.sao.client;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.anjo7778.sao.simulation.AvatarAppearance.Relief;
import dev.anjo7778.sao.simulation.AvatarAppearance.Hair;
import dev.anjo7778.sao.simulation.StudioStyle;
import dev.anjo7778.sao.simulation.StudioMaterial;
import dev.anjo7778.sao.simulation.StudioStyle.*;
import java.util.HashMap;
import java.util.Map;
import dev.anjo7778.sao.simulation.SkinPngRules;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

/** Local HD Skin Studio v2 project import, including Studio 3.0.
 * Only supported fields are read; no URLs, arbitrary files, models, or code
 * are loaded. Explicitly NOT a converter for browser shaders or geometry.
 * The existing PNG-only path retains its separate 8K/272 MiB bounds. */
record StudioAppearanceProject(byte[] png,boolean slim,Relief relief,StudioStyle studio,Hair hair,StudioMaps.Asset maps) {
    private static final long MAX_PROJECT=48L*1024*1024;
    private static final int MAX_PNG=24*1024*1024;
    private static final String PREFIX="data:image/png;base64,";
    private static final Set<String> MODES=Set.of("vanilla","enhanced","ultra","cinematic");
    private static final Set<String> SETTINGS=Set.of("body","layers","relief","connectedLayers","depth","bodyContour",
        "chestProjection","chestWidth","chestHeight","waistContour","hipWidth","shoulderWidth","limbTaper",
        "faceOn","blink","eyeMode","eyeLayer","gradeOn","contrast","saturation","warmth",
        "hairStyle","hairAuto","hairColor","hairLength","hairVolume","wind","outfitColor","trimColor","collar","belt","cuffs","boots","cape","armorFit","hairPhysics","pbr","normalStrength","detail","rough","metal","artworkFirst");
    static StudioAppearanceProject read(Path path)throws IOException{
        if(!Files.isRegularFile(path)||Files.size(path)>MAX_PROJECT)throw new IOException("Studio project limit is 48 MiB; use PNG import for larger skins");
        // Bound actual bytes too, even if the file changes after the size check.
        try(var in=Files.newInputStream(path)){return read(in,(int)MAX_PROJECT);}
    }
    static StudioAppearanceProject read(InputStream in,int limit)throws IOException{
        if(limit<1||limit>MAX_PROJECT)throw new IOException("Invalid project limit");
        byte[] json=in.readNBytes(limit+1);
        if(json.length>limit)throw new IOException("Studio project exceeds import budget");
        String schema=null,mode=null,body=null;
        int version=-1;
        boolean layers=true,relief=true,connected=true,hasSettings=false;
        float depth=.35f;
        byte[] png=null,normal=null,material=null,eyeHalf=null,eyeClosed=null;
        Map<String,String> extra=new HashMap<>();
        Box[] boxes=new Box[2];Sample[] tones=new Sample[2];
        try(var reader=new JsonReader(new InputStreamReader(new ByteArrayInputStream(json),StandardCharsets.UTF_8))){
            reader.setLenient(false);
            Set<String> keys=new HashSet<>();
            reader.beginObject();
            while(reader.hasNext()){
                String key=reader.nextName();
                if(!keys.add(key))throw new IOException("Duplicate project field");
                if(keys.size()>128)throw new IOException("Too many project fields");
                switch(key){
                    case "schema"->schema=string(reader,32);
                    case "version"->{if(reader.peek()!=JsonToken.NUMBER)throw new IOException("Invalid Studio version");version=reader.nextInt();}
                    case "mode"->mode=string(reader,32);
                    case "sourcePNG"->{
                        String data=string(reader,PREFIX.length()+((MAX_PNG+2)/3)*4);
                        if(!data.startsWith(PREFIX))throw new IOException("Studio source must be embedded PNG data");
                        png=Base64.getDecoder().decode(data.substring(PREFIX.length()));
                        SkinPngRules.validateLength(png.length,MAX_PNG);
                        SkinPngRules.dimension(png);
                    }
                    case "eyeHalfPNG"->eyeHalf=eyePatch(reader);
                    case "eyeClosedPNG"->eyeClosed=eyePatch(reader);
                    case "normalPNG"->normal=map(reader);
                    case "materialMapPNG"->material=map(reader);
                    case "eyeCalibration"->{
                        if(reader.peek()==JsonToken.NULL){reader.nextNull();break;}
                        reader.beginObject();Set<String> calibration=new HashSet<>();
                        while(reader.hasNext()){
                            String key2=reader.nextName();
                            if(!calibration.add(key2)||calibration.size()>16)throw new IOException("Invalid eye calibration");
                            if(key2.equals("boxes")){reader.beginArray();for(int i=0;i<2;i++){
                                if(!reader.hasNext())throw new IOException("Missing eye box");float[] v=vector(reader,4);
                                if(v!=null)boxes[i]=new Box(v[0],v[1],v[2],v[3]);
                            }reader.endArray();}
                            else if(key2.equals("tones")){reader.beginArray();for(int i=0;i<2;i++){
                                if(!reader.hasNext())throw new IOException("Missing cheek sample");float[] v=vector(reader,2);
                                if(v!=null)tones[i]=new Sample(v[0],v[1]);
                            }reader.endArray();}
                            else skip(reader,0);
                        }reader.endObject();
                    }
                    case "settings"->{
                        hasSettings=true;
                        reader.beginObject();Set<String> settings=new HashSet<>();
                        while(reader.hasNext()){
                            String name=reader.nextName();
                            if(!settings.add(name)||settings.size()>256)throw new IOException("Invalid Studio settings");
                            if(!SETTINGS.contains(name)){skip(reader,0);continue;}
                            switch(name){
                                case "body"->body=string(reader,16);
                                case "layers"->layers=reader.nextBoolean();
                                case "relief"->relief=reader.nextBoolean();
                                case "connectedLayers"->connected=reader.nextBoolean();
                                case "depth"->{
                                    if(reader.peek()!=JsonToken.STRING&&reader.peek()!=JsonToken.NUMBER)throw new IOException("Invalid relief depth");
                                    depth=Float.parseFloat(reader.nextString());
                                    if(!Float.isFinite(depth)||depth<0||depth>1)throw new IOException("Invalid relief depth");
                                }
                                default->{
                                    if(reader.peek()==JsonToken.BOOLEAN)extra.put(name,String.valueOf(reader.nextBoolean()));
                                    else if(reader.peek()==JsonToken.NUMBER||reader.peek()==JsonToken.STRING){
                                        String v=reader.nextString();if(v.length()>64)throw new IOException("Oversized setting");extra.put(name,v);
                                    }else throw new IOException("Invalid Studio setting "+name);
                                }
                            }
                        }
                        reader.endObject();
                    }
                    default->skip(reader,0);
                }
            }
            reader.endObject();
            if(reader.peek()!=JsonToken.END_DOCUMENT)throw new IOException("Trailing project data");
        }catch(IllegalArgumentException|IllegalStateException ex){throw new IOException("Malformed Studio project",ex);}
        if(!"hd-skin-studio".equals(schema)||version!=2||png==null||!hasSettings||mode==null||!MODES.contains(mode)
            ||(!"slim".equals(body)&&!"classic".equals(body)))throw new IOException("Expected a valid HD Skin Studio v2 appearance export");
        Relief style=!layers||!relief||"vanilla".equals(mode)?Relief.OFF:
            "cinematic".equals(mode)&&connected?Relief.CONNECTED:
            depth<=.30f?Relief.SUBTLE:depth>=.67f?Relief.DEEP:Relief.NORMAL;
        try{
            boolean enhanced=!"vanilla".equals(mode);
            boolean artwork=enhanced&&flag(extra,"artworkFirst",false);
            if(artwork&&style!=Relief.OFF)style=Relief.ARTWORK;
            Shape shape=new Shape(enhanced&&("cinematic".equals(mode)||flag(extra,"bodyContour",false)),
                num(extra,"chestProjection",.85f),num(extra,"chestWidth",1),num(extra,"chestHeight",7.8f),
                num(extra,"waistContour",.06f),num(extra,"hipWidth",1.08f),num(extra,"shoulderWidth",1.02f),num(extra,"limbTaper",.12f));
            EyeLayer layer=EyeLayer.valueOf(extra.getOrDefault("eyeLayer","base").toUpperCase(java.util.Locale.ROOT));
            Eyes eyes=new Eyes(enhanced&&flag(extra,"faceOn",false)&&flag(extra,"blink",true)&&!"legacy".equals(extra.get("eyeMode")),
                layer,boxes[0],boxes[1],tones[0],tones[1]);
            Grade grade=new Grade(enhanced&&flag(extra,"gradeOn",false),num(extra,"contrast",1),num(extra,"saturation",1),num(extra,"warmth",0));
            int flags=0;String[] names={"collar","belt","cuffs","boots","cape"};
            for(int i=0;i<names.length;i++)if(flag(extra,names[i],false))flags|=1<<i;
            Motion motion=new Motion(enhanced,num(extra,"hairLength",1),num(extra,"hairVolume",1),num(extra,"wind",.25f),
                flag(extra,"hairAuto",true)?-1:color(extra,"hairColor"),color(extra,"outfitColor"),color(extra,"trimColor"),enhanced?flags:0,flag(extra,"hairPhysics",true),flag(extra,"hairAuto",true));
            Hair hair=switch(extra.getOrDefault("hairStyle","none")){case "short"->Hair.BOB;case "long"->Hair.LONG;case "pony"->Hair.PONYTAIL;default->Hair.SKIN;};
            var surface=new StudioMaterial.Settings(enhanced&&flag(extra,"pbr",false),num(extra,"normalStrength",.65f),num(extra,"detail",.35f),num(extra,"rough",0),num(extra,"metal",.75f));
            if(artwork){motion=motion.artwork();hair=Hair.SKIN;}
            return new StudioAppearanceProject(png,"slim".equals(body),style,new StudioStyle(shape,eyes,grade,motion,flag(extra,"armorFit",false),surface),hair,new StudioMaps.Asset(normal,material,new StudioFaceOverrides.Asset(eyeHalf,eyeClosed)));
        }catch(IllegalArgumentException e){throw new IOException("Invalid appearance settings",e);}
    }
    private static byte[] eyePatch(JsonReader r)throws IOException{
        if(r.peek()==JsonToken.NULL){r.nextNull();return null;}
        String data=string(r,PREFIX.length()+((StudioFaceOverrides.MAX_BYTES+2)/3)*4);
        if(!data.startsWith(PREFIX))throw new IOException("Eye patch must be embedded PNG");
        byte[] bytes=Base64.getDecoder().decode(data.substring(PREFIX.length()));StudioFaceOverrides.validate(bytes);return bytes;
    }
    private static byte[] map(JsonReader r)throws IOException{
        if(r.peek()==JsonToken.NULL){r.nextNull();return null;}
        String data=string(r,PREFIX.length()+((StudioMaps.MAX_BYTES+2)/3)*4);
        if(!data.startsWith(PREFIX))throw new IOException("Surface map must be embedded PNG data");
        byte[] bytes=Base64.getDecoder().decode(data.substring(PREFIX.length()));StudioMaps.validate(bytes);return bytes;
    }
    private static float[] vector(JsonReader r,int n)throws IOException{
        if(r.peek()==JsonToken.NULL){r.nextNull();return null;}
        r.beginArray();float[] out=new float[n];
        for(int i=0;i<n;i++){if(!r.hasNext()||r.peek()!=JsonToken.NUMBER)throw new IOException("Invalid eye calibration");out[i]=(float)r.nextDouble();}
        r.endArray();return out;
    }
    private static float num(Map<String,String> m,String key,float fallback){return m.containsKey(key)?Float.parseFloat(m.get(key)):fallback;}
    private static boolean flag(Map<String,String> m,String key,boolean fallback){
        String s=m.get(key);if(s==null)return fallback;if(!s.equals("true")&&!s.equals("false"))throw new IllegalArgumentException("Invalid flag "+key);return Boolean.parseBoolean(s);
    }
    private static int color(Map<String,String> m,String key){String s=m.get(key);if(s==null)return -1;if(!s.matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Invalid color");return Integer.parseInt(s.substring(1),16);}
    private static String string(JsonReader r,int max)throws IOException{
        if(r.peek()!=JsonToken.STRING)throw new IOException("Expected Studio string");
        String s=r.nextString();
        if(s.length()>max)throw new IOException("Studio field exceeds limit");
        return s;
    }
    // Bound nesting on ignored fields, including material maps and eye masks.
    private static void skip(JsonReader r,int level)throws IOException{
        if(level>12)throw new IOException("Studio data nesting exceeds limit");
        switch(r.peek()){
            case BEGIN_ARRAY->{r.beginArray();while(r.hasNext())skip(r,level+1);r.endArray();}
            case BEGIN_OBJECT->{r.beginObject();while(r.hasNext()){r.nextName();skip(r,level+1);}r.endObject();}
            default->r.skipValue();
        }
    }
}
