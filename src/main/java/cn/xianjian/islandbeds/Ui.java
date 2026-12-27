package cn.xianjian.islandbeds;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.*;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

final class Ui {
    private static final LegacyComponentSerializer SECTION=LegacyComponentSerializer.legacySection();
    static final String BRAND="§6§l起床战争 §f4v4v4v4", PREFIX="§6[起床] §f";
    static final NamespacedKey KIND=new NamespacedKey("islandbeds","kind");
    static Component c(String s){return SECTION.deserialize(s).decoration(TextDecoration.ITALIC,false);}
    static void say(CommandSender p,String s){p.sendMessage(c(PREFIX+s));}
    static Component link(String label,String command,String hint){
        return c("§e§n["+label+"]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(command))
            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(c("§f"+hint)));
    }
    static final String RULE="§8────────";
    static final int SIDEBAR_ROWS=15;
    // A sidebar line is one score. Embedded newlines do not reserve a second score.
    static String[] roundLines(boolean finished,String... content){
        int n=content.length;
        if(n>SIDEBAR_ROWS-2)throw new IllegalArgumentException("No room for the two lobby rows");
        var lines=Arrays.copyOf(content,n+2);
        lines[n]="§e/bw lobby";
        lines[n+1]=finished?"§f返回大厅":"§f返回大厅§c即退赛";
        return lines;
    }
    static void afterLeave(Player p){
        p.sendMessage(c("§a已原地退出。 ").append(link("返回大厅","/bw lobby idle","传送到管理员设置的大厅点")));
    }
    static void bar(Player p,String s){p.sendActionBar(c(s));}
    static void title(Player p,String title,String sub,int stay) {
        p.showTitle(Title.title(c(title),c(sub),Title.Times.times(Duration.ofMillis(150),Duration.ofMillis(stay*50L),Duration.ofMillis(280))));
    }
    static void sound(Player p,Sound effect,float pitch){p.playSound(p.getLocation(),effect,.65f,pitch);}
    // One private, listener-bound effect per participant. The bed itself can be far beyond earshot.
    static void bedHit(Player p){
        p.playSound(p,Sound.BLOCK_ANVIL_LAND,SoundCategory.MASTER,.75f,1.15f);
    }
    static void bedAlarm(Player p,boolean ownBed){
        p.playSound(p,ownBed?Sound.ENTITY_WITHER_DEATH:Sound.ENTITY_ENDER_DRAGON_GROWL,SoundCategory.MASTER,1f,1f);
    }
    static void fail(Player p,String s){bar(p,"§c"+s);sound(p,Sound.ENTITY_VILLAGER_NO,1.25f);}
    static void ok(Player p,String s){bar(p,"§a"+s);sound(p,Sound.ENTITY_EXPERIENCE_ORB_PICKUP,1.35f);}
    static ItemStack icon(Material m,String name,String... lore) {return decorate(new ItemStack(m),name,lore);}
    static ItemStack decorate(ItemStack stack,String name,String... lore){
        stack.editMeta(meta->{
            meta.displayName(c(name));meta.lore(Arrays.stream(lore).map(Ui::c).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES,ItemFlag.HIDE_ENCHANTS,ItemFlag.HIDE_UNBREAKABLE);
        });
        return stack;
    }
    static ItemStack tag(ItemStack stack,String id) {
        stack.editPersistentDataContainer(p->p.set(KIND,PersistentDataType.STRING,id));return stack;
    }
    static String kind(ItemStack s){
        return empty(s)?"":s.getPersistentDataContainer().getOrDefault(KIND,PersistentDataType.STRING,"");
    }
    static String kind(Entity e){return e.getPersistentDataContainer().getOrDefault(KIND,PersistentDataType.STRING,"");}
    static <T extends Entity> T tag(T e,String id){
        e.getPersistentDataContainer().set(KIND,PersistentDataType.STRING,id);e.setPersistent(false);return e;
    }
    static boolean empty(ItemStack item){return item==null||item.getType().isAir()||item.getAmount()==0;}
    static TextDisplay label(Location at,String text) {
        return at.getWorld().spawn(at,TextDisplay.class,t->{
            t.setPersistent(false);t.setInvulnerable(true);t.setGravity(false);
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setDefaultBackground(false);
            t.setBackgroundColor(Color.fromARGB(90,14,18,30));
            t.setViewRange(.75f);t.setShadowed(true);t.setSeeThrough(false);t.setLineWidth(290);
            t.setBrightness(new Display.Brightness(15,15));t.text(c(text));tag(t,"label");
        });
    }
    static Villager npc(Location at,String kind) {
        return at.getWorld().spawn(at,Villager.class,v->{
            v.setAI(false);v.setSilent(true);v.setInvulnerable(true);v.setCanPickupItems(false);
            v.setCollidable(false);v.setAdult();v.setAgeLock(true);v.setGravity(false);v.setRemoveWhenFarAway(false);
            v.setProfession(switch(kind){
                case "items"->Villager.Profession.WEAPONSMITH;
                case "upgrades"->Villager.Profession.LIBRARIAN;
                default->Villager.Profession.ARMORER;
            });
            v.setVillagerLevel(5);
            v.setRotation(at.getYaw(),0);v.setBodyYaw(at.getYaw());
            tag(v,kind);
        });
    }
    static final class Panel {
        final Scoreboard board=Bukkit.getScoreboardManager().getNewScoreboard();
        final Objective side=board.registerNewObjective("ib",Criteria.DUMMY,c(BRAND));
        private final String[] last=new String[SIDEBAR_ROWS];
        Panel(){side.numberFormat(NumberFormat.blank());}

