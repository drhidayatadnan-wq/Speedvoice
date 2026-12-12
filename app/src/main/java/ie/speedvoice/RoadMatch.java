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
   if(best==null||c.score<best.score)best=c;
  }
  if(best==null)return new Outcome(null,"No nearby road matches GPS position and heading");
  if(best.limit==0)return new Outcome(null,"Nearest matched road has no explicit usable speed limit");
  for(Candidate c:options){
   if(c==best)continue;
   // Same limit on adjacent segments is harmless; unknown or conflicting nearby roads are not.
   if(c.limit!=best.limit&&c.score<=best.score+Math.max(7,p.accuracy*.8))return new Outcome(null,"Nearby roads have different or unknown limits — match ambiguous");
  }
  return new Outcome(new Result(best.way,best.limit),"Recorded limit matched");
 }
}
