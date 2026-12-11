package ie.speedvoice;
import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
final class FixedSpeedAlerts {
 private final Context c;
 private final Handler h;
 private TextToSpeech tts;
 private SpeechGate gate;
 private boolean closed;
 private long overSince=-1,lastWarning=-100000;
 FixedSpeedAlerts(Context context,Handler handler){
  c=context;h=handler;
  State.readerDiagnostic="Fixed target: no road-limit detection";
  tts=new TextToSpeech(c,result->h.post(()->{
   if(closed||result!=TextToSpeech.SUCCESS||tts==null)return;
   int lang=tts.setLanguage(Locale.UK);
   if(lang<TextToSpeech.LANG_AVAILABLE)lang=tts.setLanguage(Locale.ENGLISH);
   if(lang<TextToSpeech.LANG_AVAILABLE){State.voiceDiagnostic="English voice unavailable";return;}
   gate=new SpeechGate(c,tts,h);
   State.voiceDiagnostic="Fixed-target voice ready";
  }));
 }
 private boolean above(int target){
  float s=State.freshSpeed();
  return !closed&&State.running&&!State.muted&&Consent.accepted(c)&&State.fixedTarget==target&&!Float.isNaN(s)&&s>target;
 }
 void tick(){
  int target=State.fixedTarget;float speed=State.freshSpeed();
  State.status="Fixed GPS target "+target+" km/h — not a detected road limit"+(Float.isNaN(speed)?" • GPS unavailable":"");
  long now=SystemClock.elapsedRealtime();
  if(!above(target)){overSince=-1;lastWarning=-100000;return;}
  if(overSince<0)overSince=now;
  if(gate==null||now-overSince<3000||now-lastWarning<1000L*c.getSharedPreferences("prefs",Context.MODE_PRIVATE).getInt("alert_interval",10))return;
  lastWarning=now;
  gate.offerDynamic(()->"Warning. Above your fixed speed target of "+target+" kilometres per hour. Check your speedometer and road signs.",2,()->above(target),()->Math.max(0,(int)(State.freshSpeed()-target)));
 }
 void cancel(){if(gate!=null)gate.cancel();}
 void close(){closed=true;if(gate!=null)gate.close();if(tts!=null){tts.stop();tts.shutdown();}}
}