        // RaceClock rotates the ordinary SIDEBAR on every board. The vanilla HUD prefers the
        // viewer's team slot. Use it only on our private board and leave the host slot alone.
        static DisplaySlot sidebar(Side color){
            if(color==null)return DisplaySlot.SIDEBAR_TEAM_WHITE;
            return switch(color){
                case R -> DisplaySlot.SIDEBAR_TEAM_RED;
                case B -> DisplaySlot.SIDEBAR_TEAM_BLUE;
                case G -> DisplaySlot.SIDEBAR_TEAM_GREEN;
                case Y -> DisplaySlot.SIDEBAR_TEAM_YELLOW;
            };
        }
        static Panel waiting(String viewer){
            Panel panel=new Panel();
            Team waiting=panel.board.registerNewTeam("ibQueue");
            waiting.color(net.kyori.adventure.text.format.NamedTextColor.WHITE);
            waiting.addEntry(viewer);
            panel.side.setDisplaySlot(sidebar(null));
            return panel;
        }
        void prepare(Fighter viewer,Collection<Fighter> roster){
            var teams=new EnumMap<Side,Team>(Side.class);
            for(Side color:Side.values()) {
                Team t=board.registerNewTeam("ib"+color.name());
                t.color(color.color);t.prefix(c(color.tint+"["+color.shortName+"] "));
                t.setAllowFriendlyFire(false);t.setCanSeeFriendlyInvisibles(true);
                t.setOption(Team.Option.COLLISION_RULE,Team.OptionStatus.NEVER);
                teams.put(color,t);
            }
            for(var other:roster)teams.get(other.team.side).addEntry(other.name);
            side.setDisplaySlot(sidebar(viewer.team.side));
        }
        void round(Player p,boolean finished,String... body){draw(p,roundLines(finished,body));}
        void draw(Player p,String... lines) {
            if(p.getScoreboard()!=board)p.setScoreboard(board);
            for(int i=0;i<SIDEBAR_ROWS;i++) {
                String str=i<lines.length?lines[i]:null;
                if(Objects.equals(str,last[i]))continue;
                last[i]=str;
                Score sc=side.getScore("§"+Integer.toHexString(i));
                if(str==null)sc.resetScore();
                else {sc.setScore(SIDEBAR_ROWS-i);sc.customName(c(str));}
            }
        }
    }
}
