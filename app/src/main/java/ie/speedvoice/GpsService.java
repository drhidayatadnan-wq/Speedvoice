package ie.speedvoice;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import java.util.concurrent.*;
public final class GpsService extends Service implements LocationListener {
 private static final int ID=1;
 private final Handler h=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile RoadDb roads;
 private volatile boolean closed=false;
 private boolean busy=false,ready=false,dbFresh=false;
 private LocationManager lm;
 private final HeadingTracker heading=new HeadingTracker();
 private TextToSpeech tts;
 private SpeechGate gate;
 private final RoadMatch.Preview preview=new RoadMatch.Preview();
 private int candidate=0,count=0,announced=0;
 private long fixAt=0,matchAt=0,firstMatch=0,lastWarning=-100000,aboveSince=-1;
 private long sequence=0;
 private static final String CHANNEL="gps_monitor";
 private final Runnable watchdog=new Runnable(){public void run(){if(closed||!State.running)return;
  long now=SystemClock.elapsedRealtime();
  if(now-fixAt>3500){heading.clear();State.speed=Float.NaN;invalidate("GPS unavailable");}
  else if(State.limit!=0&&now-matchAt>3500)invalidate("Road limit expired — waiting for fresh match");
  notifyStatus();h.postDelayed(this,1000);
 }};
 @Override public IBinder onBind(Intent i){return null;}
 private boolean accepted(){return getSharedPreferences("prefs",MODE_PRIVATE).getBoolean("gps_consent",false);}
 private PendingIntent action(String s,int n){return PendingIntent.getService(this,n,new Intent(this,GpsService.class).setAction(s),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
 private Notification notification(){
  String detail="GPS: "+(Float.isNaN(State.speed)?"unavailable":Math.round(State.speed)+" km/h")+" | Recorded limit: "+State.describe(State.limit);
  PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_stat_speedvoice).setContentTitle("SpeedVoice GPS — "+(State.muted?"muted":"experimental")).setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail+"\n"+State.status+"\nCheck road signs and speedometer.")).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
  .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,State.muted?"Unmute":"Mute",action("MUTE",2)).build())
  .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Stop",action("STOP",1)).build()).build();
 }
 private void notifyStatus(){try{getSystemService(NotificationManager.class).notify(ID,notification());}catch(RuntimeException ignored){}}
 @Override public int onStartCommand(Intent intent,int flags,int id){
  String cmd=intent==null?null:intent.getAction();
  if("STOP".equals(cmd)){stopSelf();return START_NOT_STICKY;}
  if("MUTE".equals(cmd)){if(State.running){State.muted=!State.muted;if(gate!=null)gate.cancel();notifyStatus();}else stopSelf();return START_NOT_STICKY;}
  if(State.running)return START_NOT_STICKY;
  if(!accepted()||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
  try{
   NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"GPS monitoring",NotificationManager.IMPORTANCE_LOW));
   State.status="Starting offline road database";State.running=true;State.muted=false;State.limit=0;State.speed=Float.NaN;
   startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
   tts=new TextToSpeech(this,result->h.post(()->{if(closed||result!=TextToSpeech.SUCCESS||tts==null)return;
    int lang=tts.setLanguage(Locale.UK);if(lang<TextToSpeech.LANG_AVAILABLE)lang=tts.setLanguage(Locale.ENGLISH);
    if(lang<TextToSpeech.LANG_AVAILABLE){State.voiceDiagnostic="English voice data unavailable";return;}
    gate=new SpeechGate(this,tts,h);State.voiceDiagnostic="Voice ready";
   }));
   worker.execute(()->{
    try{RoadDb r=new RoadDb(this);if(closed){r.close();return;}roads=r;boolean fresh=r.fresh();String date=r.sourceDate.isEmpty()?r.builtDate:r.sourceDate;
     h.post(()->{if(closed)return;ready=true;dbFresh=fresh;State.data="Offline OSM extract: "+date+(fresh?"":" — expired or date invalid");if(!fresh)State.status="Road data expired or invalid — alerts disabled";});
    }catch(Exception e){h.post(()->{if(!closed){State.data="Offline database could not be opened";State.status="No road data — alerts disabled";}});}
   });
   lm=getSystemService(LocationManager.class);
   lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0,this,Looper.getMainLooper());
   h.removeCallbacks(watchdog);h.postDelayed(watchdog,1000);
  }catch(Exception e){State.status="GPS start failed";stopSelf();}
  return START_NOT_STICKY;
 }
 private void invalidate(String why){
  preview.clear();
  if(State.limit!=0&&gate!=null)gate.cancel();
  State.limit=0;candidate=0;count=0;firstMatch=0;aboveSince=-1;lastWarning=-100000;announced=0;
  if(ready&&!dbFresh)State.status="Road data expired or invalid — alerts disabled";else if(ready)State.status=why;
 }
 @Override public void onLocationChanged(Location l){
  if(closed||!State.running||!accepted())return;
  long now=SystemClock.elapsedRealtime(),at=l.getElapsedRealtimeNanos()/1000000,age=now-at;
  if(l.isFromMockProvider()||age<0||age>2500||!l.hasSpeed()||!l.hasAccuracy()||l.getAccuracy()>25||!l.hasSpeedAccuracy()||l.getSpeedAccuracyMetersPerSecond()>2){sequence++;heading.clear();State.speed=Float.NaN;invalidate("GPS unreliable");return;}
  if(at<=fixAt)return;
  fixAt=at;State.speed=l.getSpeed()*3.6f;
  if(!ready||!dbFresh||roads==null){invalidate("Waiting for offline data");return;}
  if(State.speed<8||l.getAccuracy()>12){heading.clear();sequence++;invalidate(State.speed<8?"Direction unavailable while stationary or below 8 km/h":"GPS position accuracy over 12 m");return;}
  double bearing=heading.update(l.getLatitude(),l.getLongitude(),l.getAccuracy(),at,l.hasBearing(),l.getBearing(),l.hasBearingAccuracy(),l.getBearingAccuracyDegrees());
  if(!Double.isFinite(bearing)){sequence++;invalidate("Waiting for reliable direction of travel");return;}
  if(busy){sequence++;invalidate("Road matcher busy — retrying");return;}
  final long token=++sequence;
  final RoadMatch.Fix fix=new RoadMatch.Fix(l.getLatitude(),l.getLongitude(),bearing,l.getAccuracy());
  busy=true;
  worker.execute(()->{
   RoadMatch.Outcome result=null;boolean fresh=false;
   try{RoadDb r=roads;if(r!=null){fresh=r.fresh();if(fresh)result=r.match(fix);}}catch(Exception ignored){}
   final RoadMatch.Outcome value=result;final boolean liveData=fresh;
   h.post(()->{busy=false;if(closed||!State.running||token!=sequence)return;dbFresh=liveData;
    long clock=SystemClock.elapsedRealtime();
    if(clock-at>2500){invalidate("Road lookup took too long");return;}
    if(!liveData){invalidate("Offline road data expired or invalid");return;}
    if(value==null){invalidate("Offline road lookup failed");return;}
    if(value.result==null){invalidate(value.reason);return;}
    matchAt=at;handle(value.result.limit,clock);
    if(State.limit==0 || gate==null || State.muted){preview.clear();return;}
    RoadMatch.Ahead ahead=value.result.ahead;
    if(preview.update(ahead,l.getSpeed(),at)&&clock-at<1200){
     int current=State.limit;
     String id=ahead.key;
     preview.mark();
     gate.offer("Ahead, "+spoken(ahead.limit)+".",0,
       ()->valid(current)&&preview.live(id,SystemClock.elapsedRealtime()));
    }
   });
  });
 }
 private boolean valid(int limit){long now=SystemClock.elapsedRealtime();return !closed&&State.running&&!State.muted&&accepted()&&dbFresh&&State.limit==limit&&now-matchAt<=3500&&now-fixAt<=3500;}
 private String spoken(int value){return value>0?value+" kilometres per hour":(-value)+" miles per hour";}
 private void handle(int value,long now){
  if(candidate!=value){candidate=value;count=1;firstMatch=now;State.limit=0;aboveSince=-1;lastWarning=-100000;if(gate!=null)gate.cancel();State.status="Confirming recorded limit";return;}
  count++;
  if(count<3||now-firstMatch<1800){State.status="Confirming recorded limit";return;}
  State.limit=value;State.status="Recorded OSM limit — verify road signs";
  if(gate==null||State.muted)return;
  if(announced!=value){announced=value;gate.offer("Recorded speed limit "+spoken(value)+".",1,()->valid(value));}
  float excess=State.speed-State.kmh(value);
  if(excess>0){if(aboveSince<0)aboveSince=now;if(now-aboveSince>=3000&&now-lastWarning>=15000){lastWarning=now;gate.offerDynamic(()->"Warning. Above the recorded limit of "+spoken(value)+". Check your speedometer and road signs.",2,()->valid(value)&&State.speed>State.kmh(value),()->Math.max(0,(int)(State.speed-State.kmh(value))));}}
  else{aboveSince=-1;lastWarning=-100000;}
 }
 @Override public void onProviderDisabled(String provider){sequence++;State.speed=Float.NaN;invalidate("GPS provider disabled");}
 @Override public void onDestroy(){
  closed=true;sequence++;h.removeCallbacks(watchdog);
  if(lm!=null)try{lm.removeUpdates(this);}catch(RuntimeException ignored){}
  if(gate!=null)gate.close();if(tts!=null){tts.stop();tts.shutdown();}
  worker.execute(()->{RoadDb r=roads;if(r!=null)r.close();});worker.shutdown();
  State.running=false;State.muted=false;State.limit=0;State.speed=Float.NaN;State.status="Stopped";stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
 }
}
