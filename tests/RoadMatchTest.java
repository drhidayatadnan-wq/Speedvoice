package ie.speedvoice;
import java.util.List;
public class RoadMatchTest {
 static void expect(boolean b,String label){if(!b)throw new AssertionError(label);}
 static RoadMatch.Segment seg(long w,double lon,int f,int b,int dir){return new RoadMatch.Segment(w,52.4,lon,52.401,lon,f,b,dir);}
 public static void main(String[] args){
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
  System.out.println("9 road matcher cases passed");
 }
}