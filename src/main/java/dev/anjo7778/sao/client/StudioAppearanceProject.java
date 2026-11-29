package dev.anjo7778.sao.client;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.anjo7778.sao.simulation.AvatarAppearance.Relief;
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
record StudioAppearanceProject(byte[] png,boolean slim,Relief relief) {
    private static final long MAX_PROJECT=48L*1024*1024;
    private static final int MAX_PNG=24*1024*1024;
    private static final String PREFIX="data:image/png;base64,";
    private static final Set<String> MODES=Set.of("vanilla","enhanced","ultra","cinematic");
    private static final Set<String> SETTINGS=Set.of("body","layers","relief","connectedLayers","depth");
    static StudioAppearanceProject read(Path path)throws IOException{
        if(!Files.isRegularFile(path)||Files.size(path)>MAX_PROJECT)throw new IOException("Studio project limit is 48 MiB; use PNG import for larger skins");
        // Bound actual bytes too, even if the file changes after the size check.
        byte[] json;
        try(var in=Files.newInputStream(path)){
            json=in.readNBytes((int)MAX_PROJECT+1);
            if(json.length>MAX_PROJECT)throw new IOException("Studio project exceeds 48 MiB");
        }
        String schema=null,mode=null,body=null;
        int version=-1;
        boolean layers=true,relief=true,connected=true,hasSettings=false;
        float depth=.35f;
        byte[] png=null;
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
        return new StudioAppearanceProject(png,"slim".equals(body),style);
    }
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
