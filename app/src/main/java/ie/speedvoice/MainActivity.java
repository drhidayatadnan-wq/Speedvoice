package ie.speedvoice;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import java.util.ArrayList;
import android.net.Uri;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.View;
import android.widget.*;
import java.util.Locale;
public class MainActivity extends Activity {
 static final String WIDGET_START="ie.speedvoice.WIDGET_START";
 private boolean widgetLaunch=false;
 private TextView status;
 private final Handler h=new Handler(Looper.getMainLooper());
 private TextToSpeech testVoice;
 private int voiceTestGeneration=0;
 private final Runnable refresh=new Runnable(){public void run(){float s=State.freshSpeed();status.setText(State.status+"\nSpeed: "+(Float.isNaN(s)?"Unavailable":Math.round(s)+" km/h")+"\n"+(State.fixedTarget>0?"Fixed target: ":"Limit: ")+(State.fixedTarget>0?State.fixedTarget+" km/h":State.limit<0?"Unavailable":State.limit+" km/h")+"\nReader: "+State.readerDiagnostic+"\nVoice: "+State.voiceDiagnostic);h.postDelayed(this,1000);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);
 widgetLaunch=WIDGET_START.equals(getIntent()==null?null:getIntent().getAction());
 ScrollView sc=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);int p=(int)(24*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);sc.addView(l);setContentView(sc);
 TextView title=new TextView(this);title.setText("SpeedVoice Car v1.0.1");title.setTextSize(32);l.addView(title);
 TextView intro=new TextView(this);intro.setText("Experimental • Ireland / km/h\nScreen reader mode reads native Maps labels or red signs on the stereo, including an optional Android Auto receiver app if screenshots are available. Fixed-speed mode works without Maps on screen, including alongside Android Auto, but does not detect posted limits. If native recognition fails, road-limit alerts stop. GPS and map data may be wrong. Use road signs and your vehicle speedometer. Set up parked. No screenshots saved or transmitted.");l.addView(intro);
 status=new TextView(this);status.setTextSize(20);status.setPadding(0,p,0,p);l.addView(status);
 add(l,"Demo mode — test indoors",v->{stopService(new Intent(this,GpsService.class));startActivity(new Intent(this,DemoActivity.class));});
 add(l,"1. Enable Maps reader (Accessibility)",v->requireConsent(()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
 add(l,"Choose Android Auto receiver for screen recognition",v->requireConsent(()->chooseProjection()));
 add(l,"Clear Android Auto receiver",v->{if(State.running){Toast.makeText(this,"Stop monitoring first",Toast.LENGTH_SHORT).show();return;}getSharedPreferences("prefs",MODE_PRIVATE).edit().remove("projection_package").apply();});
 add(l,"2. Start screen reader monitoring",v->{if(State.running){Toast.makeText(this,"Stop monitoring before changing mode",Toast.LENGTH_SHORT).show();return;}getSharedPreferences("prefs",MODE_PRIVATE).edit().putInt("fixed_target",-1).apply();startMonitor();});
 add(l,"Android Auto companion — fixed GPS speed target",v->chooseTarget());
 TextView carHelp=new TextView(this);carHelp.setText("For projected Android Auto choose a fixed target while parked; road limits can change and this mode does not know them. Audio routing varies by car. For native Maps use the reader mode.");l.addView(carHelp);
 add(l,"3. Open Google Maps",v->{Intent i=getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");if(i!=null)startActivity(i);else Toast.makeText(this,"Google Maps not installed",Toast.LENGTH_SHORT).show();});
 add(l,"Stop monitoring",v->stopService(new Intent(this,GpsService.class)));
 add(l,"Safety and privacy notice",v->showDisclosure(null));
 add(l,"Read existing project privacy notice",v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/drhidayatadnan-wq/Speedvoice/blob/main/PRIVACY.md")));}catch(RuntimeException e){Toast.makeText(this,"No browser available",Toast.LENGTH_LONG).show();}});
 add(l,"Withdraw acknowledgement / stop monitoring",v->{Consent.revoke(this);getSharedPreferences("prefs",MODE_PRIVATE).edit().remove("car_address").apply();getSystemService(android.app.NotificationManager.class).cancel(81);stopService(new Intent(this,GpsService.class));State.running=false;State.limit=-1;State.clearGps();Toast.makeText(this,"Monitoring stopped. Disable accessibility access in Android Settings if no longer needed.",Toast.LENGTH_LONG).show();});
 add(l,"Test voice (no Maps/GPS needed)",v->testVoiceNow());
 add(l,"Test beep (media volume)",v->testBeep());
 TextView audioHelp=new TextView(this);audioHelp.setText("Home screen widget: long-press the home screen, tap Widgets, find SpeedVoice Car, and add it. After initial permissions are set, tap Start to launch monitoring and Google Maps. Stop works directly from the widget.\\n\\nVoice and alerts use Android navigation audio routing; actual car routing is device dependent. A short beep precedes normal speech, and Google Maps voice gets priority. Test with media volume raised while safely parked. If the test speaks but live monitoring stays silent, check Reader and Voice diagnostic lines above.");l.addView(audioHelp);
 TextView t=new TextView(this);t.setText("Warning threshold (not permission to exceed the limit)");l.addView(t);
 RadioGroup g=new RadioGroup(this);for(int n:new int[]{0,3,5}){RadioButton r=new RadioButton(this);r.setId(100+n);r.setText("+"+n+" km/h");g.addView(r);}
 g.check(100+getSharedPreferences("prefs",MODE_PRIVATE).getInt("tolerance",0));g.setOnCheckedChangeListener((group,id)->getSharedPreferences("prefs",MODE_PRIVATE).edit().putInt("tolerance",id-100).apply());l.addView(g);
 final SharedPreferences prefs=getSharedPreferences("prefs",MODE_PRIVATE);
 CheckBox recovery=new CheckBox(this);recovery.setText("Announce return to detected limit");recovery.setChecked(prefs.getBoolean("recovery_voice",true));recovery.setOnCheckedChangeListener((b1,checked)->prefs.edit().putBoolean("recovery_voice",checked).apply());l.addView(recovery);
 add(l,"Choose car Bluetooth device",v->requireConsent(()->chooseCar()));
 add(l,"Disable car connection reminders",v->{prefs.edit().remove("car_address").apply();getSystemService(android.app.NotificationManager.class).cancel(81);Toast.makeText(this,"Car reminders disabled",Toast.LENGTH_SHORT).show();});
 TextView bt=new TextView(this);bt.setText("Car connection reminder: tap the notification while parked to open SpeedVoice and start monitoring. Android restricts unattended GPS starts.");l.addView(bt);
 TextView a=new TextView(this);a.setText("Overspeed alert style");l.addView(a);
 RadioGroup styles=new RadioGroup(this);String[] names={"Voice only","Single beep + voice","Double beep + voice","Double beep only","Graded beeps + voice"};
 for(int i=0;i<names.length;i++){RadioButton option=new RadioButton(this);option.setId(200+i);option.setText(names[i]);styles.addView(option);}
 styles.check(200+prefs.getInt("alert_mode",2));styles.setOnCheckedChangeListener((group,id)->prefs.edit().putInt("alert_mode",id-200).apply());l.addView(styles);
 TextView repeat=new TextView(this);repeat.setText("Repeat warning while overspeeding");l.addView(repeat);
 RadioGroup intervals=new RadioGroup(this);for(int n:new int[]{10,20,30}){RadioButton option=new RadioButton(this);option.setId(300+n);option.setText(n+" seconds");intervals.addView(option);}
 intervals.check(300+prefs.getInt("alert_interval",10));intervals.setOnCheckedChangeListener((group,id)->prefs.edit().putInt("alert_interval",id-300).apply());l.addView(intervals);
 TextView vol=new TextView(this);vol.setText("Alert volume: "+prefs.getInt("alert_volume",100)+"% of system volume");l.addView(vol);
 SeekBar volume=new SeekBar(this);volume.setMax(75);volume.setProgress(prefs.getInt("alert_volume",100)-25);l.addView(volume);
 volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int value,boolean fromUser){int percent=value+25;vol.setText("Alert volume: "+percent+"% of system volume");if(fromUser)prefs.edit().putInt("alert_volume",percent).apply();}});
 if(widgetLaunch)h.post(()->{if(!State.running)getSharedPreferences("prefs",MODE_PRIVATE).edit().putInt("fixed_target",-1).apply();startMonitor();});
 }
 private void testVoiceNow(){
  final int token=++voiceTestGeneration;
  if(testVoice!=null){testVoice.stop();testVoice.shutdown();testVoice=null;}
  State.voiceDiagnostic="Initialising test voice";
  testVoice=new TextToSpeech(this,init->h.post(()->{
   if(token!=voiceTestGeneration||isFinishing()||isDestroyed())return;
   TextToSpeech voice=testVoice;
   if(init!=TextToSpeech.SUCCESS||voice==null){State.voiceDiagnostic="Test voice initialisation failed; check Android TTS engine";return;}
   int language=voice.setLanguage(Locale.UK);
   if(language<TextToSpeech.LANG_AVAILABLE)language=voice.setLanguage(Locale.US);
   if(language<TextToSpeech.LANG_AVAILABLE)language=voice.setLanguage(Locale.ENGLISH);
   if(language<TextToSpeech.LANG_AVAILABLE){State.voiceDiagnostic="English language data missing; check Android TTS settings";return;}
   voice.setAudioAttributes(new AudioAttributes.Builder()
       .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
       .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
   voice.setOnUtteranceProgressListener(new UtteranceProgressListener(){
    @Override public void onStart(String id){h.post(()->{if(token==voiceTestGeneration)State.voiceDiagnostic="Test voice started output";});}
    @Override public void onDone(String id){h.post(()->{if(token==voiceTestGeneration)State.voiceDiagnostic="Test voice completed; did you hear it?";});}
    @Override public void onError(String id){h.post(()->{if(token==voiceTestGeneration)State.voiceDiagnostic="Test voice playback error";});}
    @Override public void onError(String id,int error){h.post(()->{if(token==voiceTestGeneration)State.voiceDiagnostic="Test voice error code "+error;});}
   });
   int result=voice.speak("SpeedVoice audio test. Speed limit fifty kilometres per hour.",TextToSpeech.QUEUE_FLUSH,null,"test-"+token);
   State.voiceDiagnostic=result==TextToSpeech.SUCCESS?"Test voice queued; listen for speech":"Test voice request rejected";
  }));
 }
 private void testBeep(){
  try{
   ToneGenerator tone=new ToneGenerator(AudioManager.STREAM_MUSIC,90);
   tone.startTone(ToneGenerator.TONE_PROP_BEEP,450);
   h.postDelayed(tone::release,700);
   Toast.makeText(this,"Beep sent to media audio output",Toast.LENGTH_SHORT).show();
  }catch(RuntimeException e){Toast.makeText(this,"Unable to play test beep",Toast.LENGTH_LONG).show();}
 }
 private void chooseProjection(){
 if(State.running){Toast.makeText(this,"Stop monitoring first",Toast.LENGTH_SHORT).show();return;}
 Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
 java.util.List<android.content.pm.ResolveInfo> available=getPackageManager().queryIntentActivities(launcher,0);
 java.util.ArrayList<String> packages=new java.util.ArrayList<>(),labels=new java.util.ArrayList<>();
 for(android.content.pm.ResolveInfo ri:available){String name=ri.activityInfo.packageName;if(name.equals(getPackageName())||packages.contains(name))continue;packages.add(name);labels.add(ri.loadLabel(getPackageManager()).toString()+" ("+name+")");}
 new AlertDialog.Builder(this).setTitle("Select ONLY your Android Auto receiver app").setItems(labels.toArray(new String[0]),(d,i)->{
  new AlertDialog.Builder(this).setTitle("Allow local screenshot recognition?").setMessage("Allow OCR of the visible selected receiver while monitoring. This may fail on protected video surfaces. No screenshots saved or uploaded. Select only your Android Auto receiver.").setPositiveButton("Allow",(a,b)->{getSharedPreferences("prefs",MODE_PRIVATE).edit().putString("projection_package",packages.get(i)).apply();Toast.makeText(this,"Receiver selected; start monitoring, then open it while parked",Toast.LENGTH_LONG).show();}).setNegativeButton("Cancel",null).show();
 }).setNegativeButton("Cancel",null).show();
 }
 private void chooseTarget(){
 if(State.running){Toast.makeText(this,"Stop monitoring before changing mode",Toast.LENGTH_SHORT).show();return;}
 final int[] targets={30,50,60,80,100,120};String[] labels=new String[targets.length];for(int i=0;i<targets.length;i++)labels[i]=targets[i]+" km/h fixed target";
 new AlertDialog.Builder(this).setTitle("Fixed target — NOT a detected road limit").setItems(labels,(d,i)->{getSharedPreferences("prefs",MODE_PRIVATE).edit().putInt("fixed_target",targets[i]).apply();startMonitor();}).setNegativeButton("Cancel",null).show();
 }
 private void chooseCar(){
  if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},23);return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},24);return;}
  try{
   BluetoothManager bm=getSystemService(BluetoothManager.class);BluetoothAdapter adapter=bm==null?null:bm.getAdapter();
   if(adapter==null){Toast.makeText(this,"Bluetooth unavailable",Toast.LENGTH_LONG).show();return;}
   ArrayList<BluetoothDevice> devices=new ArrayList<>(adapter.getBondedDevices());
   if(devices.isEmpty()){Toast.makeText(this,"Pair your car in Android Bluetooth settings first",Toast.LENGTH_LONG).show();return;}
   String[] names=new String[devices.size()];for(int i=0;i<names.length;i++){BluetoothDevice d=devices.get(i);names[i]=(d.getName()==null?"Paired device":d.getName())+" • "+d.getAddress();}
   new AlertDialog.Builder(this).setTitle("Choose your car").setItems(names,(dialog,which)->{getSharedPreferences("prefs",MODE_PRIVATE).edit().putString("car_address",devices.get(which).getAddress()).apply();Toast.makeText(this,"Car connection reminders enabled",Toast.LENGTH_SHORT).show();}).setNegativeButton("Cancel",null).show();
  }catch(RuntimeException e){Toast.makeText(this,"Cannot access paired devices",Toast.LENGTH_LONG).show();}
 }
 private void requireConsent(Runnable action){if(Consent.accepted(this)){action.run();return;}showDisclosure(action);}
 private void showDisclosure(Runnable action){
  new AlertDialog.Builder(this).setTitle("Experimental — safety and privacy")
   .setMessage(Consent.DISCLOSURE)
   .setPositiveButton("I understand and agree",(d,w)->{Consent.accept(this);if(action!=null)action.run();})
   .setNegativeButton("Decline / withdraw",(d,w)->{Consent.revoke(this);stopService(new Intent(this,GpsService.class));State.running=false;State.limit=-1;State.clearGps();})
   .setCancelable(true).show();
 }
 private void add(LinearLayout l,String label,View.OnClickListener listener){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(listener);l.addView(b);}
 private void startMonitor(){if(!Consent.accepted(this)){requireConsent(()->startMonitor());return;}if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},10);return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);return;}launch();}
 private void launch(){
  if(!Consent.accepted(this))return;
  try{
   startForegroundService(new Intent(this,GpsService.class));
   SpeedWidget.refresh(this);
   if(widgetLaunch){
    widgetLaunch=false;
    Intent maps=getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
    if(maps!=null){startActivity(maps);finish();}
    else Toast.makeText(this,"Monitoring requested. Install or open Google Maps for speed-limit detection.",Toast.LENGTH_LONG).show();
   }
  }catch(Exception e){State.status="Unable to start monitoring: "+e.getClass().getSimpleName();SpeedWidget.refresh(this);Toast.makeText(this,"Unable to start monitoring; see app status",Toast.LENGTH_LONG).show();}
 }
 @Override public void onRequestPermissionsResult(int code,String[] perms,int[] result){super.onRequestPermissionsResult(code,perms,result);if(code==10&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)startMonitor();else if(code==11)launch();else if((code==23||code==24)&&result.length>0&&result[0]==PackageManager.PERMISSION_GRANTED)chooseCar();}
 @Override protected void onResume(){super.onResume();h.removeCallbacks(refresh);h.post(refresh);}
 @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);widgetLaunch=WIDGET_START.equals(intent.getAction());if(widgetLaunch){if(!State.running)getSharedPreferences("prefs",MODE_PRIVATE).edit().putInt("fixed_target",-1).apply();startMonitor();}}
 @Override protected void onPause(){h.removeCallbacks(refresh);super.onPause();}
 @Override protected void onDestroy(){voiceTestGeneration++;if(testVoice!=null)testVoice.shutdown();super.onDestroy();}
}