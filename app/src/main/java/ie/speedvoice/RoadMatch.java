package ie.speedvoice;
import java.util.ArrayList;
import java.util.List;
final class RoadMatch {
 static final class Segment {
  final long way; final double a,b,c,d; final int forward,backward,direction;
  Segment(long way,double a,double b,double c,double d,int f,int r,int direction){this.way=way;this.a=a;this.b=b;this.c=c;this.d=d;this.forward=f;this.backward=r;this.direction=direction;}
 }
 static final class Fix {
  final double lat,lon,bearing,accuracy;
  Fix(double lat,double lon,double bearing,double accuracy){this.lat=lat;this.lon=lon;this.bearing=bearing;this.accuracy=accuracy;}
 }
 static final class Candidate {
  final long way; final int limit; final double distance,angle,score;
  Candidate(long w,int l,double d,double a){way=w;limit=l;distance=d;angle=a;score=d+a*.12;}
 }
 static final class Result {
  final long way;final int limit;
  Ahead ahead;
  Result(long w,int l){way=w;limit=l;}
 }
 static double angle(double a,double b){return Math.abs(((a-b+540)%360)-180);}
 static final class Outcome {
  final Result result; final String reason;
  Outcome(Result r,String s){result=r;reason=s;}
 }
 static Result match(Fix p,List<Segment> segments){return diagnose(p,segments).result;}
 static Outcome diagnose(Fix p,List<Segment> segments){
  if(!Double.isFinite(p.lat)||!Double.isFinite(p.lon)||!Double.isFinite(p.accuracy)||!Double.isFinite(p.bearing)||p.accuracy<=0||p.accuracy>12)return new Outcome(null,"GPS position or heading insufficient");
  double lonScale=111320*Math.cos(Math.toRadians(p.lat)),latScale=111132;
  List<Candidate> options=new ArrayList<>(); Candidate best=null;
  Segment start=null; boolean forward=false; double fraction=0;
  for(Segment s:segments){
   double x=(s.b-p.lon)*lonScale,y=(s.a-p.lat)*latScale,u=(s.d-p.lon)*lonScale,v=(s.c-p.lat)*latScale;
   double dx=u-x,dy=v-y,len=dx*dx+dy*dy;if(len<.1)continue;
   double t=Math.max(0,Math.min(1,-(x*dx+y*dy)/len));
   double dist=Math.hypot(x+t*dx,y+t*dy);
   if(dist>Math.min(16,6+p.accuracy))continue;
   double heading=(Math.toDegrees(Math.atan2(dx,dy))+360)%360;
   double af=angle(p.bearing,heading),ab=angle(p.bearing,(heading+180)%360);
   // Wrong-way possibility is treated as unknown, never silently excluded if geometrically plausible.
   boolean fw=af<=ab;
   double delta=fw?af:ab;
   if(delta>42)continue;
   int limit=fw?s.forward:s.backward;
   if((fw&&s.direction==-1)||(!fw&&s.direction==1))limit=0;
   Candidate c=new Candidate(s.way,limit,dist,delta);options.add(c);
   if(best==null||c.score<best.score){best=c;start=s;forward=fw;fraction=t;}
  }
  if(best==null)return new Outcome(null,"No nearby road matches GPS position and heading");
  if(best.limit==0)return new Outcome(null,"Nearest matched road has no explicit usable speed limit");
  for(Candidate c:options){
   if(c==best)continue;
   // Same limit on adjacent segments is harmless; unknown or conflicting nearby roads are not.
   if(c.limit!=best.limit&&c.score<=best.score+Math.max(7,p.accuracy*.8))return new Outcome(null,"Nearby roads have different or unknown limits — match ambiguous");
  }
  Result result=new Result(best.way,best.limit);
  if(best.angle<=30 && best.distance<=10 && p.accuracy<=10){
   boolean clear=true;
   for(Candidate c:options)if(c.way!=best.way && c.score<=best.score+7)clear=false;
   if(clear)result.ahead=trace(start,forward,fraction,segments,lonScale,best.limit);
  }
  return new Outcome(result,"Recorded limit matched");
 }
 static final class Ahead {
  final int limit; final double metres; final String key;
  Ahead(int limit,double metres,String key){this.limit=limit;this.metres=metres;this.key=key;}
 }
 // Walk connected endpoints, stopping at forks, gaps, sharp turns and unknown limits.
 static Ahead trace(Segment s,boolean fw,double t,List<Segment> all,double scale,int current){
  double metres=0;
  for(int step=0;step<64;step++){
   double lat=fw?s.c:s.a,lon=fw?s.d:s.b;
   double dx=(s.d-s.b)*scale*(fw?1:-1),dy=(s.c-s.a)*111132*(fw?1:-1);
   metres+=Math.hypot(dx,dy)*(step==0?(fw?1-t:t):1);
   if(metres>225)return null;
   Segment next=null;boolean outbound=false;
   for(Segment q:all){
    boolean out=q.a==lat&&q.b==lon;
    if(!out&&(q.c!=lat||q.d!=lon))continue;
    if(same(q,s)||same(q,next))continue; // duplicate tile rows
    if((out&&q.direction==-1)||(!out&&q.direction==1))continue;
    if(next!=null)return null;
    next=q;outbound=out;
   }
   if(next==null)return null;
   double nx=(next.d-next.b)*scale*(outbound?1:-1),ny=(next.c-next.a)*111132*(outbound?1:-1);
   if(Math.hypot(nx,ny)<.3 || dx*nx+dy*ny<.82*Math.hypot(dx,dy)*Math.hypot(nx,ny))return null;
   int value=outbound?next.forward:next.backward;
   if(value==0)return null;
   if(value!=current)return new Ahead(value,metres,lat+"/"+lon+"/"+value);
   s=next;fw=outbound;
  }
  return null;
 }
 static boolean same(Segment a,Segment b){
  return b!=null&&a.way==b.way&&a.a==b.a&&a.b==b.b&&a.c==b.c&&a.d==b.d;
 }
 static final class Preview {
  String key="",sent="";double distance,eta;long at,sentAt;
  void clear(){key="";eta=0;}
  boolean update(Ahead a,double mps,long now){
   if(a==null||!(mps>=4)){clear();return false;}
   boolean approaching=a.key.equals(key)&&now-at<=2200&&now>at&&distance-a.metres>=2;
   key=a.key;distance=a.metres;at=now;eta=distance/mps;
   return approaching&&eta<=8.5&&eta>=4&&(!key.equals(sent)||now-sentAt>60000);
  }
  void mark(){sent=key;sentAt=at;}
  boolean live(String id,long now){return key.equals(id)&&now-at<2000&&eta-(now-at)/1000.0>1;}
 
 }
}
