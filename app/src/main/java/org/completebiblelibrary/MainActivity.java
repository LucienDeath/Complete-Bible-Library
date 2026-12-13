package org.completebiblelibrary;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.app.AlertDialog;
import android.webkit.WebChromeClient;
import android.webkit.JsPromptResult;
import android.widget.EditText;
import android.widget.Toast;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.ContentValues;
import android.content.Context;
import android.util.Base64;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private LocalServer server;
    @Override public void onCreate(Bundle b) { super.onCreate(b); getWindow().setStatusBarColor(0xff263238); getWindow().setNavigationBarColor(0xff263238); WebView w=new WebView(this); w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true); w.setWebViewClient(new WebViewClient()); setContentView(w); try { File db=new File(getFilesDir(),"library.sqlite"); int appVersion=getPackageManager().getPackageInfo(getPackageName(),0).versionCode; android.content.SharedPreferences ver=getSharedPreferences("database_version",MODE_PRIVATE); int previous=ver.getInt("app_version",0); if(!db.exists()) copyAsset("library.sqlite",db); else if(appVersion>previous) upgradeBundledLibrary(db); ver.edit().putInt("app_version",appVersion).apply(); server=new LocalServer(this,db); server.start(NanoHTTPD.SOCKET_READ_TIMEOUT,false); w.loadUrl("http://127.0.0.1:8765/?reader=3"); } catch(Exception e) { Toast.makeText(this,"Library startup failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); } }
    /** Installs the newly bundled library on app upgrade while retaining user-created records.
     * Release builds must keep stable book_id/verse_id values for existing passages. */
    private void upgradeBundledLibrary(File live) throws Exception {
        File staged=new File(getFilesDir(),"library.update.sqlite"); if(staged.exists())staged.delete(); copyAsset("library.sqlite",staged);
        SQLiteDatabase next=SQLiteDatabase.openDatabase(staged.getPath(),null,SQLiteDatabase.OPEN_READWRITE);
        try {
            next.execSQL("CREATE TABLE IF NOT EXISTS study_notes(note_id INTEGER PRIMARY KEY,verse_id INTEGER NOT NULL UNIQUE,note TEXT NOT NULL,created_at TEXT DEFAULT CURRENT_TIMESTAMP,updated_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(verse_id) REFERENCES verses(verse_id))");
            next.execSQL("CREATE TABLE IF NOT EXISTS verse_highlights(highlight_id INTEGER PRIMARY KEY,verse_id INTEGER NOT NULL UNIQUE,color TEXT NOT NULL DEFAULT 'gold',created_at TEXT DEFAULT CURRENT_TIMESTAMP,updated_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(verse_id) REFERENCES verses(verse_id))");
            next.execSQL("CREATE TABLE IF NOT EXISTS reading_plan_progress(plan_id TEXT NOT NULL,day_number INTEGER NOT NULL,completed_at TEXT DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY(plan_id,day_number))");
            next.execSQL("ATTACH DATABASE ? AS previous",new Object[]{live.getPath()});
            String[] tables={"bookmarks","reading_history","study_notes","verse_highlights","reading_plan_progress"};
            for(String table:tables){
                boolean exists=false;
                try(android.database.Cursor found=next.rawQuery("SELECT 1 FROM previous.sqlite_master WHERE type='table' AND name=?",new String[]{table})){exists=found.moveToFirst();}
                if(exists) next.execSQL("INSERT OR REPLACE INTO main."+table+" SELECT * FROM previous."+table);
            }
            next.execSQL("DETACH DATABASE previous");
            try(android.database.Cursor integrity=next.rawQuery("PRAGMA integrity_check",null)){
                if(!integrity.moveToFirst() || !"ok".equalsIgnoreCase(integrity.getString(0)))throw new IOException("Updated library failed SQLite integrity validation.");
            }
            try(android.database.Cursor foreignKeys=next.rawQuery("PRAGMA foreign_key_check",null)){
                if(foreignKeys.moveToFirst())throw new IOException("Updated library contains a foreign-key validation error.");
            }
        } finally { next.close(); }
        File backup=new File(getFilesDir(),"library.previous.sqlite"); if(backup.exists())backup.delete();
        if(!live.renameTo(backup)){staged.delete();throw new IOException("Could not preserve the previous library database; update cancelled.");}
        if(!staged.renameTo(live)){backup.renameTo(live);throw new IOException("Could not activate the updated library database; previous library restored.");}
        // Keep one previous database as a recovery copy until a later successful release.
    }
    private void copyAsset(String name, File out) throws IOException { try(InputStream in=getAssets().open(name); FileOutputStream os=new FileOutputStream(out)){ byte[] buf=new byte[1024*1024]; int n; while((n=in.read(buf))>0) os.write(buf,0,n); os.getFD().sync(); } }
    @Override public void onDestroy(){ if(server!=null) server.stop(); super.onDestroy(); }

    static class LocalServer extends NanoHTTPD {
        final Context ctx; final File dbFile; SQLiteDatabase db;
        LocalServer(Context c,File f)throws IOException{super("127.0.0.1",8765);ctx=c;dbFile=f;db=SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.OPEN_READWRITE); db.execSQL("CREATE TABLE IF NOT EXISTS study_notes(note_id INTEGER PRIMARY KEY,verse_id INTEGER NOT NULL UNIQUE,note TEXT NOT NULL,created_at TEXT DEFAULT CURRENT_TIMESTAMP,updated_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(verse_id) REFERENCES verses(verse_id))"); db.execSQL("CREATE TABLE IF NOT EXISTS verse_highlights(highlight_id INTEGER PRIMARY KEY,verse_id INTEGER NOT NULL UNIQUE,color TEXT NOT NULL DEFAULT 'gold',created_at TEXT DEFAULT CURRENT_TIMESTAMP,updated_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(verse_id) REFERENCES verses(verse_id))"); db.execSQL("CREATE TABLE IF NOT EXISTS reading_plan_progress(plan_id TEXT NOT NULL,day_number INTEGER NOT NULL,completed_at TEXT DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY(plan_id,day_number))"); }
        JSONObject obj(Cursor c)throws Exception{JSONObject o=new JSONObject();for(int i=0;i<c.getColumnCount();i++){int t=c.getType(i);Object v=t==Cursor.FIELD_TYPE_NULL?JSONObject.NULL:t==Cursor.FIELD_TYPE_INTEGER?c.getLong(i):t==Cursor.FIELD_TYPE_FLOAT?c.getDouble(i):c.getString(i);o.put(c.getColumnName(i),v);}return o;}
        JSONArray rows(String sql,String...args)throws Exception{JSONArray a=new JSONArray();try(Cursor c=db.rawQuery(sql,args)){while(c.moveToNext())a.put(obj(c));}return a;}
        JSONObject one(String sql,String...args)throws Exception{JSONArray a=rows(sql,args);return a.length()>0?a.getJSONObject(0):null;}
        Response json(JSONObject j){return newFixedLengthResponse(Response.Status.OK,"application/json; charset=utf-8",j.toString());}
        String p(IHTTPSession s,String k,String d){String v=s.getParms().get(k);return v==null?d:v;}
        @Override public Response serve(IHTTPSession s){try{String uri=s.getUri(); if(uri.equals("/")||uri.equals("/index.html"))return asset("index.html","text/html; charset=utf-8"); if(uri.equals("/app.js"))return asset("app.js","application/javascript");if(uri.equals("/style.css"))return asset("style.css","text/css");if(uri.equals("/manifest.webmanifest"))return asset("manifest.webmanifest","application/manifest+json");if(uri.equals("/sw.js"))return asset("sw.js","application/javascript");if(uri.equals("/icon.svg"))return asset("icon.svg","image/svg+xml");
            if(s.getMethod()==Method.GET)return get(uri,s); if(s.getMethod()==Method.POST){Map<String,String> files=new HashMap<>();s.parseBody(files);JSONObject d=new JSONObject(files.getOrDefault("postData","{}"));if(uri.equals("/api/update/check")||uri.equals("/api/update/install"))return update(uri,d);return post(uri,d);}return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED,"text/plain","Method not allowed");
        }catch(Exception e){try{return json(new JSONObject().put("error",e.getMessage()));}catch(Exception x){return newFixedLengthResponse("error");}}}
        Response asset(String n,String mime){try(InputStream in=ctx.getAssets().open(n)){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] z=new byte[16384];int k;while((k=in.read(z))>0)b.write(z,0,k);return newFixedLengthResponse(Response.Status.OK,mime,new ByteArrayInputStream(b.toByteArray()),b.size());}catch(Exception e){return newFixedLengthResponse(Response.Status.NOT_FOUND,"text/plain","Missing asset");}}
        Response get(String u,IHTTPSession s)throws Exception{String tr=p(s,"translation","kjv1769");
            if(u.equals("/api/catalog")){JSONArray groups=new JSONArray();try(Cursor gs=db.rawQuery("SELECT collection_id,name,description FROM collections ORDER BY CASE collection_id WHEN 'hebrew_bible' THEN 1 WHEN 'kjv_apocrypha' THEN 2 WHEN 'new_testament' THEN 3 WHEN 'septuagint_additions' THEN 4 ELSE 5 END",null)){while(gs.moveToNext()){String id=gs.getString(0);JSONObject g=new JSONObject().put("id",id).put("name",gs.getString(1));JSONArray books=new JSONArray();try(Cursor bs=db.rawQuery("SELECT b.book_id,b.title,b.sort_order,(SELECT COUNT(DISTINCT chapter) FROM verses v WHERE v.book_id=b.book_id AND v.translation_id='kjv1769') chapters FROM books b WHERE b.collection_id=? ORDER BY b.sort_order,b.title",new String[]{id})){while(bs.moveToNext()){JSONObject book=obj(bs);JSONArray editions=rows("SELECT translation_id,MAX(chapter) chapters FROM verses WHERE book_id=? GROUP BY translation_id",bs.getString(0));JSONObject map=new JSONObject();for(int i=0;i<editions.length();i++){JSONObject e=editions.getJSONObject(i);map.put(e.getString("translation_id"),e.getInt("chapters"));}book.put("chapters_by_translation",map);books.put(book);}}g.put("books",books);groups.put(g);}}return json(new JSONObject().put("groups",groups).put("translations",rows("SELECT t.translation_id,t.name,t.abbreviation,t.is_default,(SELECT COUNT(*) FROM verses v WHERE v.translation_id=t.translation_id) verse_count FROM translations t ORDER BY t.is_default DESC,t.name")));}
            if(u.equals("/api/chapter")){String book=p(s,"book","OT01"),ch=p(s,"chapter","1");JSONObject b=one("SELECT book_id,title,collection_id FROM books WHERE book_id=?",book);if(b==null)return json(new JSONObject().put("error","Book not found"));JSONArray v=rows("SELECT verse,verse_end,COALESCE(verse_label,CAST(verse AS TEXT)) verse_display,text,verse_id FROM verses WHERE book_id=? AND translation_id=? AND chapter=? ORDER BY verse",book,tr,ch);if(v.length()==0)return json(new JSONObject().put("error","This edition has no text for that chapter."));return json(new JSONObject().put("book",b).put("translation",tr).put("chapter",Integer.parseInt(ch)).put("max_chapter",one("SELECT MAX(chapter) max_chapter FROM verses WHERE book_id=? AND translation_id=?",book,tr).getInt("max_chapter")).put("verses",v));}
            if(u.equals("/api/search")){String q=p(s,"q","").trim();if(q.length()<2)return json(new JSONObject().put("results",new JSONArray()));String safe="\""+q.replace("\"","\"\"")+"\"";return json(new JSONObject().put("results",rows("SELECT s.book_title,s.chapter,s.verse,s.verse_end,s.text,s.book_id,s.verse_id FROM verse_search s WHERE verse_search MATCH ? AND s.translation_id=? ORDER BY bm25(verse_search) LIMIT 60",safe,tr)));}
            if(u.equals("/api/crossrefs")){String id=p(s,"verse_id","0");JSONObject ref=one("SELECT book_id,chapter,verse FROM verses WHERE verse_id=?",id);if(ref==null)return json(new JSONObject().put("references",new JSONArray()).put("available",false).put("message","Passage not found."));JSONObject base=one("SELECT verse_id FROM verses WHERE book_id=? AND translation_id='kjv1769' AND chapter=? AND verse=?",ref.getString("book_id"),ref.getString("chapter"),ref.getString("verse"));if(base==null)return json(new JSONObject().put("references",new JSONArray()).put("available",false).put("message","No KJV cross-reference anchor exists for this verse."));return json(new JSONObject().put("references",rows("SELECT b.title,b.book_id,t.chapter,t.verse,t.text,t.verse_id,cr.reference_type,cr.source,cr.notes FROM cross_references cr JOIN verses t ON t.verse_id=cr.to_verse_id JOIN books b ON b.book_id=t.book_id WHERE cr.from_verse_id=? ORDER BY b.sort_order,t.chapter,t.verse LIMIT 100",base.getString("verse_id"))).put("available",true));}
            if(u.equals("/api/study"))return json(new JSONObject().put("notes",rows("SELECT n.note_id,n.verse_id,n.note,n.updated_at,b.title,b.book_id,v.chapter,v.verse,t.abbreviation,v.translation_id FROM study_notes n JOIN verses v USING(verse_id) JOIN books b USING(book_id) JOIN translations t USING(translation_id) ORDER BY n.updated_at DESC")).put("highlights",rows("SELECT h.highlight_id,h.verse_id,h.color,b.title,b.book_id,v.chapter,v.verse,t.abbreviation,v.translation_id FROM verse_highlights h JOIN verses v USING(verse_id) JOIN books b USING(book_id) JOIN translations t USING(translation_id) ORDER BY h.updated_at DESC")).put("cross_references",new JSONObject().put("available",true).put("message","Verified KJV cross-references are available through each verse's References control.")));
            if(u.equals("/api/bookmarks"))return json(new JSONObject().put("bookmarks",rows("SELECT bm.bookmark_id,b.title,v.chapter,v.verse,v.verse_end,v.text,t.abbreviation,bm.label,bm.note,bm.created_at FROM bookmarks bm JOIN verses v USING(verse_id) JOIN books b USING(book_id) JOIN translations t USING(translation_id) ORDER BY bm.created_at DESC")));
            if(u.equals("/api/history"))return json(new JSONObject().put("history",rows("SELECT h.*,b.title,t.abbreviation FROM reading_history h JOIN books b USING(book_id) JOIN translations t USING(translation_id) ORDER BY last_opened_at DESC LIMIT 30")));
            if(u.equals("/api/plan")){int day=Math.max(1,Math.min(30,Integer.parseInt(p(s,"day","1"))));String title=day<=16?"Mark":"John";int chapter=day<=16?day:day-16;JSONObject b=one("SELECT book_id,title FROM books WHERE title=?",title);JSONObject done=one("SELECT completed_at FROM reading_plan_progress WHERE plan_id='gospels30' AND day_number=?",String.valueOf(day));int count=one("SELECT COUNT(*) n FROM reading_plan_progress WHERE plan_id='gospels30'").getInt("n");return json(new JSONObject().put("plan_id","gospels30").put("plan_name","Gospels in 30 Days").put("day",day).put("total_days",30).put("book_id",b.getString("book_id")).put("book",title).put("chapter",chapter).put("completed",done!=null).put("completed_at",done==null?JSONObject.NULL:done.get("completed_at")).put("completed_count",count));}
            return json(new JSONObject().put("error","Unknown API route"));}
        Response update(String u,JSONObject d)throws Exception{
            android.content.SharedPreferences prefs=ctx.getSharedPreferences("updates",Context.MODE_PRIVATE);
            String manifest=d.optString("manifestUrl",prefs.getString("manifestUrl",""));
            String key=d.optString("publicKey",prefs.getString("publicKey",""));
            if(manifest.trim().isEmpty())return json(new JSONObject().put("error","Set the HTTPS update manifest address first."));
            prefs.edit().putString("manifestUrl",manifest.trim()).putString("publicKey",key.trim()).apply();
            UpdateManager manager=new UpdateManager(ctx);
            JSONObject result=u.endsWith("install")?manager.downloadAndPrompt(manifest.trim(),key.trim()):manager.check(manifest.trim(),key.trim());
            return json(result);
        }
        Response post(String u,JSONObject d)throws Exception{ContentValues v=new ContentValues();if(u.equals("/api/bookmarks")){v.put("verse_id",d.getLong("verse_id"));v.put("label",d.optString("label",null));v.put("note",d.optString("note",null));db.insertOrThrow("bookmarks",null,v);}else if(u.equals("/api/bookmarks/delete")){db.delete("bookmarks","bookmark_id=?",new String[]{d.getString("bookmark_id")});}else if(u.equals("/api/notes")){String note=d.optString("note","").trim();if(note.isEmpty())return json(new JSONObject().put("error","A study note cannot be empty."));db.execSQL("INSERT INTO study_notes(verse_id,note) VALUES(?,?) ON CONFLICT(verse_id) DO UPDATE SET note=excluded.note,updated_at=CURRENT_TIMESTAMP",new Object[]{d.getLong("verse_id"),note});}else if(u.equals("/api/notes/delete")){db.delete("study_notes","note_id=?",new String[]{d.getString("note_id")});}else if(u.equals("/api/highlights")){String id=d.getString("verse_id");if(d.optBoolean("remove"))db.delete("verse_highlights","verse_id=?",new String[]{id});else{String color=d.optString("color","gold");if(!Arrays.asList("gold","green","blue").contains(color))return json(new JSONObject().put("error","Invalid highlight color."));v.put("verse_id",Long.parseLong(id));v.put("color",color);db.insertWithOnConflict("verse_highlights",null,v,SQLiteDatabase.CONFLICT_REPLACE);}}else if(u.equals("/api/plan/progress")){int day=d.getInt("day");if(day<1||day>30)return json(new JSONObject().put("error","Invalid reading plan day."));if(d.optBoolean("completed")){v.put("plan_id","gospels30");v.put("day_number",day);db.insertWithOnConflict("reading_plan_progress",null,v,SQLiteDatabase.CONFLICT_IGNORE);}else db.delete("reading_plan_progress","plan_id='gospels30' AND day_number=?",new String[]{String.valueOf(day)});}else if(u.equals("/api/history")){db.execSQL("INSERT INTO reading_history(translation_id,book_id,chapter,last_verse) VALUES(?,?,?,?) ON CONFLICT(translation_id,book_id,chapter) DO UPDATE SET last_verse=excluded.last_verse,last_opened_at=CURRENT_TIMESTAMP",new Object[]{d.getString("translation"),d.getString("book"),d.getInt("chapter"),d.isNull("last_verse")?null:d.getInt("last_verse")});}else return json(new JSONObject().put("error","Unknown API route"));return json(new JSONObject().put("ok",true));}
    }
}
