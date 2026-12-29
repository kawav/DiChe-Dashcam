package com.kawav.probe;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;
import com.kawav.probe.Movies.Entry;

/** The app's publication ledger is independent of the recorder index. */
final class ExportStore extends SQLiteOpenHelper {
    private static ExportStore instance;
    private final Context ctx;
    static synchronized ExportStore get(Context c){
        if(instance==null)instance=new ExportStore(c.getApplicationContext());
        return instance;
    }
    private ExportStore(Context c){super(c,"exports.db",null,1);ctx=c;}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE exports(id TEXT PRIMARY KEY,name TEXT,uri TEXT UNIQUE,bytes INTEGER,sha TEXT,created INTEGER,keep INTEGER DEFAULT 0,web INTEGER DEFAULT 0,phone INTEGER DEFAULT 0)");
        try {
            JSONArray old=new JSONArray(ctx.getSharedPreferences("movies",0).getString("list","[]"));
            for(int i=0;i<old.length();i++){
                JSONObject o=old.optJSONObject(i);
                if(o==null)continue;
                Entry e=new Entry(o.optString("id"),o.optString("name"),Uri.parse(o.optString("uri")),o.optLong("bytes"),o.optString("sha"));
                e.created=0;
                try{e.created=new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).parse(e.name.substring(4,19)).getTime();}
                catch(Exception ignored){}
                db.insertWithOnConflict("exports",null,values(e),SQLiteDatabase.CONFLICT_IGNORE);
            }
            Events.record(ctx,"迁移成品 count="+old.length());
        }catch(JSONException e){Events.failure(ctx,"迁移成品",e);}
    }
    @Override public void onUpgrade(SQLiteDatabase db,int old,int next){throw new IllegalStateException();}
    private ContentValues values(Entry e){
        ContentValues v=new ContentValues();
        v.put("id",e.id);v.put("name",e.name);v.put("uri",e.uri.toString());
        v.put("bytes",e.bytes);v.put("sha",e.sha);v.put("created",e.created);
        return v;
    }
    void add(Entry e){getWritableDatabase().insertOrThrow("exports",null,values(e));}
    void flag(Entry e,String key,boolean value){
        ContentValues v=new ContentValues();v.put(key,value?1:0);
        getWritableDatabase().update("exports",v,"id=? AND sha=?",new String[]{e.id,e.sha});
    }
    List<Entry> list(){
        List<Entry> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM exports ORDER BY created DESC,rowid DESC",null)){
            while(c.moveToNext()){
                Entry e=new Entry(c.getString(0),c.getString(1),Uri.parse(c.getString(2)),c.getLong(3),c.getString(4));
                e.created=c.getLong(5);e.keep=c.getInt(6)!=0;e.web=c.getInt(7)!=0;e.phone=c.getInt(8)!=0;
                out.add(e);
            }
        }
        return out;
    }
    // Recover exports beyond the v0.9 preference limit only with matching MediaStore ownership.
    void reconcile(){
        if(Build.VERSION.SDK_INT<29)return;
        String[] fields={"_id","_display_name","_size","date_added","owner_package_name","relative_path"};
        try(Cursor c=ctx.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,fields,
                "relative_path IN (?,?) AND is_pending=0",new String[]{"Movies/BYD_split/",Movies.DIR+"/"},null)){
            if(c==null)return;
            Set<Long> existing=new HashSet<>();
            List<Entry> entries=list();
            for(Entry e:entries)if("media".equals(e.uri.getAuthority()))existing.add(ContentUris.parseId(e.uri));
            while(c.moveToNext()){
                long id=c.getLong(0);
                if(existing.contains(id)||!ctx.getPackageName().equals(c.getString(4))||c.getLong(2)<=0)continue;
                String name=c.getString(1);
                if(name==null||!name.matches("(BYD|DiChe)_\\d{8}_\\d{6}_(Main|TL|TR|BL|BR|Mobile|Original)_[a-f0-9]{6}\\.mp4"))continue;
                Entry e=new Entry(UUID.randomUUID().toString(),name,ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,id),c.getLong(2),"");
                e.created=c.getLong(3)*1000;
                getWritableDatabase().insertWithOnConflict("exports",null,values(e),SQLiteDatabase.CONFLICT_IGNORE);
            }
            // Drop stale rows only after an explicit not-found result, never on access errors.
            for(Entry e:entries)if("media".equals(e.uri.getAuthority())){
                try(Cursor row=ctx.getContentResolver().query(e.uri,new String[]{"_id"},null,null,null)){
                    if(row!=null&&!row.moveToFirst())forget(e);
                }
            }
        }catch(Exception err){Events.failure(ctx,"核对成品",err);}
    }
    void forget(Entry e){getWritableDatabase().delete("exports","id=? AND uri=?",new String[]{e.id,e.uri.toString()});}
    private boolean owned(Entry e)throws Exception{
        if(Build.VERSION.SDK_INT<29){
            if(!"file".equals(e.uri.getScheme())||e.sha.isEmpty())return false;
            File f=new File(e.uri.getPath()),root=ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            return root!=null&&f.equals(f.getCanonicalFile())&&f.length()==e.bytes&&e.name.equals(f.getName())&&
                (f.getParentFile().equals(new File(root,"BYD_split"))||f.getParentFile().equals(new File(root,"DiChe_split")));
        }
        if(!e.uri.toString().matches("content://media/(external|external_primary)/video/media/\\d+"))return false;
        try(Cursor c=ctx.getContentResolver().query(e.uri,new String[]{"owner_package_name","relative_path","_display_name","_size","is_pending"},null,null,null)){
            return c!=null&&c.moveToFirst()&&ctx.getPackageName().equals(c.getString(0))
                &&("Movies/BYD_split/".equals(c.getString(1))||(Movies.DIR+"/").equals(c.getString(1)))
                &&e.name.equals(c.getString(2))&&e.bytes==c.getLong(3)&&c.getInt(4)==0;
        }
    }
    boolean remove(Entry e){
        try{
            if(e.keep||!owned(e))return false;
            if(!e.sha.isEmpty()){
                MessageDigest hash=MessageDigest.getInstance("SHA-256");
                try(InputStream in=e.open(ctx)){
                    byte[] buf=new byte[65536];
                    for(int n;(n=in.read(buf))!=-1;){
                        if(Thread.currentThread().isInterrupted())return false;
                        hash.update(buf,0,n);
                    }
                }
                if(!e.sha.equals(Movies.hex(hash.digest())))return false;
            }
            try(Cursor row=getReadableDatabase().rawQuery("SELECT 1 FROM exports WHERE id=? AND uri=? AND sha=? AND keep=0",new String[]{e.id,e.uri.toString(),e.sha})){
                if(!row.moveToFirst()||!owned(e))return false;
            }
            if("file".equals(e.uri.getScheme())?!new File(e.uri.getPath()).delete():ctx.getContentResolver().delete(e.uri,null,null)!=1)return false;
            forget(e);Events.record(ctx,"清理成品 id="+e.id+" bytes="+e.bytes);return true;
        }catch(Exception ex){Events.failure(ctx,"清理失败 id="+e.id,ex);return false;}
    }
}
