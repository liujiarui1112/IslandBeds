package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** A physical, horizontal wool board on a separate platform behind the player's home island. */
final class SpiritRoom {
    static final NamespacedKey REACH=new NamespacedKey(Worlds.NS,"puzzle_reach");
    static final Material[] WOOL={Material.RED_WOOL,Material.GREEN_WOOL,Material.YELLOW_WOOL,Material.BLUE_WOOL};
    static final String[] COLORS={"§c红","§2绿","§e黄","§9蓝"};
    final Match game;
    final Fighter f;
    final Field.Point origin;
    final Block[] cells=new Block[16];
    final List<BlockDisplay> grid=new ArrayList<>();
    final Location perch;
    final MemoryRound round=new MemoryRound();
    final WorldBorder localBorder=Bukkit.createWorldBorder();
    private WorldBorder previousBorder;
    boolean present,preview;
    int next,palette;
    SpiritRoom(Match game,Fighter f){
        this.game=game;this.f=f;
        origin=f.team.base.puzzle(f.spawnSlot,game.map.limit());
        int y=(int)origin.y();
        perch=new Location(game.world,origin.x(),y+3.0,origin.z()-2.19,0,55);
        localBorder.setCenter(origin.x(),origin.z());localBorder.setSize(480);
        for(int i=0;i<16;i++)cells[i]=block(game,origin,1-i%4,0,2-i/4);
    }
    static void build(Match game,Field.Base base,int slot){
        var origin=base.puzzle(slot,game.map.limit());
        var trim=base.color().block("CONCRETE");
        for(int x=-4;x<=3;x++)for(int z=-4;z<=4;z++){
            boolean edge=x==-4||x==3||z==-4||z==4;
            boolean frame=x==-3||x==2||z==-2||z==3;
            block(game,origin,x,-1,z).setType(edge?trim:Material.POLISHED_DEEPSLATE,false);
            var floor=edge?Material.DEEPSLATE_TILES:frame?Material.SMOOTH_QUARTZ:Material.GRAY_CONCRETE;
            if((x==-3||x==2)&&(z==-2||z==3))floor=Material.SEA_LANTERN;
            block(game,origin,x,0,z).setType(floor,false);
            if(edge&&z!=-4)block(game,origin,x,1,z).setType(trim,false);
            if(z<=-3){
                block(game,origin,x,1,z).setType(Material.POLISHED_DEEPSLATE,false);
                block(game,origin,x,2,z).setType(x==-1||x==0?trim:Material.SMOOTH_QUARTZ,false);
            }
        }
        for(int x:new int[]{-4,3}){
            for(int z:new int[]{-3,4}){
                block(game,origin,x,2,z).setType(Material.POLISHED_DEEPSLATE,false);
                block(game,origin,x,3,z).setType(Material.SEA_LANTERN,false);
            }
        }
    }
    private static Block block(Match game,Field.Point origin,int x,int y,int z){return game.world.getBlockAt(origin.x()+x,(int)origin.y()+y,origin.z()+z);}
    int index(Block target){
        if(target==null)return -1;
        for(int i=0;i<16;i++)if(cells[i].equals(target))return i;
        return -1;
    }
    /** Slim non-colliding seams keep neighbouring squares of the same colour legible. */
    private void showGrid(){
        if(!grid.isEmpty())return;
        for(int i=0;i<=4;i++)for(int axis=0;axis<2;axis++){
            boolean vertical=axis==0;
            double x=origin.x()-2+(vertical?i:0)-.013;
            double z=origin.z()-1+(vertical?0:i)-.013;
            var at=new Location(game.world,x,origin.y()+(vertical?1.006:1.009),z);
            grid.add(game.world.spawn(at,BlockDisplay.class,d->{
                Ui.tag(d,"grid");d.setBlock(Material.POLISHED_DEEPSLATE.createBlockData());
                d.setInvulnerable(true);d.setGravity(false);d.setViewRange(.23f);
                var tr=d.getTransformation();
                tr.getScale().set(vertical?.026f:4.026f,.006f,vertical?4.026f:.026f);
                d.setTransformation(tr);
            }));
        }
    }
    void enter(Player p){
        if(present)return;
        Sessions.clean(p,GameMode.ADVENTURE);
        if(!game.plugin.sessions.warp(p,perch))throw new IllegalStateException("无法进入岛后记忆赛");
        previousBorder=p.getWorldBorder();p.setWorldBorder(localBorder);
        p.setWalkSpeed(0);showGrid();
        var reach=p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        if(reach!=null)reach.addTransientModifier(new AttributeModifier(REACH,4,AttributeModifier.Operation.ADD_NUMBER));
        present=true;next=game.age+14;preview=false;
        var inv=p.getInventory();
        inv.setItem(4,Ui.tag(Ui.icon(Material.SHEARS,"§f撤回一格","§7对准格子右键，退回原色羊毛"),"erase"));
        inv.setItem(5,DuelInvites.item());
        inv.setItem(6,Ui.tag(Ui.icon(Material.WRITABLE_BOOK,"§e打开拼图面板","§7也可以在面板里点击同一道题"),"board"));
        inv.setItem(7,Ui.tag(Ui.icon(Material.ENDER_EYE,"§b切换旁观","§7输入 /bw puzzle 返回，重新出题"),"observe"));
        inv.setItem(8,SpiritGames.exchangeItem());
        p.clearTitle();
        Ui.say(p,"§d阵亡记忆赛 §f看图 5 秒，再用 20 秒复原。每答对一题全队 +1 灵能。");
        Ui.say(p,"§7用 1～4 选色，右键填格，左键撤回。第 6 格亡灵决斗，第 7 格面板，第 9 格亡灵交易所。");
        Ui.bar(p,"§d准备看图 §f· 4×4 四色羊毛");
    }
    void leave(Player p){
        if(!present)return;
        present=false;next=0;preview=false;
        if(p!=null){
            var attr=p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
            if(attr!=null)attr.removeModifier(REACH);
            p.setWorldBorder(previousBorder);p.setWalkSpeed(.2f);
            p.closeInventory();Ui.bar(p,"");
        }
        previousBorder=null;
        grid.forEach(BlockDisplay::remove);grid.clear();
        for(var b:cells)b.setType(Material.GRAY_CONCRETE,false);
    }
    static ItemStack yarn(int i,int n){
        if(n<1)return null;
        var s=Ui.tag(Ui.icon(WOOL[i],COLORS[i]+"色羊毛","§7右键填色，放错可撤回"),"memory-"+i);
        s.setAmount(n);return s;
    }
    void inventory(Player p){
        for(int i=0;i<4;i++)p.getInventory().setItem(i,yarn(i,round.stock[i]));
    }
    void start(Player p,int now){
        round.begin(now,java.util.concurrent.ThreadLocalRandom.current());
        preview=true;next=0;palette=0;
        inventory(p);
        for(int i=0;i<16;i++)paint(i,round.target[i]);
        Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_BELL,1.26f);
        status(p,now);
    }
    /** Each board starts on its own tick, independently of the lobby's refresh cycle. */
    private void status(Player p,int now){
        String line=preview?"§e观察 "+MemoryRound.seconds(round.observeUntil-now)+" 秒 §8· §f记住图案":
            "§b复原 "+MemoryRound.seconds(round.deadline-now)+" 秒 §8· §f已填 "+round.spent()+"/16";
        Ui.bar(p,line+" §8· §d灵能 "+f.team.energy);
        game.panel(p);game.spirits.refresh(p);
    }
    private void paint(int i,int color){
        cells[i].setType(color<0?Material.GRAY_CONCRETE:WOOL[color],false);
    }
    void tick(Player p){
        if(!present)return;
        int now=game.age;
        if(next>0){
            if(now>=next)start(p,now);
            return;
        }
        var phase=round.phase(now);
        if(phase==MemoryRound.Phase.EXPIRED){
            Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_BASS,.7f);
            Ui.bar(p,"§e时间到 §8· §f准备下一题");
            clearForNext(p);game.panel(p);return;
        }
        if(preview&&phase==MemoryRound.Phase.COPY){
            preview=false;
            for(int i=0;i<16;i++)paint(i,-1);
            Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_PLING,1.35f);
        }
        if((round.deadline-now)%20==0)status(p,now);
    }
    private void clearForNext(Player p){
        next=game.age+10;preview=false;
        for(int i=0;i<4;i++)p.getInventory().setItem(i,null);
        for(int i=0;i<16;i++)paint(i,-1);
        game.spirits.refresh(p);
    }
    void place(Player p,int i,int color){
        if(!present||i<0||i>=16||next>0||preview)return;
        if(!round.edit(game.age,i,color))return;
        if(color>=0)palette=color;
        paint(i,color);inventory(p);Ui.sound(p,Sound.BLOCK_WOOL_PLACE,1.15f+.08f*color);
        if(round.solved()){
            f.team.energy++;
            game.teamMessage(f.team,"§d"+f.name+" §a复原成功 §d+1 灵能 §8· §f本队共有 "+f.team.energy+" 点");
            Ui.sound(p,Sound.ENTITY_PLAYER_LEVELUP,1.55f);
            Ui.bar(p,"§a全部正确 §8· §d+1 灵能");
            clearForNext(p);game.spirits.updateTeam(f.team);
        }else status(p,game.age);
    }
}
