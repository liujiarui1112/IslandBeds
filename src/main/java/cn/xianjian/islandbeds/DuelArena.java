package cn.xianjian.islandbeds;

import org.bukkit.*;
import java.util.function.BiConsumer;

/** Even diameters are centred on the crossing between four blocks. Use centres, not corners. */
final class DuelArena {
    static final int INNER=10, OUTER=20, COUNTDOWN=60, INVITE=400;
    static final double START=(INNER+OUTER)/2.0;
    final int floor;
    final World world;

    DuelArena(Match game){
        world=game.world;
        floor=height(game.map.ceiling(),game.map.waitingY());
    }
    static int height(int ceiling,int cage){return Math.max(ceiling+28,cage+12);}
    private static int radius4(int x,int z){
        int dx=x*2+1,dz=z*2+1;
        return dx*dx+dz*dz;
    }
    static boolean tile(int x,int z){
        if(x< -OUTER||z< -OUTER||x>=OUTER||z>=OUTER)return false;
        int r=radius4(x,z);
        return r>=4*INNER*INNER&&r<4*OUTER*OUTER;
    }
    static void tiles(BiConsumer<Integer,Integer> consumer){
        for(int x=-OUTER;x<OUTER;x++)for(int z=-OUTER;z<OUTER;z++)
            if(tile(x,z))consumer.accept(x,z);
    }
    private static Material surface(int x,int z){
        int dx=Math.abs(2*x+1),dz=Math.abs(2*z+1);
        int near=Math.min(dx,dz),far=Math.max(dx,dz);
        int r=radius4(x,z);
        // Distinguish the two ledges, with 2 x 2 landing lights at radius 15.
        if(near==1&&(far==29||far==31)||dx==dz&&near==21)return Material.SEA_LANTERN;
        if(r>=38*38)return near==1?Material.PEARLESCENT_FROGLIGHT:Material.PURPLE_CONCRETE;
        if(r<22*22)return near==1?Material.OCHRE_FROGLIGHT:Material.CYAN_CONCRETE;
        if(near==1)return Material.SMOOTH_QUARTZ;
        if(near==3&&far>=27&&far<=33)return Material.LIGHT_BLUE_CONCRETE;
        if(dx==dz||far-near==2)return Material.AMETHYST_BLOCK;
        if(far-near==4&&r>=28*28&&r<32*32)return Material.PEARLESCENT_FROGLIGHT;
        if(r>=28*28&&r<32*32)return Material.POLISHED_BLACKSTONE;
        return r<24*24||r>=36*36?Material.POLISHED_DEEPSLATE:Material.DEEPSLATE_TILES;
    }
    void build(){tiles((x,z)->world.getBlockAt(x,floor,z).setType(surface(x,z),false));}
    Location spawn(boolean east){
        return new Location(world,east?START:-START,floor+1,0,east?90f:-90f,0);
    }
    // Walking to the lip, shifting or jumping over a gap is legal until the feet drop below it.
    boolean fell(double y){return y<floor+.93;}
}
