package cn.xianjian.islandbeds;

import java.util.*;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.bukkit.Material;

/** One player's contributions in one match. No lifetime rating or team balance data here. */
final class Honours {
    int strikes,defences,tasks,energy;
    boolean repaired;
    static final int KINDS=4;
    private final long[] net=new long[KINDS], supplied=new long[KINDS];

    static int resource(Material material){
        return switch(material){
            case IRON_INGOT -> 0;
            case GOLD_INGOT -> 1;
            case DIAMOND -> 2;
            case EMERALD -> 3;
            default -> -1;
        };
    }
    // A withdrawal creates a debit for this player and this resource, across all pages.
    // Returning the same stock can never improve the previous contribution.
    void transfer(int kind,int change){
        if(kind<0||change==0)return;
        net[kind]+=change;
        supplied[kind]=Math.max(supplied[kind],net[kind]);
    }
    long supplies(){return supplied[0]+supplied[1]+supplied[2]+supplied[3];}
    String breakdown(){
        return "§7铁锭 §f"+supplied[0]+"  §6金锭 §f"+supplied[1]+"  §b钻石 §f"+supplied[2]+"  §a绿宝石 §f"+supplied[3];
    }
    record Entry(Side side,String name,int kills,Honours stats){
        String player(){return side.tint+name+"§r";}
        String teamPlayer(){return side.name+" §f"+name+"§r";}
    }
    record Line(String text,String explanation){}
    private enum Award {
        BEDS("⚔ 睡眠毁灭者","拆毁","床",
            "拆掉敌方床的 1 颗心就记 1 床，三颗心等值。\n保护期间的敲击和系统自动拆床不计入。",e->e.stats.strikes),
        KILLS("☠ 战斗大师","总击杀","人",
            "普通击杀和最终击杀都算 1 人，每次击杀只记一次。",Entry::kills),
        GUARD("🛡 金牌守卫","在己方基地歼灭外敌","人",
            "基地范围与陷阱、治愈池相同。\n在基地打中敌人，10 秒内让他坠入虚空也算。",e->e.stats.defences),
        TASKS("🔨 首席工程师","完成","个基地任务",
            "每完成 1 个基地任务记 1 分，只记给最终交任务的人。\n取消、阵亡或离岛 10 格会归还任务并清空进度。",e->e.stats.tasks),
        ENERGY("👻 亡灵领袖","共获取","点灵能",
            "计算记忆赛、亡灵决斗和灵魂收集实际赚到的灵能。\n队伍花掉的灵能不扣个人贡献。",e->e.stats.energy),
        REPAIR("❤ 起死回生","成功维修队伍床","",
            "交付维修套件，成功补心或重建一心床都算。\n每队的维修者都能上榜，灵能复床不计入。",e->e.stats.repaired?1:0),
        SUPPLY("📦 后勤部长","累计放入","个矿物",
            "手动或快递鹦鹉送入队伍箱的铁、金、钻石、绿宝石每个算 1 个。\n取出后放回不重复计数，系统自动入箱的物资不计入。",e->e.stats.supplies());
        final String title,action,unit,details;
        final ToLongFunction<Entry> amount;
        Award(String title,String action,String unit,String details,ToLongFunction<Entry> amount){
            this.title=title;this.action=action;this.unit=unit;this.details=details;this.amount=amount;
        }
        String heading(long best,boolean tied){
            String value=this==REPAIR?"":" §e"+best+" §f"+unit;
            return "§6"+title+(tied?" §b并列":"")+"  §f"+action+value+"  ";
        }
        Line line(String text){return new Line(text,"§6"+title+"\n§f"+details);}
    }
    static List<Line> table(Collection<Entry> players){
        var lines=new ArrayList<Line>();
        var order=Comparator.comparing(Entry::side).thenComparing(Entry::name,String.CASE_INSENSITIVE_ORDER);
        for(var a:Award.values()){
            long best=players.stream().mapToLong(a.amount).max().orElse(0);
            if(best<=0)continue;
            var winners=players.stream().filter(e->a.amount.applyAsLong(e)==best).sorted(order).toList();
            String heading=a.heading(best,winners.size()>1);
            if(a==Award.SUPPLY){
                for(var w:winners){
                    lines.add(a.line(heading+w.player()));
                    lines.add(a.line("   "+w.stats.breakdown()));
                }
            }else{
                String names=winners.stream().map(e->a==Award.REPAIR?e.teamPlayer():e.player())
                    .collect(Collectors.joining(" §8· "));
                lines.add(a.line(heading+names));
            }
        }
        return List.copyOf(lines);
    }
}
