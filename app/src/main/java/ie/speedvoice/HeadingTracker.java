package ie.speedvoice;
import java.util.ArrayDeque;
/** Conservative fallback only when Android is missing a bearing or its accuracy. No stored location history. */
final class HeadingTracker {
 private static final class Sample {
  final double lat,lon,accuracy; final long t;
  Sample(double a,double b,double c,long d){lat=a;lon=b;accuracy=c;t=d;}
 }
 private final ArrayDeque<Sample> samples=new ArrayDeque<>();
 void clear(){samples.clear();}
 static double distance(Sample a,Sample b){return Math.hypot((b.lat-a.lat)*111132,(b.lon-a.lon)*111320*Math.cos(Math.toRadians((a.lat+b.lat)/2)));}
 static double bearing(Sample a,Sample b){return (Math.toDegrees(Math.atan2((b.lon-a.lon)*111320*Math.cos(Math.toRadians((a.lat+b.lat)/2)),(b.lat-a.lat)*111132))+360)%360;}
 double update(double lat,double lon,double accuracy,long t,boolean hasNative,double nativeBearing,boolean hasAccuracy,double bearingAccuracy){
  if(!Double.isFinite(lat)||!Double.isFinite(lon)||!Double.isFinite(accuracy)||accuracy<=0||accuracy>12){clear();return Double.NaN;}
  Sample end=new Sample(lat,lon,accuracy,t);
  if(!samples.isEmpty()&&t<=samples.getLast().t){clear();}
  samples.add(end);while(!samples.isEmpty()&&t-samples.getFirst().t>8000)samples.removeFirst();
  if(hasNative&&hasAccuracy)return Double.isFinite(nativeBearing)&&Double.isFinite(bearingAccuracy)&&bearingAccuracy<=25?nativeBearing:Double.NaN;
  // Require two independently resolved, straight displacement legs, each with a bounded angular uncertainty.
  Sample[] s=samples.toArray(new Sample[0]);
  for(int m=s.length-2;m>=1;m--){
   Sample mid=s[m];if(t-mid.t<1000||t-mid.t>4000)continue;
   double d2=distance(mid,end);if(d2<Math.max(14,3*(mid.accuracy+end.accuracy)))continue;
   double b2=bearing(mid,end);
   for(int a=m-1;a>=0;a--){
    Sample start=s[a];if(mid.t-start.t<1000)continue;
    double d1=distance(start,mid);if(d1<Math.max(14,3*(start.accuracy+mid.accuracy)))continue;
    if(RoadMatch.angle(bearing(start,mid),b2)>20)continue;
    if(hasNative&&(!Double.isFinite(nativeBearing)||RoadMatch.angle(nativeBearing,b2)>25))continue;
    return b2;
   }
  }
  return Double.NaN;
 }
}
