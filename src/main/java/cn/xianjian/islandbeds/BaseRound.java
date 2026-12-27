package cn.xianjian.islandbeds;

import java.util.*;
import java.util.random.RandomGenerator;

/** One contract per team. Only one owner at a time. Returning a job resets the attempt, never the deadline or job kind. */
final class BaseRound {
    static final int PERIOD=90*20, SOUL_LIMIT=2, CHANNEL=40, MOLE_TIME=40;
    enum Prize {
        STOCK("24 铁锭、4 金锭"),DIAMOND("1 颗钻石"),IRON("48 铁锭"),
        GOLD("6 金锭"),FIRE("2 颗烈焰弹"),EGG("1 个搭桥蛋"),
        SILVERFISH("2 个蠹虫召唤道具"),BOW("1 把弓、8 支箭"),ENERGY("全队 +1 灵能");
        final String text;
        Prize(String text){this.text=text;}
    }
    enum Kind {
        SORT("仓库管理员",16,Prize.STOCK),ORE("矿石勘探",2,Prize.DIAMOND),
        PATROL("基地巡检",5,Prize.IRON),ANGLING("虚空钓鱼",3,null),
        MOLE("打地鼠",12,Prize.SILVERFISH),AIR("防空演习",5,Prize.BOW),SOUL("灵魂收集",5,Prize.ENERGY);
        final String title;
        final int goal;
        final Prize reward;
        Kind(String title,int goal,Prize reward){this.title=title;this.goal=goal;this.reward=reward;}
        boolean outdoors(){return this==PATROL||this==ANGLING||this==AIR||this==SOUL;}
        String tier(){return switch(this){
            case SORT,PATROL,MOLE -> "§a普通";
            case ORE,ANGLING,AIR -> "§b稀有";
            case SOUL -> "§d史诗";
        };}
    }
    private static final List<Prize> CATCHES=List.of(Prize.GOLD,Prize.DIAMOND,Prize.FIRE,Prize.EGG);
    private final RandomGenerator random;
    final int end;
    final List<Kind> offers;
    Kind selected;
    private UUID owner;
    int progress;
    private boolean settled;
    private int[] cargo;
    private int diamondA,diamondB;
    private int used;
    private int mole=-1,previous=-1,changeAt;

    BaseRound(int age,int soulWins,RandomGenerator random){
        this.random=random;
        end=(age/PERIOD+1)*PERIOD;
        offers=draw(soulWins,random);
    }
    private static List<Kind> draw(int soulWins,RandomGenerator rng){
        var common=new ArrayList<>(List.of(Kind.SORT,Kind.PATROL,Kind.MOLE));
        var rare=new ArrayList<>(List.of(Kind.ORE,Kind.ANGLING,Kind.AIR));
        var result=new ArrayList<Kind>(3);
        // One epic at most. 15% per roster of three gives 5% per displayed slot.
        if(soulWins<SOUL_LIMIT&&rng.nextInt(100)<15)result.add(Kind.SOUL);
        while(result.size()<3){
            var bag=rng.nextInt(95)<65?common:rare;
            result.add(bag.remove(rng.nextInt(bag.size())));
        }
        Collections.shuffle(result,rng);
        return List.copyOf(result);
    }
    boolean open(int age){return age>=end-PERIOD&&age<end&&!settled;}
    boolean finished(){return settled;}
    boolean complete(){return selected!=null&&progress==selected.goal;}
    UUID owner(){return owner;}
    boolean ownedBy(UUID id){return owner!=null&&owner.equals(id);}
    private boolean underway(int age){return owner!=null&&open(age);}
    boolean release(UUID id,int age){
        if(!ownedBy(id)||!open(age))return false;
        owner=null;progress=used=changeAt=0;mole=previous=-1;
        cargo=null;diamondA=diamondB=0;
        return true;
    }
    boolean choose(Kind kind,int age,UUID id){
        if(id==null||!open(age)||!offers.contains(kind))return false;
        if(selected!=null&&kind!=selected)return false;
        if(owner!=null)return ownedBy(id);
        owner=id;
        selected=kind;
        switch(kind){
            case SORT -> {
                cargo=new int[16];
                for(int i=0;i<15;i++)cargo[i]=i%5;
                cargo[15]=random.nextInt(5);
                for(int i=15;i>0;i--){
                    int j=random.nextInt(i+1),v=cargo[i];cargo[i]=cargo[j];cargo[j]=v;
                }
            }
            case ORE -> {
                diamondA=random.nextInt(25);diamondB=random.nextInt(24);
                if(diamondB>=diamondA)diamondB++;
            }
            case MOLE -> changeMole(age);
            default -> {}
        }
        return true;
    }
    int cargo(int i){return cargo==null||i<0||i>=cargo.length?-1:cargo[i];}
    boolean sort(int i,int category,int age){
        if(selected!=Kind.SORT||!underway(age)||category<0||cargo(i)!=category)return false;
        cargo[i]=-1;progress++;return true;
    }
    boolean marked(int i){return i>=0&&i<25&&(used&(1<<i))!=0;}
    private boolean diamond(int i){return i==diamondA||i==diamondB;}
    private static int distance(int i,int j){return Math.abs(i/5-j/5)+Math.abs(i%5-j%5);}
    // An old clue always points to a remaining stone after the first discovery.
    int clue(int i){
        if(selected!=Kind.ORE||!marked(i))return -1;
        if(diamond(i))return 0;
        return Math.min(marked(diamondA)?9:distance(i,diamondA),marked(diamondB)?9:distance(i,diamondB));
    }
    boolean dig(int i,int age){
        if(selected!=Kind.ORE||!underway(age)||i<0||i>=25||marked(i))return false;
        used|=1<<i;
        if(diamond(i))progress++;
        return true;
    }
    int mole(){return mole;}
    boolean changeMole(int age){
        if(selected!=Kind.MOLE||!underway(age)||complete()||age<changeAt)return false;
        if(mole>=0)previous=mole;
        int i=random.nextInt(previous<0?25:24);
        mole=i>=previous&&previous>=0?i+1:i;
        changeAt=age+MOLE_TIME;
        return true;
    }
    boolean whack(int i,int age){
        if(selected!=Kind.MOLE||!underway(age)||i<0||i!=mole||age>=changeAt)return false;
        previous=mole;mole=-1;changeAt=age+10;progress++;return true;
    }
    boolean collect(Kind kind,int i,int age){
        if(!underway(age)||complete()||kind!=selected||kind==null||!kind.outdoors()||kind==Kind.ANGLING||
           i<0||i>=(kind==Kind.AIR?8:5)||marked(i))return false;
        used|=1<<i;progress++;return true;
    }
    boolean catchFish(int age){
        if(!underway(age)||selected!=Kind.ANGLING||complete())return false;
        progress++;return true;
    }
    Prize settle(int age){
        if(!underway(age)||!complete())return null;
        settled=true;
        return selected==Kind.ANGLING?CATCHES.get(random.nextInt(CATCHES.size())):selected.reward;
    }
    static final class Line {
        final int ready,expires;
        Line(int age,RandomGenerator random){
            ready=age+random.nextInt(43,81);expires=ready+44;
        }
        boolean bite(int age){return age>=ready&&age<expires;}
    }
}
