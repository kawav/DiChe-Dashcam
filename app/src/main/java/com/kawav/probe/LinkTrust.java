package com.kawav.probe;

import android.content.*;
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
    static void remember(Context c,boolean car,String id,String value){
        store(c,car).edit().putString(id,value).apply();
    }
    static String label(String id){return id.substring(0,6).toUpperCase(Locale.US);}
    private LinkTrust(){}
}
