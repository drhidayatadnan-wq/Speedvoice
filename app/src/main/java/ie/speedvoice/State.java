package ie.speedvoice;
final class State {
 static volatile boolean running=false,muted=false;
 static volatile String status="Idle",voiceDiagnostic="Voice not started",data="Preparing offline data";
 static volatile float speed=Float.NaN;
 static volatile int limit=0;
 static String describe(int l){return l>0?l+" km/h":l<0?(-l)+" mph":"Unavailable";}
 static float kmh(int l){return l>0?l:-l*1.609344f;}
}