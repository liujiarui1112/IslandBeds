package cn.xianjian.islandbeds;

import java.math.BigDecimal;

/** Both values are fixed by the guard's summoning location. */
enum GuardZone {
    HOME("己方主岛",90,1.1),
    PUBLIC("公共区域",60,1.0),
    ENEMY("敌方主岛",30,.9);

    final String name;
    final int seconds;
    final double factor;
    GuardZone(String name,int seconds,double factor){
        this.name=name;this.seconds=seconds;this.factor=factor;
    }
    double damage(double base){return base*factor;}
    String describe(double base){
        var percent=BigDecimal.valueOf(base).multiply(BigDecimal.valueOf(factor)).movePointRight(2);
        return name+"   "+seconds+" 秒   伤害 "+percent.stripTrailingZeros().toPlainString()+"%";
    }
}
