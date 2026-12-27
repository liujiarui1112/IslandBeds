package cn.xianjian.islandbeds;

import org.bukkit.configuration.file.FileConfiguration;

final class BaseSettings {
    final int hearts,shield,repair,storeEvery,percent;
    final int removeEvery,repairEvery,enemyAge,engineerRadius,channel,scrollChannel,combat,cooldown;
    BaseSettings(FileConfiguration c){
        hearts=num(c,"bed.hearts",3,1,5);
        shield=20*num(c,"bed.shield-seconds",30,1,300);
        repair=20*num(c,"bed.repair-seconds",20,1,60);
        storeEvery=20*num(c,"base.assistant.interval-seconds",30,1,120);
        percent=num(c,"base.assistant.percent",60,1,100);
        // Reuse the previous shared interval only for clearing enemy blocks.
        removeEvery=20*num(c,"base.bridge.interval-seconds",1,1,180);
        int seconds=num(c,"base.bridge.repair-interval-seconds",3,1,180);
        // The stock 1.3.4 config still has two seconds but no shared radius.
        if(seconds==2&&!c.isSet("base.bridge.working-radius"))seconds=3;
        repairEvery=20*seconds;
        enemyAge=20*num(c,"base.bridge.enemy-age-seconds",60,1,3600);
        // A distinct key keeps old rectangular and diamond settings from
        // silently shrinking either operation when the plugin is updated.
        engineerRadius=num(c,"base.bridge.working-radius",45,0,100);
        channel=20*num(c,"base.recall.channel-seconds",3,1,20);
        scrollChannel=20*num(c,"base.recall.scroll-seconds",10,1,60);
        combat=20*num(c,"base.recall.combat-seconds",5,1,120);
        cooldown=20*num(c,"base.recall.cooldown-seconds",60,1,600);
    }
    private static int num(FileConfiguration c,String path,int value,int min,int max){
        int n=c.getInt(path,value);
        if(n<min||n>max)throw new IllegalArgumentException(path+" 需介于 "+min+" 和 "+max+" 之间");
        return n;
    }
    /** Independent fixed-point remainder per generator, including low-yield emeralds. */
    static final class Share {
        private int remainder;
        int transfer(int onGround,int percent){
            int value=onGround*percent+remainder;
            remainder=value%100;
            return value/100;
        }
    }
    /** Both operations use the union of two horizontal discs. Height is irrelevant. */
    boolean inEngineerRange(Field.Base base,int x,int z){
        return covers(base.foot(),x,z)||covers(base.head(),x,z);
    }
    private boolean covers(Field.Point centre,int x,int z){
        long dx=(long)x-centre.x(),dz=(long)z-centre.z();
        return Math.abs(dx)<=engineerRadius && Math.abs(dz)<=engineerRadius &&
            dx*dx+dz*dz<=(long)engineerRadius*engineerRadius;
    }
    static long repairPriority(Field.Base base,int x,int y,int z){
        return Math.min(distanceSquared(base.foot(),x,y,z),distanceSquared(base.head(),x,y,z));
    }
    private static long distanceSquared(Field.Point point,int x,int y,int z){
        long dx=(long)x-point.x(),dy=(long)y-(int)Math.floor(point.y()),dz=(long)z-point.z();
        return dx*dx+dy*dy+dz*dz;
    }
    boolean removable(int placedAt,int now){return (long)now-placedAt>=enemyAge;}
}
