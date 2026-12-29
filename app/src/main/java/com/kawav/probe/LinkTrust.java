package com.kawav.probe;

import android.content.*;
import android.os.Build;
import android.provider.Settings;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** A saved phone secret travels only inside TLS pinned to the approved car.
 * The car stores only its verifier. Discovery and diagnostics never receive either. */
final class LinkTrust {
    static String random(){return UUID.randomUUID().toString().replace("-","");}
    static String hash(String value){
        try{return Movies.hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static String code(String pin,String session,String id,String secret){
        String h=hash("DiChe/1/"+pin+"/"+session+"/"+id+"/"+secret);
        return String.format(Locale.US,"%06d",Long.parseLong(h.substring(0,10),16)%1000000);
    }
    static SharedPreferences store(Context c,boolean car){
        return c.getSharedPreferences(car?"allowed_phones":"trusted_cars",0);
    }
    static boolean enabled(Context c,String name){return c.getSharedPreferences("role",0).getBoolean(name,true);}
    static String known(Context c,String pin){return store(c,false).getString(pin,"");}
    static String deviceName(Context c){
        String name="";
        try{name=clean(Settings.Global.getString(c.getContentResolver(),"device_name"));}
        catch(SecurityException ignored){}
        return name.isEmpty()?clean(Build.MODEL):name;
    }
    static String clean(String name){
        if(name==null)return "";
        String s=name.replaceAll("[\\p{C}\\p{Z}\\s]+"," ").trim();
        return s.codePointCount(0,s.length())>32?s.substring(0,s.offsetByCodePoints(0,32)):s;
    }
    // Keep presentation data out of the credential maps, including on upgrades.
    static SharedPreferences details(Context c,boolean car){
        return c.getSharedPreferences(car?"phone_details":"car_details",0);
    }
    static final class Saved {
        final String id,device,suffix,ip;
        final long time;
        Saved(SharedPreferences p,String id){
            this.id=id;
            device=p.getString(id+".name","");
            suffix=p.getString(id+".suffix",label(id));
            ip=p.getString(id+".ip","");
            time=p.getLong(id+".time",0);
        }
        String title(String fallback){return (device.isEmpty()?fallback:device)+" · "+suffix;}
    }
    static synchronized List<Saved> list(Context c,boolean car){
        SharedPreferences p=details(c,car);
        List<Saved> result=new ArrayList<>();
        for(String id:store(c,car).getAll().keySet())if(id.matches("[0-9a-f]{64}"))result.add(new Saved(p,id));
        Collections.sort(result,(a,b)->a.time!=b.time?Long.compare(b.time,a.time):a.id.compareTo(b.id));
        return result;
    }
    static volatile int revision;
    static synchronized void remember(Context c,boolean car,String id,String value,String device,String ip){
        SharedPreferences p=details(c,car);
        SharedPreferences.Editor edit=p.edit().putLong(id+".time",System.currentTimeMillis()).putString(id+".ip",ip);
        if(!p.contains(id+".suffix"))edit.putString(id+".suffix",label(random()));
        String name=clean(device);
        if(!name.isEmpty())edit.putString(id+".name",name);
        edit.apply();
        store(c,car).edit().putString(id,value).apply();
        if(!car)c.getSharedPreferences("lan",0).edit().remove("peer").apply();
        revision++;
    }
    static synchronized void namePhone(Context c,String id,String name){
        if(!store(c,true).contains(id))return;
        String clean=clean(name);
        if(clean.isEmpty()||clean.equals(details(c,true).getString(id+".name","")))return;
        details(c,true).edit().putString(id+".name",clean).apply();
        revision++;
    }
    static synchronized void forget(Context c,boolean car,String id){
        store(c,car).edit().remove(id).apply();
        details(c,car).edit().remove(id+".name").remove(id+".suffix").remove(id+".ip").remove(id+".time").apply();
        if(!car)c.getSharedPreferences("lan",0).edit().remove("peer").apply();
        revision++;
    }
    static String label(String id){return id.substring(0,6).toUpperCase(Locale.US);}
    private LinkTrust(){}
}
