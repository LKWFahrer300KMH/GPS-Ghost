package de.ortspunkt.app;

import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.SystemClock;
import java.util.Locale;

final class SessionStore extends SQLiteOpenHelper {
    static final long GAP_MS = 8500;
    static final class State {
        String id = "", phase = "idle", reason = "", label = "";
        String revision="";
        boolean terrain, arrived; double ground;
        long since, last, wall;
        int gaps, speedKmh; double altitude;
        double meters, lat, lon;
        String tourKey="";
        long seed,leg;
        int visited;
        boolean repeat,play;
        boolean driving, flight, guard;
        boolean open() { return !id.isEmpty() && !phase.equals("idle"); }
        boolean late() {
            long age = SystemClock.elapsedRealtime() - last;
            return phase.equals("live") && (last == 0 || age < 0 || age > GAP_MS);
        }
        String duration() {
            long secs = Math.max(0, last - since) / 1000;
            return String.format(Locale.ROOT, "%02d:%02d:%02d", secs / 3600, secs / 60 % 60, secs % 60);
        }
    }

    SessionStore(Context context) {
        super(context, "session.db", null, 6);
        setWriteAheadLoggingEnabled(true);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        createLiveTables(db); createTargets(db); createLatch(db); createBookmarks(db);
        db.execSQL("CREATE TABLE current (slot INTEGER PRIMARY KEY, id TEXT, phase TEXT, reason TEXT, label TEXT, since_ms INTEGER, last_ms INTEGER, wall INTEGER, gaps INTEGER, meters REAL, lat REAL, lon REAL, driving INTEGER, guard INTEGER, altitude REAL DEFAULT 0, speed INTEGER DEFAULT 0, tourkey TEXT DEFAULT '', seed INTEGER DEFAULT 0, leg INTEGER DEFAULT 0, visited INTEGER DEFAULT 0, repeat_route INTEGER DEFAULT 0, play INTEGER DEFAULT 0,revision TEXT DEFAULT '',terrain INTEGER DEFAULT 0,ground REAL DEFAULT 0,arrived INTEGER DEFAULT 0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        createLiveTables(db); createTargets(db); createLatch(db); createBookmarks(db);
        if(from<6)for(String field:new String[]{"revision TEXT DEFAULT ''","terrain INTEGER DEFAULT 0","ground REAL DEFAULT 0","arrived INTEGER DEFAULT 0"})db.execSQL("ALTER TABLE current ADD COLUMN "+field);
        if(from<4){for(String field:new String[]{"tourkey TEXT DEFAULT ''","seed INTEGER DEFAULT 0","leg INTEGER DEFAULT 0","visited INTEGER DEFAULT 0","repeat_route INTEGER DEFAULT 0","play INTEGER DEFAULT 0"})
            db.execSQL("ALTER TABLE current ADD COLUMN "+field);}
 if(from==1){db.execSQL("ALTER TABLE current ADD COLUMN altitude REAL DEFAULT 0"); db.execSQL("ALTER TABLE current ADD COLUMN speed INTEGER DEFAULT 0");} }
    private void createTargets(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS target(slot INTEGER PRIMARY KEY, session TEXT, name TEXT, lat REAL, lon REAL)");
    }
    private void createLiveTables(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS motion(slot INTEGER PRIMARY KEY,session TEXT,revision TEXT,command TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS options(slot INTEGER PRIMARY KEY,guard INTEGER,awake INTEGER,drive INTEGER,air INTEGER,cruise INTEGER,base INTEGER,terrain INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS loop_choice(slot INTEGER PRIMARY KEY,session TEXT,revision TEXT,enabled INTEGER)");
    }
    void publishOptions(SharedPreferences prefs){
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO options VALUES(1,?,?,?,?,?,?,?)",new Object[]{
            prefs.getBoolean("guard",false)?1:0,prefs.getBoolean("awake",true)?1:0,prefs.getInt("speed",35),
            prefs.getInt("airSpeed",850),prefs.getInt("altitude",10000),prefs.getInt("baseAltitude",0),prefs.getBoolean("terrain",false)?1:0});
    }
    void changeGuard(String id,boolean enabled){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            db.execSQL("UPDATE current SET guard=? WHERE slot=1 AND id=?",new Object[]{enabled?1:0,id});
            if(!enabled)db.delete("latch","id=?",new String[]{id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    Cursor options(){return getReadableDatabase().rawQuery("SELECT guard,awake,drive,air,cruise,base,terrain FROM options WHERE slot=1",null);}
    void setLoop(String id,String revision,boolean enabled){
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO loop_choice VALUES(1,?,?,?)",new Object[]{id,revision,enabled?1:0});
    }
    boolean loop(String id,String revision,boolean fallback){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT enabled FROM loop_choice WHERE session=? AND revision=?",new String[]{id,revision})){
            return c.moveToFirst()?c.getInt(0)!=0:fallback;
        }
    }
    String queueMotion(String id,Intent command){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            State s=read();
            if(!s.open() || !s.id.equals(id))return "";
            String revision=java.util.UUID.randomUUID().toString();
            command.putExtra("revision",revision);
            db.execSQL("INSERT OR REPLACE INTO motion VALUES(1,?,?,?)",new Object[]{id,revision,command.toUri(Intent.URI_INTENT_SCHEME)});
            db.delete("target","session=?",new String[]{id});
            db.setTransactionSuccessful();return revision;
        }finally{db.endTransaction();}
    }
    Intent motion(String id,String except){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT command FROM motion WHERE session=? AND revision<>?",new String[]{id,except})){
            return c.moveToFirst()?Intent.parseUri(c.getString(0),Intent.URI_INTENT_SCHEME):null;
        }catch(java.net.URISyntaxException e){throw new IllegalStateException(e);}
    }
    Place target(String id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT name,lat,lon FROM target WHERE slot=1 AND session=?",new String[]{id})){
            return c.moveToFirst()?new Place(c.getString(0),c.getDouble(1),c.getDouble(2)):null;
        }
    }
    // Serialize the last watchdog check with the confirmed fix. A late alarm wins.
    boolean saveConfirmed(State s){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(s.guard && latch(s.id)!=null)return false;
            save(s);db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    private void createBookmarks(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS bookmarks(tourkey TEXT PRIMARY KEY,seed INTEGER,leg INTEGER,meters REAL,visited INTEGER)");
    }
    State bookmark(String key){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT seed,leg,meters,visited FROM bookmarks WHERE tourkey=?",new String[]{key})){
            if(!c.moveToFirst())return null;
            State s=new State();s.seed=c.getLong(0);s.leg=c.getLong(1);s.meters=c.getDouble(2);s.visited=c.getInt(3);return s;
        }
    }
    private void createLatch(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS latch(slot INTEGER PRIMARY KEY,id TEXT,reason TEXT)");}
    String latch(String id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT reason FROM latch WHERE slot=1 AND id=?",new String[]{id})){
            return c.moveToFirst()?c.getString(0):null;
        }
    }
    State read() {
        State s = new State();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,phase,reason,label,since_ms,last_ms,wall,gaps,meters,lat,lon,driving,guard,altitude,speed,tourkey,seed,leg,visited,repeat_route,play,revision,terrain,ground,arrived FROM current WHERE slot=1", null)) {
            if (c.moveToFirst()) {
                s.id=c.getString(0); s.phase=c.getString(1); s.reason=c.getString(2); s.label=c.getString(3);
                s.since=c.getLong(4); s.last=c.getLong(5); s.wall=c.getLong(6); s.gaps=c.getInt(7);
                s.meters=c.getDouble(8); s.lat=c.getDouble(9); s.lon=c.getDouble(10);
                s.driving=c.getInt(11)!=0; s.flight=c.getInt(11)==2; s.guard=c.getInt(12)!=0; s.altitude=c.getDouble(13); s.speedKmh=c.getInt(14);
                s.tourKey=c.getString(15);s.seed=c.getLong(16);s.leg=c.getLong(17);s.visited=c.getInt(18);s.repeat=c.getInt(19)!=0;s.play=c.getInt(20)!=0;
                s.revision=c.getString(21);s.terrain=c.getInt(22)!=0;s.ground=c.getDouble(23);s.arrived=c.getInt(24)!=0;
            }
        }
        if(s.guard && s.open() && !s.phase.equals("held")){
            String reason=latch(s.id);
            if(reason!=null){s.phase="held";s.reason=reason;s.gaps++;}
        }
        return s;
    }
    // Only the simulation process writes. The UI can read the last committed fix after a crash.
    void save(State s) {
        ContentValues v=new ContentValues();
        v.put("revision",s.revision);v.put("terrain",s.terrain);v.put("ground",s.ground);v.put("arrived",s.arrived);
        v.put("altitude",s.altitude); v.put("speed",s.speedKmh); v.put("slot",1); v.put("id",s.id); v.put("phase",s.phase); v.put("reason",s.reason); v.put("label",s.label);
        v.put("since_ms",s.since); v.put("last_ms",s.last); v.put("wall",s.wall); v.put("gaps",s.gaps);
        v.put("meters",s.meters); v.put("lat",s.lat); v.put("lon",s.lon); v.put("driving",s.flight?2:s.driving?1:0); v.put("guard",s.guard);
        v.put("tourkey",s.tourKey);v.put("seed",s.seed);v.put("leg",s.leg);v.put("visited",s.visited);v.put("repeat_route",s.repeat);v.put("play",s.play);
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            db.replaceOrThrow("current",null,v);
            if(s.phase.equals("held") || !s.guard || !s.open())db.delete("latch","id=?",new String[]{s.id});
            if(!s.open()){for(String table:new String[]{"target","motion","loop_choice"})db.delete(table,"session=?",new String[]{s.id});}
            if(!s.tourKey.isEmpty() && s.phase.equals("live")){
                ContentValues b=new ContentValues();b.put("tourkey",s.tourKey);b.put("seed",s.seed);b.put("leg",s.leg);
                b.put("meters",s.meters);b.put("visited",s.visited);db.replaceOrThrow("bookmarks",null,b);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
}
