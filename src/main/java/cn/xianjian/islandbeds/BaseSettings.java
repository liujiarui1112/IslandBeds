package cn.xianjian.islandbeds;

import org.bukkit.configuration.file.FileConfiguration;

final class BaseSettings {
    final int hearts,shield,repair,storeEvery,percent;
    final int removeEvery,repairEvery,enemyAge,enemyMargin,bedMargin,channel,combat,cooldown;
    BaseSettings(FileConfiguration c){
        hearts=num(c,"bed.hearts",3,1,5);
        shield=20*num(c,"bed.shield-seconds",30,1,300);
        repair=20*num(c,"bed.repair-seconds",20,1,60);
        storeEvery=20*num(c,"base.assistant.interval-seconds",30,1,120);
        percent=num(c,"base.assistant.percent",60,1,100);
        // Reuse the previous shared interval only for clearing enemy blocks.
        removeEvery=20*num(c,"base.bridge.interval-seconds",1,1,180);
        repairEvery=20*num(c,"base.bridge.repair-interval-seconds",2,1,180);
        enemyAge=20*num(c,"base.bridge.enemy-age-seconds",60,1,3600);
        // Pre-1.3.1 annulus keys are obsolete. Keep the 1.3.1 margin only for allied repairs.
        enemyMargin=num(c,"base.bridge.enemy-margin",40,0,100);
        bedMargin=num(c,"base.bridge.bed-margin",6,0,100);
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
    /** Enemy cleanup spans all heights and includes the horizontal corners of the two-cell bed. */
    boolean inEnemyRange(Field.Base base,int x,int z){
        int margin=enemyMargin;
        var foot=base.foot();
        var head=base.head();
        return x>=Math.min(foot.x(),head.x())-margin && x<=Math.max(foot.x(),head.x())+margin
            && z>=Math.min(foot.z(),head.z())-margin && z<=Math.max(foot.z(),head.z())+margin;
    }
    /** Allied repairs form two overlapping Manhattan balls about the original bed cells. */
    boolean inRepairRange(Field.Base base,int x,int y,int z){
        return steps(base.foot(),x,y,z)<=bedMargin || steps(base.head(),x,y,z)<=bedMargin;
    }
    private static int steps(Field.Point bed,int x,int y,int z){
        return Math.abs(x-bed.x())+Math.abs(y-(int)Math.floor(bed.y()))+Math.abs(z-bed.z());
    }
    boolean removable(int placedAt,int now){return (long)now-placedAt>=enemyAge;}
}
