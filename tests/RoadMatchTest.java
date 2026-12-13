package ie.speedvoice;
import java.util.List;
public class RoadMatchTest {
 static void expect(boolean b,String label){if(!b)throw new AssertionError(label);}
 static RoadMatch.Segment seg(long w,double lon,int f,int b,int dir){return new RoadMatch.Segment(w,52.4,lon,52.401,lon,f,b,dir);}
 public static void main(String[] args){
  var pos=new RoadMatch.Fix(52.4005,-6.5,0,5);
  var a=seg(11,-6.5,80,60,0);
  var b=new RoadMatch.Segment(12,52.401,-6.5,52.402,-6.5,50,80,0);
  var fork=new RoadMatch.Segment(13,52.401,-6.5,52.401,-6.499,30,30,0);
  var result=RoadMatch.match(pos,List.of(a,b,b));
  expect(result.limit==80&&result.ahead.limit==50&&Math.abs(result.ahead.metres-55.6)<1,"preview only");
  expect(RoadMatch.match(pos,List.of(a,b,fork)).ahead==null,"fork");
  expect(RoadMatch.match(pos,List.of(a)).ahead==null,"gap");
  var reverse=new RoadMatch.Fix(52.4015,-6.5,180,4);
  expect(RoadMatch.match(reverse,List.of(a,b)).ahead.limit==60,"reverse");
  for(int value:new int[]{0,80,100,-50}){
   var next=new RoadMatch.Segment(15,52.401,-6.5,52.402,-6.5,value,0,0);
   var ahead=RoadMatch.match(pos,List.of(a,next)).ahead;
   expect(value==0||value==80?ahead==null:ahead.limit==value,"next limit");
  }
  var preview=new RoadMatch.Preview();
  expect(!preview.update(new RoadMatch.Ahead(50,180,"x"),20,1000),"early");
  expect(preview.update(new RoadMatch.Ahead(50,160,"x"),20,2000),"approach");
  preview.mark();
  expect(!preview.update(new RoadMatch.Ahead(50,140,"x"),20,3000),"duplicate");
  expect(preview.live("x",3100)&&!preview.live("x",5500),"stale");
  preview.clear();expect(!preview.live("x",3200),"lost fix");
  var north=new RoadMatch.Fix(52.4005,-6.5,0,5);
  var south=new RoadMatch.Fix(52.4005,-6.5,180,5);
  var main=seg(1,-6.5,80,60,0);
  expect(RoadMatch.match(north,List.of(main)).limit==80,"northbound");
  expect(RoadMatch.match(south,List.of(main)).limit==60,"southbound");
  expect(RoadMatch.match(north,List.of(main,seg(2,-6.50005,50,50,0)))==null,"parallel conflicting");
  expect(RoadMatch.match(north,List.of(main,seg(2,-6.50005,0,0,0)))==null,"nearby unknown");
  expect(RoadMatch.match(north,List.of(main,seg(2,-6.50005,80,80,0))).limit==80,"same recorded limit");
  expect(RoadMatch.match(north,List.of(seg(1,-6.5,80,60,-1)))==null,"wrong direction");
  expect(RoadMatch.match(new RoadMatch.Fix(52.4005,-6.5,0,25),List.of(main))==null,"poor GPS");
  expect(RoadMatch.match(north,List.of(seg(1,-6.5,-30,-30,0))).limit==-30,"mph preserved");
  expect(RoadMatch.match(north,List.of(seg(1,-6.51,80,80,0)))==null,"distant road");
  expect(RoadMatch.diagnose(north,List.of(seg(1,-6.5,0,0,0))).reason.contains("no explicit"),"explain absent mapped limit");
  expect(RoadMatch.diagnose(north,List.of(main,seg(2,-6.50005,50,50,0))).reason.contains("ambiguous"),"explain conflict");
  var tracker=new HeadingTracker();
  expect(Double.isNaN(tracker.update(52.4,-6.5,4,0,false,0,false,0)),"stationary/no heading");
  expect(Double.isNaN(tracker.update(52.4003,-6.5,4,2000,false,0,false,0)),"one leg insufficient");
  expect(Math.abs(tracker.update(52.4006,-6.5,4,4000,false,0,false,0))<1,"two straight accurate legs recover heading");
  tracker.clear();
  expect(tracker.update(52.4,-6.5,4,0,true,90,true,10)==90,"native reliable bearing");
  expect(Double.isNaN(tracker.update(52.4001,-6.5,4,1000,true,90,true,80)),"native reported poor heading rejected");
  tracker.clear();tracker.update(52.4,-6.5,4,0,false,0,false,0);
  tracker.update(52.4003,-6.5,4,2000,false,0,false,0);
  expect(Double.isNaN(tracker.update(52.4003,-6.4995,4,4000,false,0,false,0)),"turn rejected");
  System.out.println("17 road matcher and heading cases passed");
 }
}