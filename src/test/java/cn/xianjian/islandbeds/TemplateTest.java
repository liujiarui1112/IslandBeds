package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Checks the actual embedded block data without starting a server. */
final class TemplateTest {
    private record Pos(int x,int y,int z){
        Pos above(int n){return new Pos(x,y+n,z);}
    }
    private InputStream resource(String name){
        return Objects.requireNonNull(getClass().getResourceAsStream("/maps/"+name),name);
    }
    private Map<Pos,String> read(String name)throws IOException{
        var blocks=new HashMap<Pos,String>();
        try(var in=new DataInputStream(new BufferedInputStream(resource(name+".ibm")))){
            assertEquals(0x49424d31,in.readInt());
            String[] palette=new String[in.readUnsignedShort()];
            for(int i=0;i<palette.length;i++){
                palette[i]=in.readUTF();
                for(String banned:List.of("command_block","nether_portal","end_portal[","end_gateway","structure_block"))
                    assertFalse(palette[i].contains(banned),palette[i]);
            }
            int chunks=in.readUnsignedShort();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<chunks;i++){
                int x=in.readByte()*16,z=in.readByte()*16,n=in.readInt();
                assertTrue(seen.add(x+"/"+z));
                for(int j=0;j<n;j++){
                    int v=in.readInt();
                    var p=new Pos(x+((v>>>16)&15),v>>>24,z+((v>>>20)&15));
                    assertNull(blocks.put(p,palette[v&65535]));
                }
            }
            assertEquals(-1,in.read());
        }
        return blocks;
    }
    private Pos pos(Field.Point p){return new Pos(p.x(),(int)Math.floor(p.y()),p.z());}
    @Test void allMerchantsStandInTheirWindowsWithAClearView() throws IOException {
        Field[] maps;
        try(var reader=new InputStreamReader(resource("arenas.json"),StandardCharsets.UTF_8)){
            maps=new Gson().fromJson(reader,Field[].class);
        }
        int checked=0;
        for(var m:maps){
            var blocks=read(m.id());
            for(var t:m.bases())for(var s:List.of(t.items(),t.upgrades())){
                String key=m.id()+" "+t.color()+" "+s;
                var at=s.at(null);var face=at.getDirection();
                assertTrue(face.dot(t.spawn().at(null).subtract(at).toVector())>0,key);
                assertTrue(s.protects(at),key);
                assertTrue(s.protects(at.clone().add(face.clone().multiply(2.6))),key);
                var sign=s.label(null);
                assertTrue(sign.getY()>=at.getY()+2,key);
                assertFalse(blocks.containsKey(new Pos(sign.getBlockX(),sign.getBlockY(),sign.getBlockZ())),key);
                // Check both sides of a 0.60 wide, 1.95 tall adult including half-block surfaces.
                for(double ox:new double[]{-.30,.30})for(double oz:new double[]{-.30,.30}){
                    int x=(int)Math.floor(at.getX()+ox),z=(int)Math.floor(at.getZ()+oz);
                    int floor=(int)Math.ceil(at.getY())-1;
                    String ground=blocks.get(new Pos(x,floor,z));
                    assertNotNull(ground,key);
                    assertEquals(at.getY(),floor+(ground.contains("type=bottom")?.5:1),key);
                    switch(m.id()){
                        case "mortuus","wrapped-up","santa-s-rush","temple","artemis","gingerbread","pumpkin-bay","invasion" -> assertEquals("sea_lantern",ground,key);
                        case "ashore","treenan" -> assertTrue(Set.of("white_stained_glass","stone").contains(ground),key);
                        case "planet-98","orientwood","obelisk" -> assertEquals("white_stained_glass",ground,key);
                        case "carapace" -> assertTrue(ground.startsWith("jungle_slab"),key);
                        case "snowkeep" -> assertTrue(Set.of("stone","spruce_planks").contains(ground),key);
                        case "daolong" -> assertEquals("terracotta",ground,key);
                        case "enchanted" -> assertTrue(ground.startsWith("mushroom_stem["),key);
                        case "tigris" -> assertEquals("spruce_planks",ground,key);
                        case "graveship" -> assertEquals(t.color().material.toLowerCase(Locale.ROOT)+"_wool",ground,key);
                        case "springtide" -> assertEquals("oak_planks",ground,key);
                        case "relic" -> assertEquals("gray_stained_glass",ground,key);
                        case "aquarium" -> assertTrue(Set.of("green_stained_glass","lime_stained_glass").contains(ground),key);
                        case "usagi","horizon" -> assertEquals("polished_andesite",ground,key);
                        case "katsu" -> assertEquals("acacia_planks",ground,key);
                        default -> fail(key);
                    }
                    for(int y=floor+1;y<at.getY()+1.95;y++)assertNull(blocks.get(new Pos(x,y,z)),key);
                }
                for(int i=0;i<=26;i++){
                    var look=at.clone().add(face.clone().multiply(i/10.0)).add(0,1.55,0);
                    assertNull(blocks.get(new Pos(look.getBlockX(),look.getBlockY(),look.getBlockZ())),key);
                }
                // Diagonal stalls sit behind both legs of a corner. Sample both halves
                // of a straight opening too, including counters split across block edges.
                for(double offset:new double[]{-.299,.299}){
                    double dx=s.dx(),dz=s.dz();
                    if(dx!=0&&dz!=0){
                        if(offset<0)dx=0;
                        else dz=0;
                    }else{
                        dx+=offset*s.dz();
                        dz-=offset*s.dx();
                    }
                    var counter=at.clone().add(dx,0,dz);
                    var front=new Pos(counter.getBlockX(),counter.getBlockY(),counter.getBlockZ());
                    String material=blocks.getOrDefault(front,"");
                    assertTrue(material.contains("_slab")||material.contains("_stairs")||material.equals("stone_bricks"),key+" counter "+material);
                    assertNull(blocks.get(front.above(1)),key);
                }
                checked++;
            }
        }
        assertEquals(200,checked);
    }
    @Test void eachBaseGeneratorIsCentredOnItsEntireRecess() throws IOException{
        int n=0;
        for(var map:Field.CATALOGUE.values()){
            var blocks=read(map.id());
            for(var team:map.bases()){
                String key=map.id()+" "+team.color();
                var forge=team.forge();
                var seed=new Pos((int)Math.floor(forge.x()),(int)Math.ceil(forge.y())-1,(int)Math.floor(forge.z()));
                String first=blocks.get(seed);
                assertNotNull(first,key);
                boolean half=first.contains("_slab[")&&first.contains("type=bottom");
                assertTrue(half||first.equals("sea_lantern")||first.equals("white_stained_glass"),key);
                Set<Pos> pad=new HashSet<>();
                var todo=new ArrayDeque<Pos>();
                todo.add(seed);
                while(!todo.isEmpty()){
                    var p=todo.removeFirst();
                    if(pad.contains(p)||blocks.containsKey(p.above(1))||blocks.containsKey(p.above(2)))continue;
                    String type=blocks.getOrDefault(p,"");
                    if(half?!(type.contains("_slab[")&&type.contains("type=bottom")):!type.equals(first))continue;
                    pad.add(p);
                    for(int dir:new int[]{-1,1}){
                        todo.add(new Pos(p.x()+dir,p.y(),p.z()));
                        todo.add(new Pos(p.x(),p.y(),p.z()+dir));
                    }
                }
                assertTrue(pad.size()>=4&&pad.size()<=18,key);
                var x=pad.stream().mapToInt(Pos::x).summaryStatistics();
                var z=pad.stream().mapToInt(Pos::z).summaryStatistics();
                assertEquals((x.getMin()+x.getMax())*.5,forge.x(),key);
                assertEquals((z.getMin()+z.getMax())*.5,forge.z(),key);
                assertEquals(seed.y()+(half?.5:1),forge.y(),key);
                n++;
            }
        }
        assertEquals(100,n);
    }
    @Test void detectPublicMinesFromTerrainIncludingStackedFloors() throws IOException{
        int diamonds=0,emeralds=0;
        for(var map:Field.CATALOGUE.values()){
            var terrain=read(map.id());
            Set<Pos> blue=new HashSet<>(),green=new HashSet<>();
            for(var e:terrain.entrySet()){
                var p=e.getKey();
                boolean diamond=e.getValue().equals("diamond_block");
                if(!diamond&&!e.getValue().equals("emerald_block"))continue;
                if(terrain.containsKey(p.above(1))||terrain.containsKey(p.above(2))||terrain.containsKey(p.above(3)))continue;
                // The rim can surround the block or sit on the next layer.
                for(int lift=0;lift<=1;lift++){
                    int stairs=0,filled=0;
                    for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++){
                        if(a==0&&b==0)continue;
                        var type=terrain.get(new Pos(p.x()+a,p.y()+lift,p.z()+b));
                        if(type==null)continue;
                        filled++;
                        if(type.contains("_stairs["))stairs++;
                    }
                    if(stairs>=6||(lift==1&&filled==8&&stairs>=4))(diamond?blue:green).add(p);
                }
            }
            assertEquals(blue,new HashSet<>(map.diamonds().stream().map(this::pos).toList()),map.id());
            assertEquals(green,new HashSet<>(map.emeralds().stream().map(this::pos).toList()),map.id());
            diamonds+=blue.size();emeralds+=green.size();
        }
        assertEquals(100,diamonds);
        assertEquals(50,emeralds);
    }
    @Test void hostLobbyIsNotPackaged(){
        assertNull(getClass().getResource("/maps/lobby-v1.ibm"));
    }
    // Independent six-neighbour traversal for checking the vertical-span flood.
    private static Set<Pos> connected(CenterZone terrain,Pos start){
        Set<Pos> visited=new HashSet<>();
        var queue=new ArrayDeque<Pos>();
        queue.add(start);
        visited.add(start);
        int[][] offsets={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        while(!queue.isEmpty()){
            var at=queue.removeFirst();
            for(int[] d:offsets){
                int x=at.x+d[0],y=at.y+d[1],z=at.z+d[2];
                if(!terrain.occupied(x,y,z))continue;
                var next=new Pos(x,y,z);
                if(visited.add(next))queue.addLast(next);
            }
        }
        return visited;
    }
    @Test void allHomeIslandsExcludeOtherTeamsAndNeutralIslands() throws IOException {
        Field[] maps;
        try(var reader=new InputStreamReader(resource("arenas.json"),StandardCharsets.UTF_8)){
            maps=new Gson().fromJson(reader,Field[].class);
        }
        int checked=0;
        for(var map:maps){
            var terrain=new CenterZone(map.id());
            // Include even non-solid decorations to test the widest possible connection.
            var cells=read(map.id()).keySet();
            for(var cell:cells)if(cell.y()<map.waitingY()-3)
                terrain.sample(cell.x(),cell.y(),cell.z(),true);
            var homes=new HomeIslands(map,terrain);
            for(var team:map.bases()){
                Side color=team.color();
                String key=map.id()+" "+color;
                var reference=connected(terrain,pos(team.foot()).above(-1));
                for(Pos at:cells)if(reference.contains(at)!=homes.contains(color,at.x,at.y,at.z))
                    fail(key+" connectivity at "+at);
                for(var other:map.bases()){
                    for(var point:List.of(other.foot(),other.head(),other.spawn())){
                        var floor=pos(point).above(-1);
                        assertEquals(team==other,homes.contains(color,floor.x(),floor.y(),floor.z()),key+" "+floor);
                        assertEquals(team==other?GuardZone.HOME:GuardZone.ENEMY,homes.guardZone(color,floor.x(),floor.z()),key+" guard "+floor);
                        assertEquals(team==other,homes.nearIsland(color,floor.x(),floor.z()),key+" task zone");
                    }
                }
                for(var island:List.of(map.diamonds(),map.emeralds()))for(var p:island){
                    assertEquals(GuardZone.PUBLIC,homes.guardZone(color,p.x(),p.z()),key+" neutral guard "+p);
                    for(int y=0;y<map.waitingY();y++)
                        assertFalse(homes.contains(color,p.x(),y,p.z()),key+" "+p);
                }
                var bed=team.foot();
                // From a true extremum no other block can be nearer than this column.
                for(int dx:new int[]{-1,0,1})for(int dz:new int[]{-1,0,1}){
                    if(Math.abs(dx)+Math.abs(dz)!=1)continue;
                    var edge=cells.stream().filter(p->homes.contains(color,p.x(),p.y(),p.z()))
                        .max(Comparator.comparingInt(p->p.x()*dx+p.z()*dz)).orElseThrow();
                    assertEquals(GuardZone.HOME,homes.guardZone(color,edge.x(),edge.z()),key+" edge");
                    assertEquals(GuardZone.PUBLIC,homes.guardZone(color,edge.x()+dx,edge.z()+dz),key+" bridge");
                    assertTrue(homes.nearIsland(color,edge.x()+9*dx,edge.z()+9*dz),key);
                    assertFalse(homes.nearIsland(color,edge.x()+10*dx,edge.z()+10*dz),key);
                }
                assertFalse(homes.contains(color,bed.x(),-1,bed.z()),key);
                assertFalse(homes.contains(color,bed.x(),map.waitingY(),bed.z()),key);
                checked++;
            }
        }
        assertEquals(100,checked);
    }
    @Test void everyTeamAndResourceMatchesTerrain() throws Exception{
        Field[] maps;
        try(var reader=new InputStreamReader(resource("arenas.json"),StandardCharsets.UTF_8)){
            maps=new Gson().fromJson(reader,Field[].class);
        }
        assertEquals(Rules.MAPS,Arrays.stream(maps).map(Field::id).toList());
        for(var m:maps){
            var blocks=read(m.id());
            assertTrue(blocks.size()>(m.id().equals("carapace")?25000:30000),m.id());
            assertEquals(877,blocks.keySet().stream().filter(p->p.y()>=m.waitingY()-3).count(),m.id());
            assertEquals(4,m.bases().size());
            assertEquals(4,m.bases().stream().map(Field.Base::color).distinct().count());
            assertTrue(m.ceiling()<m.waitingY()-3);
            var reserved=new HashSet<Pos>();
            for(var t:m.bases()){
                for(int slot=0;slot<4;slot++){
                    var origin=t.puzzle(slot,m.limit());
                    int dx=origin.x()-t.spawn().x(),dz=origin.z()-t.spawn().z();
                    assertTrue(dx*(t.spawn().x()-t.foot().x())+dz*(t.spawn().z()-t.foot().z())>0);
                    for(int x=-4;x<4;x++)for(int z=-4;z<=4;z++){
                        var column=new Pos(origin.x()+x,0,origin.z()+z);
                        assertTrue(reserved.add(column),m.id()+" overlap "+column);
                        int dist=Math.max(Math.abs(column.x),Math.abs(column.z));
                        assertTrue(dist>m.limit()+2&&dist<m.limit()+128,m.id()+" "+dist);
                        for(int y=-1;y<=5;y++)
                            assertFalse(blocks.containsKey(column.above((int)origin.y()+y)));
                    }
                }
                String key=t.color().material.toLowerCase(Locale.ROOT)+"_bed";
                var foot=blocks.get(pos(t.foot()));var head=blocks.get(pos(t.head()));
                assertTrue(foot.startsWith(key+"[")&&foot.contains("part=foot"),m.id()+" "+foot);
                assertTrue(head.startsWith(key+"[")&&head.contains("part=head"),m.id()+" "+head);
                assertEquals(1,Math.abs(t.head().x()-t.foot().x())+Math.abs(t.head().z()-t.foot().z()));
                assertTrue(blocks.get(pos(t.chest())).startsWith("chest["));
                assertTrue(blocks.get(pos(t.ender())).startsWith("purple_shulker_box["));
                var origin=t.forge().at(null);
                for(double x:new double[]{-.30,.30})for(double z:new double[]{-.30,.30}){
                    Pos generator=new Pos((int)Math.floor(origin.getX()+x),(int)Math.ceil(origin.getY()),(int)Math.floor(origin.getZ()+z));
                    String floor=blocks.get(generator.above(-1));
                    assertNotNull(floor,m.id());
                    double forgeY=generator.y()-(floor.contains("type=bottom")?.5:0)
                        +(blocks.getOrDefault(generator,"").contains("_carpet")?.0625:0);
                    assertEquals(forgeY,t.forge().y(),.001,m.id()+" "+t.color()+" forge");
                    assertTrue(blocks.getOrDefault(generator,"_carpet").contains("_carpet"),m.id());
                    assertNull(blocks.get(generator.above(1)),m.id());
                }
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    if(dx*dz!=0)continue;
                    var p=new Pos(t.spawn().x()+dx,(int)t.spawn().y(),t.spawn().z()+dz);
                    assertNotNull(blocks.get(p.above(-1)));
                    assertTrue(blocks.getOrDefault(p,"_carpet").contains("_carpet"));
                    assertNull(blocks.get(p.above(1)));
                    assertNull(blocks.get(p.above(2)));
                }
            }
            assertEquals(4,m.diamonds().size());
            int emeralds=switch(m.id()){case "carapace" -> 1;case "obelisk" -> 3;default -> 2;};
            assertEquals(emeralds,m.emeralds().size());
            var publicPoints=new HashSet<Pos>();
            for(var list:List.of(m.diamonds(),m.emeralds()))for(var p:list){
                assertTrue(publicPoints.add(pos(p)),m.id());
                for(int h=1;h<=3;h++)assertNull(blocks.get(pos(p).above(h)),m.id());
            }
            for(var p:m.diamonds())assertEquals("diamond_block",blocks.get(pos(p)));
            for(var p:m.emeralds())assertEquals("emerald_block",blocks.get(pos(p)));
            Set<Pos> wait=new HashSet<>();
            for(int i=0;i<16;i++){
                double a=2*Math.PI*i/16;
                Pos p=new Pos((int)Math.floor(.5+Math.sin(a)*3.35),m.waitingY(),(int)Math.floor(.5+Math.cos(a)*3.35));
                assertTrue(wait.add(p));
                assertNotNull(blocks.get(p.above(-1)));assertNull(blocks.get(p));assertNull(blocks.get(p.above(1)));
            }
        }
    }
}
