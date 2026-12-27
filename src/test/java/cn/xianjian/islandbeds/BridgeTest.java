package cn.xianjian.islandbeds;

import static cn.xianjian.islandbeds.BridgePaths.Cell;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class BridgeTest {
    private CenterZone area(){
        var zone=new CenterZone("fixture");
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)zone.sample(x,60,z,true);
        zone.finish(List.of(new Field.Point(0,60,0)),10);
        return zone;
    }
    private Set<Cell> path(Map<Cell,Side> built,Side side){
        return new BridgePaths(area(),built,List.of()).route(side);
    }
    @Test void perimeterFollowsTheActualIslandAtAllHeights(){
        var zone=area();
        assertTrue(zone.middle(4,4));assertFalse(zone.middle(5,4));
        assertTrue(zone.inside(14,0));assertFalse(zone.inside(15,0));
        assertTrue(zone.inside(10,12));assertFalse(zone.inside(11,12));
        assertTrue(zone.inside(-14,0));assertFalse(zone.inside(-15,0));
    }
    @Test void fourTeamsKeepOneStripEachEvenAcrossWideRoads(){
        var cells=new HashMap<Cell,Side>();
        for(int offset=-3;offset<=3;offset++)for(int i=5;i<=17;i++){
            cells.put(new Cell(offset,60,-i),Side.R);
            cells.put(new Cell(i,60,offset),Side.B);
            cells.put(new Cell(offset,60,i),Side.G);
            cells.put(new Cell(-i,60,offset),Side.Y);
        }
        for(int y=61;y<85;y++)cells.put(new Cell(0,y,0),Side.B);
        var all=new BridgePaths(area(),cells,List.of());
        assertEquals(40,all.preserve().size());
        for(var s:Side.values()){
            Set<Cell> road=all.route(s);
            assertEquals(10,road.size());
            assertTrue(road.stream().allMatch(c->cells.get(c)==s&&c.y()==60));
            assertTrue(road.stream().map(Cell::x).distinct().count()==1||road.stream().map(Cell::z).distinct().count()==1);
        }
    }
    @Test void staircaseDiagonalKeepsItsCornersAndNoBranches(){
        var cells=new HashMap<Cell,Side>();
        for(int i=5;i<=14;i++){
            cells.put(new Cell(i,60,i),Side.Y);cells.put(new Cell(i-1,60,i),Side.Y);
        }
        var zone=area();
        var expected=new HashSet<>(cells.keySet());
        expected.removeIf(c->!zone.inside(c.x(),c.z()));
        Set<Cell> route=path(cells,Side.Y);
        assertEquals(expected,route);
        for(int x=4;x<=14;x++){
            final int row=x;
            assertTrue(route.stream().filter(c->c.x()==row).count()<=2);
        }
        cells.keySet().removeIf(c->c.x()!=c.z());
        var diagonal=path(cells,Side.Y);
        assertEquals(7,diagonal.size());
    }
    @Test void brokenBridgeDoesNotGainMissingBlocksOrKeepIsolatedPillars(){
        var cells=new HashMap<Cell,Side>();
        for(int i=5;i<=16;i++)if(i!=8)cells.put(new Cell(0,60,-i),Side.R);
        cells.put(new Cell(0,72,0),Side.R);
        assertTrue(path(cells,Side.R).isEmpty());
        cells.put(new Cell(0,60,-8),Side.Y);
        assertEquals(10,path(cells,Side.R).size());
        assertTrue(path(cells,Side.Y).isEmpty());
    }
    @Test void preferDirectRouteAndKeepStairsOnlyIfTheyAreNeeded(){
        var cells=new HashMap<Cell,Side>();
        for(int i=5;i<20;i++){
            cells.put(new Cell(1,60,-i),Side.R);
            cells.put(new Cell(-3,60+(i-5)/2,-i),Side.R);
        }
        var straight=path(cells,Side.R);
        assertEquals(10,straight.size());assertTrue(straight.stream().allMatch(c->c.x()==1));
        cells.remove(new Cell(1,60,-8));
        var stair=path(cells,Side.R);
        assertEquals(10,stair.size());assertTrue(stair.stream().allMatch(c->c.x()==-3));
    }
    @Test void aNaturalSteppingIslandCanLinkTwoSegments(){
        var zone=new CenterZone("fixture");
        zone.sample(0,60,0,true);
        for(int i=4;i<=6;i++)zone.sample(0,60,-i,true);
        zone.finish(List.of(new Field.Point(0,60,0)),10);
        var cells=new HashMap<Cell,Side>();
        for(int i=1;i<=12;i++)if(i<4||i>6)cells.put(new Cell(0,60,-i),Side.R);
        var route=new BridgePaths(zone,cells,List.of()).route(Side.R);
        assertEquals(7,route.size());
    }
}
