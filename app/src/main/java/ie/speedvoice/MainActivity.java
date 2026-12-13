package ie.speedvoice;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.media.AudioAttributes;
import android.widget.*;
import android.graphics.Color;
import android.net.Uri;
import java.util.Locale;
public final class MainActivity extends Activity {
 private final Handler h=new Handler(Looper.getMainLooper());
 private TextView status;private TextToSpeech test;
 private static final String NOTICE="Experimental development build, not a validated driving safety system. Offline OpenStreetMap speed limits may be wrong, missing or outdated, and GPS may match the wrong road. Silence does not establish that you are within the legal limit. Follow posted road signs and your vehicle speedometer. Do not interact while driving. Set up and test only while parked.\n\nSpeedVoice GPS uses precise location and speed locally while the foreground service is running. It does not save or transmit GPS positions, use accessibility, capture screenshots, or request internet access. Speech is passed to the selected Android text-to-speech engine. Stop monitoring or withdraw acknowledgement at any time. Offline data: © OpenStreetMap contributors, ODbL 1.0, https://www.openstreetmap.org/copyright.";
 private final Runnable refresh=new Runnable(){public void run(){
  status.setText((State.running?"Monitoring requested":"Not monitoring")+"\nGPS speed: "+(Float.isNaN(State.speed)?"Unavailable":Math.round(State.speed)+" km/h")+"\nRecorded limit: "+State.describe(State.limit)+"\n"+State.status+"\n"+State.data+"\nAudio: "+State.voiceDiagnostic+(State.muted?" (muted)":""));h.postDelayed(this,800);
 }};
 private android.content.SharedPreferences prefs(){return getSharedPreferences("prefs",MODE_PRIVATE);}
 @Override public void onCreate(Bundle b){super.onCreate(b);
  ScrollView sc=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);int p=(int)(20*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);sc.addView(l);setContentView(sc);
  TextView title=new TextView(this);title.setText("SpeedVoice GPS");title.setTextSize(34);l.addView(title);
  TextView sub=new TextView(this);sub.setText("Experimental v1.2 • Ireland & Northern Ireland\nListen for “Ahead” about 7 seconds before a mapped change on a clear road. The current limit stays active until the change is detected. Not a native Android Auto app. Start while parked, then use Google Maps or Android Auto. Audio routing varies by car.");sub.setTextSize(16);l.addView(sub);
  status=new TextView(this);status.setTextSize(20);status.setPadding(0,p,0,p);l.addView(status);
  button(l,"Start GPS monitoring",()->{if(!prefs().getBoolean("gps_consent",false))consent(()->start());else start();});
  button(l,"Stop monitoring",()->stopService(new Intent(this,GpsService.class)));
  button(l,"Test voice while parked",this::testVoice);
  button(l,"Safety and privacy notice",()->consent(null));
  button(l,"Withdraw acknowledgement and stop",()->{prefs().edit().remove("gps_consent").apply();stopService(new Intent(this,GpsService.class));});
  TextView style=new TextView(this);style.setText("Overspeed warning style");l.addView(style);
  RadioGroup g=new RadioGroup(this);String[] labels={"Voice only","One beep + voice","Two beeps + voice","Two beeps only","Graded beeps + voice"};
  for(int n=0;n<labels.length;n++){RadioButton rb=new RadioButton(this);rb.setId(100+n);rb.setText(labels[n]);g.addView(rb);}g.check(100+prefs().getInt("alert_mode",2));g.setOnCheckedChangeListener((rg,id)->prefs().edit().putInt("alert_mode",id-100).apply());l.addView(g);
  TextView attribution=new TextView(this);attribution.setText("Road data © OpenStreetMap contributors • ODbL 1.0\nPublic Geofabrik extract. Only explicitly mapped, non-conditional limits are used. Missing or ambiguous limits are deliberately shown as unavailable. Tap for licence details.");attribution.setTextSize(15);attribution.setTextColor(Color.rgb(0,95,160));attribution.setPadding(0,p,0,p);attribution.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.openstreetmap.org/copyright")));}catch(Exception ignored){}});l.addView(attribution);
 }
 private void button(LinearLayout l,String text,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setOnClickListener(v->action.run());l.addView(b);}
 private void consent(Runnable then){new AlertDialog.Builder(this).setTitle("Safety and privacy").setMessage(NOTICE).setPositiveButton("I understand",(d,w)->{prefs().edit().putBoolean("gps_consent",true).apply();if(then!=null)then.run();}).setNegativeButton("Decline / stop",(d,w)->{prefs().edit().remove("gps_consent").apply();stopService(new Intent(this,GpsService.class));}).show();}
 private void start(){
  if(!prefs().getBoolean("gps_consent",false))return;
  if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},10);return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs().getBoolean("notification_asked",false)){prefs().edit().putBoolean("notification_asked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);return;}
  try{startForegroundService(new Intent(this,GpsService.class));}catch(Exception e){Toast.makeText(this,"Unable to start. Check GPS permission.",Toast.LENGTH_LONG).show();}
 }
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] r){super.onRequestPermissionsResult(code,p,r);if(code==10&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)start();else if(code==11)start();}
 private void testVoice(){
  if(test!=null){test.shutdown();test=null;}
  test=new TextToSpeech(this,result->h.post(()->{if(isDestroyed()||test==null||result!=TextToSpeech.SUCCESS)return;
   test.setLanguage(Locale.UK);test.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
   test.speak("Test only. Ahead, 50 kilometres per hour.",TextToSpeech.QUEUE_FLUSH,null,"test");
  }));
 }
 @Override protected void onResume(){super.onResume();h.removeCallbacks(refresh);h.post(refresh);}
 @Override protected void onPause(){h.removeCallbacks(refresh);super.onPause();}
 @Override protected void onDestroy(){if(test!=null)test.shutdown();super.onDestroy();}
}