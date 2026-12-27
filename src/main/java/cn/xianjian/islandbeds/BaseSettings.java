package cn.xianjian.islandbeds;

import org.bukkit.configuration.file.FileConfiguration;

final class BaseSettings {
    final int hearts,shield,repair,storeEvery,percent;
    final int repairEvery,enemyAge,minRadius,radius,channel,combat,cooldown;
    BaseSettings(FileConfiguration c){
        hearts=num(c,"bed.hearts",3,1,5);
        shield=20*num(c,"bed.shield-seconds",30,1,300);
        repair=20*num(c,"bed.repair-seconds",20,1,60);
        storeEvery=20*num(c,"base.assistant.interval-seconds",30,1,120);
        percent=num(c,"base.assistant.percent",60,1,100);
        repairEvery=20*num(c,"base.bridge.interval-seconds",1,1,180);
        enemyAge=20*num(c,"base.bridge.enemy-age-seconds",60,1,3600);
        minRadius=num(c,"base.bridge.min-radius",6,0,100);
        radius=num(c,"base.bridge.radius",40,minRadius,100);
        channel=20*num(c,"base.recall.channel-seconds",3,1,20);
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
    boolean withinBridgeRange(double distance){return distance>=minRadius && distance<=radius;}
    boolean removable(int placedAt,int now){return (long)now-placedAt>=enemyAge;}
}
