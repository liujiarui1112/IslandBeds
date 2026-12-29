package cn.xianjian.islandbeds;

import static cn.xianjian.islandbeds.BridgePaths.Cell;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class BridgeTest {
    private static void land(CenterZone area,int x1,int x2,int z1,int z2){
        for(int x=x1;x<=x2;x++)for(int z=z1;z<=z2;z++)area.sample(x,60,z,true);
    }
    private CenterZone area(){
        var zone=new CenterZone("fixture");
        land(zone,-4,4,-4,4);
        land(zone,-6,6,-21,-18);land(zone,-6,6,18,21);
        land(zone,18,21,-6,6);land(zone,-21,-18,-6,6);
        zone.sample(14,60,15,true);
        zone.finish(List.of(new Field.Point(0,60,0)),10);
        return zone;
    }
    private Set<Cell> path(Map<Cell,Side> built,Side side){
        return new BridgePaths(area(),built).route(side);
    }
    private static Map<Cell,Side> roads(int...offsets){
        var floor=new HashMap<Cell,Side>();
        for(int x:offsets)for(int z=-17;z<=-5;z++)floor.put(new Cell(x,60,z),Side.R);
        return floor;
    }
    @Test void oneColumnOutsideTheCleanupZonePreservesEveryPathAndCorner(){
        var zone=area();
        assertTrue(zone.pathColumn(15,5));
        assertFalse(zone.pathColumn(16,4));
        var rng=new Random(2108);
        for(int trial=0;trial<100;trial++){
            var all=new HashMap<Cell,Side>();
            for(int z=-45;z<=45;z++){
                all.put(new Cell(-2,60,z),Side.R);
                all.put(new Cell(3,60,z),Side.B);
                all.put(new Cell(z,60,1),Side.Y);
                if(z>3)all.put(new Cell(z,60,z),Side.G);
            }
            for(int j=0;j<420;j++)all.put(new Cell(rng.nextInt(-22,23),rng.nextInt(59,64),
                rng.nextInt(-22,23)),rng.nextBoolean()?null:Side.values()[j%4]);
            var nearby=new HashMap<Cell,Side>();
            all.forEach((pos,side)->{if(zone.pathColumn(pos.x(),pos.z()))nearby.put(pos,side);});
            var fullPlan=new BridgePaths(zone,all);
            var localPlan=new BridgePaths(zone,nearby);
            for(Side side:Side.values())assertEquals(fullPlan.route(side),localPlan.route(side),trial+" "+side);
        }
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
        var all=new BridgePaths(area(),cells);
        assertEquals(40,all.preserve().size());
        for(var s:Side.values()){
            Set<Cell> road=all.route(s);
            assertEquals(10,road.size());
            assertTrue(road.stream().allMatch(c->cells.get(c)==s&&c.y()==60));
            assertTrue(road.stream().map(Cell::x).distinct().count()==1||road.stream().map(Cell::z).distinct().count()==1);
        }
    }
    @Test void onlyThreeOfFourAndNoDuplicateLaneOnSharedDeck(){
        var cells=roads(-3,-1,1,3);
        cells.replaceAll((p,s)->p.x()==-1?Side.Y:s);
        var kept=path(cells,Side.R);
        assertEquals(30,kept.size());
        assertTrue(kept.stream().noneMatch(c->c.x()==-1));
        for(int x:new int[]{-3,1,3})for(int z=-14;z<=-5;z++)assertTrue(kept.contains(new Cell(x,60,z)));
        cells=roads(-4,-3,-2,-1,0,1,2,3,4);
        cells.replaceAll((p,s)->p.x()<0?Side.Y:s);
        var shared=new BridgePaths(area(),cells).preserve();
        assertEquals(10,shared.size());
        assertEquals(1,shared.stream().map(Cell::x).distinct().count());
    }
    @Test void wideDeckUsesOneSlotAndKeepsTwoOtherRoutes(){
        var cells=roads(-4,-3,-2,0,3,4);
        var kept=path(cells,Side.R);
        assertEquals(30,kept.size());
        for(int z=-14;z<=-5;z++){
            int row=z;
            var xs=kept.stream().filter(c->c.z()==row).map(Cell::x).toList();
            assertEquals(3,xs.size());
            assertTrue(xs.contains(0)&&xs.stream().anyMatch(x->x<0)&&xs.stream().anyMatch(x->x>0));
        }
        cells.keySet().removeIf(p->p.z()>=-14&&!kept.contains(p));
        assertEquals(kept,path(cells,Side.R));
    }
    @Test void allFourColoursKeepThreeLanesRegardlessOfInsertionOrHomeAvailability(){
        var cells=new LinkedHashMap<Cell,Side>();
        for(int w:new int[]{-3,-1,1,3})for(int i=5;i<=17;i++){
            cells.put(new Cell(w,60,-i),Side.R);cells.put(new Cell(w,60,i),Side.B);
            cells.put(new Cell(-i,60,w),Side.G);cells.put(new Cell(i,60,w),Side.Y);
        }
        var graph=new BridgePaths(area(),cells);
        for(Side side:Side.values())assertEquals(30,graph.route(side).size());
        assertEquals(120,graph.preserve().size());
        assertEquals(graph.preserve(),new BridgePaths(area(),cells.reversed()).preserve());
    }
    @Test void threeCompleteRoutesOutrankAnEarlierNearCompleteOne(){
        var cells=roads(-3,-1,1,3);
        cells.keySet().removeIf(c->c.x()==-3&&c.z()<=-14);
        var kept=path(cells,Side.R);
        assertEquals(30,kept.size());
        assertTrue(kept.stream().noneMatch(c->c.x()==-3));
    }
    @Test void staircaseDiagonalKeepsItsCornersAndNoBranches(){
        var cells=new HashMap<Cell,Side>();
        for(int i=5;i<=14;i++){
            cells.put(new Cell(i,60,i),Side.Y);cells.put(new Cell(i-1,60,i),Side.Y);
        }
        var zone=area();
        var expected=new HashSet<>(cells.keySet());
        expected.removeIf(c->!zone.inside(c.x(),c.z()));
        assertEquals(expected,new BridgePaths(zone,cells).route(Side.Y));
        cells.keySet().removeIf(c->c.x()!=c.z());
        assertEquals(7,new BridgePaths(zone,cells).route(Side.Y).size());
    }
    @Test void detachedOuterEndsDoNotDisqualifyBridgeAndGapsStopIt(){
        for(int cut:new int[]{-5,-10,-14,-15,-16,-17}){
            var cells=roads(0);cells.remove(new Cell(0,60,cut));
            cells.put(new Cell(0,72,0),Side.R);
            assertEquals(Math.min(10,-cut-5),path(cells,Side.R).size(),"cut at "+cut);
            cells.put(new Cell(0,60,cut),Side.Y);
            var bridge=new BridgePaths(area(),cells);
            assertEquals(10,bridge.route(cut==-5?Side.Y:Side.R).size());
            assertEquals(10,bridge.preserve().size());
        }
    }
    @Test void longBeforeShortAndEachColourHasItsOwnQuota(){
        var cells=roads(-4,-2,0,2,4);
        cells.keySet().removeIf(c->(c.x()==-4&&c.z()<-7)||(c.x()==0&&c.z()<-8)||(c.x()==2&&c.z()<-5));
        for(int x:new int[]{-4,-2,0,2,4})for(int z=5;z<=14;z++)cells.put(new Cell(x,60,z),Side.B);
        var graph=new BridgePaths(area(),cells);
        assertEquals(24,graph.route(Side.R).size());
        assertTrue(graph.route(Side.R).contains(new Cell(0,60,-8)));
        assertTrue(graph.route(Side.R).stream().noneMatch(c->c.x()==-4||c.x()==2));
        assertEquals(30,graph.route(Side.B).size());
        assertEquals(54,graph.preserve().size());
    }
    @Test void patchesStayWithMouthColourAndNaturalIslandPavingDoesNotCount(){
        var cells=roads(0);
        for(int z=-6;z>=-14;z--)cells.put(new Cell(0,60,z),Side.B);
        cells.put(new Cell(0,60,-7),null);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)cells.put(new Cell(x,61,z),Side.Y);
        var paths=new BridgePaths(area(),cells);
        assertEquals(10,paths.route(Side.R).size());
        assertEquals(10,paths.preserve().size());
        assertTrue(paths.route(Side.B).isEmpty());assertTrue(paths.route(Side.Y).isEmpty());
        cells.replaceAll((p,s)->null);assertTrue(new BridgePaths(area(),cells).preserve().isEmpty());
    }
    @Test void copyWithOneStepWorksButWallAndLowCeilingDoNot(){
        var cells=roads(0);
        cells.put(new Cell(0,61,-10),Side.R);
        assertEquals(10,path(cells,Side.R).size());
        assertTrue(path(cells,Side.R).contains(new Cell(0,61,-10)));
        cells.put(new Cell(0,62,-10),Side.R);
        assertEquals(5,path(cells,Side.R).size());
        cells=roads(0);cells.put(new Cell(0,62,-15),Side.B);
        assertEquals(10,path(cells,Side.R).size());
    }
    @Test void diamondDetourUsesRealTerrainAndMixedConstruction(){
        var zone=new CenterZone("fixture");
        land(zone,-4,4,-4,4);land(zone,-1,1,-25,-23);
        land(zone,10,12,-25,-22);
        zone.finish(List.of(new Field.Point(0,60,0)),10);
        var cells=new HashMap<Cell,Side>();
        for(int i=2;i<=9;i++)cells.put(new Cell(i,60,-24),Side.R);
        for(int i=-21;i<=-10;i++)cells.put(new Cell(11,60,i),Side.B);
        for(int i=3;i<=10;i++)cells.put(new Cell(i,60,-10),Side.R);
        for(int i=-9;i<=-5;i++)cells.put(new Cell(3,60,i),Side.Y);
        var route=new BridgePaths(zone,cells).route(Side.Y);
        assertTrue(route.size()>=12);
        assertTrue(route.stream().allMatch(c->zone.inside(c.x(),c.z())&&cells.containsKey(c)));
        cells.remove(new Cell(7,60,-24));
        assertEquals(route,new BridgePaths(zone,cells).preserve());
    }
    @Test void aNaturalSteppingIslandCanLinkTwoSegments(){
        var zone=new CenterZone("fixture");
        zone.sample(0,60,0,true);
        for(int i=4;i<=6;i++)zone.sample(0,60,-i,true);
        zone.sample(0,60,-13,true);
        zone.finish(List.of(new Field.Point(0,60,0)),10);
        var cells=new HashMap<Cell,Side>();
        for(int i=1;i<=12;i++)if(i<4||i>6)cells.put(new Cell(0,60,-i),Side.R);
        var route=new BridgePaths(zone,cells).route(Side.R);
        assertEquals(7,route.size());
    }
}
