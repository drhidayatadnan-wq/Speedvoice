package ie.speedvoice;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.util.*;
import java.time.*;
final class RoadDb implements AutoCloseable {
 private SQLiteDatabase db;
 final String sourceDate,builtDate;
 private static final double CELL=.002;
 RoadDb(Context c) throws Exception {
  // Always install the data bundled with this APK version. Copy off the UI thread.
  File dest=new File(c.getFilesDir(),"roads-v1.db"),tmp=new File(c.getFilesDir(),"roads-v1.tmp");
  String stamp;
  try(InputStream in=c.getAssets().open("roads-build.txt")){ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] b=new byte[128];int n;while((n=in.read(b))!=-1)data.write(b,0,n);stamp=new String(data.toByteArray(),java.nio.charset.StandardCharsets.UTF_8).trim();}
  File marker=new File(c.getFilesDir(),"roads-build.txt");
  String current=marker.isFile()?new String(java.nio.file.Files.readAllBytes(marker.toPath()),java.nio.charset.StandardCharsets.UTF_8):"";
  if(!dest.isFile()||!stamp.equals(current)){
   try(InputStream in=c.getAssets().open("roads.db");OutputStream out=new FileOutputStream(tmp)){
    byte[] buf=new byte[128*1024];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
   }
   if(!tmp.renameTo(dest)){tmp.delete();throw new IOException("Unable to install database");}
   java.nio.file.Files.write(marker.toPath(),stamp.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }
  db=SQLiteDatabase.openDatabase(dest.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
  try{
   if(!"1".equals(meta("schema")))throw new IOException("Unsupported data schema");
   sourceDate=meta("source_timestamp");builtDate=meta("built_utc");
   if(Integer.parseInt(meta("known_segments"))<1000)throw new IOException("Incomplete offline database");
  }catch(Exception e){close();throw e;}
 }
 String meta(String key){try(Cursor cur=db.rawQuery("SELECT v FROM meta WHERE k=?",new String[]{key})){return cur.moveToFirst()?cur.getString(0):"";}}
 boolean fresh(){
  try{Instant t=Instant.parse(sourceDate.isEmpty()?builtDate:sourceDate);Instant now=Instant.now();return !t.isAfter(now.plusSeconds(86400))&&Duration.between(t,now).toDays()<=90;}
  catch(Exception e){return false;}
 }
 RoadMatch.Result match(RoadMatch.Fix fix){
  if(!fresh())return null;
  int row=(int)Math.floor((fix.lat+90)/CELL),col=(int)Math.floor((fix.lon+180)/CELL);
  String[] keys=new String[9];int i=0;
  for(int r=row-1;r<=row+1;r++)for(int c=col-1;c<=col+1;c++)keys[i++]=Long.toString(r*1000000L+c);
  ArrayList<RoadMatch.Segment> segments=new ArrayList<>();
  try(Cursor cur=db.rawQuery("SELECT DISTINCT s.id,s.way,s.lat1,s.lon1,s.lat2,s.lon2,s.f,s.b,s.d FROM cells c JOIN segments s ON s.id=c.seg WHERE c.cell IN (?,?,?,?,?,?,?,?,?)",keys)){
   while(cur.moveToNext()){
    if(segments.size()>=20000)return null;
    segments.add(new RoadMatch.Segment(cur.getLong(1),cur.getInt(2)/1e6,cur.getInt(3)/1e6,cur.getInt(4)/1e6,cur.getInt(5)/1e6,cur.getInt(6),cur.getInt(7),cur.getInt(8)));
   }
  }
  return RoadMatch.match(fix,segments);
 }
 @Override public void close(){if(db!=null){db.close();db=null;}}
}
