package cn.xianjian.islandbeds;

import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;

/** Only the entrance belongs to us. No host-world generator, border, game rules or other NPCs are changed. */
final class Entrance {
    record Skin(String name,String signature,String texture){}
    private final IslandBeds plugin;
    private final Path file;
    private YamlConfiguration cfg=new YamlConfiguration();
    private final List<Skin> skins=new ArrayList<>();
    private Mannequin npc;
    private TextDisplay label;
    private Location pinned;
    private String sign="";
    Entrance(IslandBeds plugin) throws Exception {
        this.plugin=plugin;
        file=plugin.getDataFolder().toPath().resolve("entrance.yml");
        if(Files.isRegularFile(file))cfg.load(file.toFile());
        try(var stream=Objects.requireNonNull(plugin.getResource("entrance-skins.txt"));
            var reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
            for(String line;(line=reader.readLine())!=null;){
                var s=line.strip().split(" ");
                if(s.length==3)skins.add(new Skin(s[0],s[1],s[2]));
            }
        }
        if(skins.isEmpty())throw new IOException("入口皮肤池为空");
        if(!cfg.contains("npc"))plugin.getLogger().info("请站在自己的大厅使用 /bw setnpc 放置入口，使用 /bw setlobby 设置返回点。");
        refresh();
    }
    static float cardinal(float yaw){return switch(Math.floorMod(Math.round(yaw%360f/90f),4)){
        case 1->90;case 2->-180;case 3->-90;default->0;};}
    static Location centered(Location from){
        var at=from.clone();at.setX(from.getBlockX()+.5);at.setZ(from.getBlockZ()+.5);return at;
    }
    private Location read(String key){
        if(!cfg.contains(key+".id"))return null;
        try{
            var w=Bukkit.getWorld(UUID.fromString(cfg.getString(key+".id","")));
            if(w==null||Worlds.managed(w))return null;
            var p=new Location(w,cfg.getDouble(key+".x"),cfg.getDouble(key+".y"),cfg.getDouble(key+".z"),
                (float)cfg.getDouble(key+".yaw"),0);
            return valid(p)?p:null;
        }catch(IllegalArgumentException bad){return null;}
    }
    private boolean valid(Location at){
        World w=at.getWorld();
        return w!=null&&!Worlds.managed(w)&&Double.isFinite(at.getX()+at.getY()+at.getZ()+at.getYaw())&&
            at.getY()>=w.getMinHeight()&&at.getY()<w.getMaxHeight()-1&&w.getWorldBorder().isInside(at);
    }
    Location lobby(){return read("lobby");}
    Location entry(){
        Location target=read("return");
        if(target==null)target=read("npc");
        if(target!=null){target.setYaw(cardinal(target.getYaw()));target.setPitch(0);}
        return target;
    }
    World world(){
        var spot=read("npc");return spot==null?null:spot.getWorld();
    }
    World lobbyWorld(){
        var spot=lobby();return spot==null?world():spot.getWorld();
    }
    boolean owns(Entity e){return e!=null&&(e.equals(npc)||e.equals(label));}
    boolean gate(Entity e){return npc!=null&&npc.equals(e);}
    private Skin choose() {
        for(Skin s:skins)if(s.name.equals(cfg.getString("skin")))return s;
        var used=new HashSet<String>();
        for(var w:Bukkit.getWorlds())for(var dummy:w.getEntitiesByClass(Mannequin.class))
            for(var v:dummy.getProfile().properties())if(v.getName().equals("textures"))used.add(v.getValue());
        // Check the existing Citizens registry as well, without creating or editing a Citizens NPC.
        var existing=Bukkit.getPluginManager().getPlugin("Citizens");
        if(existing!=null&&existing.isEnabled()){
            try{
                var loader=existing.getClass().getClassLoader();
                var api=loader.loadClass("net.citizensnpcs.api.CitizensAPI");
                var type=loader.loadClass("net.citizensnpcs.trait.SkinTrait");
                var getter=loader.loadClass("net.citizensnpcs.api.npc.NPC").getMethod("getTraitNullable",Class.class);
                for(var other:(Iterable<?>)api.getMethod("getNPCRegistry").invoke(null)){
                    var trait=getter.invoke(other,type);
                    if(trait!=null)used.add((String)type.getMethod("getTexture").invoke(trait));
                }
            }catch(ReflectiveOperationException|ClassCastException e){
                plugin.getLogger().warning("无法读取 Citizens 皮肤列表，按本服已加载的人偶去重。");
            }
        }
        Collections.shuffle(skins);
        return skins.stream().filter(s->!used.contains(s.texture)).findFirst().orElse(skins.getFirst());
    }
    void command(org.bukkit.command.CommandSender sender,String key,String action){
        String label=switch(key){case "npc"->"入口 NPC";case "return"->"入口返回点";default->"大厅返回点";};
        if(action.equals("show")){
            var p=read(key);
            Ui.say(sender,p==null?label+(cfg.contains(key)?" 所在世界未加载或坐标无效":" 尚未设置"):
                String.format(Locale.ROOT,"%s  %s  %.2f  %.2f  %.2f  朝向 %.0f°",label,p.getWorld().getName(),
                    p.getX(),p.getY(),p.getZ(),p.getYaw()));return;
        }
        boolean remove=action.equals("remove");
        if(!remove&&!action.equals("set")){Ui.say(sender,"§7可用操作 set、show、remove");return;}
        try{
            var updated=new YamlConfiguration();updated.loadFromString(cfg.saveToString());
            if(remove)updated.set(key,null);
            else{
                if(!(sender instanceof Player p)){Ui.say(sender,"请在游戏内站到要设置的位置。");return;}
                if(!valid(p.getLocation())||plugin.sessions.in(p)||plugin.match(p)!=null||!p.isOnGround()){
                    Ui.say(p,"§c请先离开队列，站在已有大厅的地面上设置。");return;
                }
                var at=key.equals("npc")?centered(p.getLocation()):p.getLocation();
                if(!valid(at)){Ui.say(p,"§c目标超出了当前世界。");return;}
                updated.set(key+".world",p.getWorld().getName());updated.set(key+".id",p.getWorld().getUID().toString());
                updated.set(key+".x",at.getX());updated.set(key+".y",at.getY());updated.set(key+".z",at.getZ());
                updated.set(key+".yaw",key.equals("npc")?at.getYaw():cardinal(at.getYaw()));
                if(key.equals("npc"))updated.set("skin",choose().name);
            }
            Records.write(file,updated.saveToString());
            if(key.equals("npc"))close();
            cfg=updated;refresh();
            Ui.say(sender,"§a已"+(remove?"移除":"设置")+label+"。");
            if(!remove)command(sender,key,"show");
        }catch(Exception e){
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"入口设置失败",e);
            Ui.say(sender,"§c设置失败，请检查服务端日志。");
        }
    }
    void refresh(){
        var at=read("npc");
        if(at==null){if(pinned!=null)close();return;}
        World w=at.getWorld();
        if(npc==null||label==null||!npc.isValid()||!label.isValid()||npc.getWorld()!=w){
            close();
            pinned=at.clone();
            w.addPluginChunkTicket(at.getBlockX()>>4,at.getBlockZ()>>4,plugin);
            for(Entity e:w.getNearbyEntities(at,1,4,1))if(Set.of("gate","gate-title").contains(Ui.kind(e)))e.remove();
            Skin skin=choose();
            var profile=ResolvableProfile.resolvableProfile().name(skin.name)
                .uuid(UUID.nameUUIDFromBytes(("islandbeds.npc."+skin.name).getBytes(StandardCharsets.UTF_8)))
                .addProperty(new ProfileProperty("textures",skin.texture,skin.signature)).build();
            npc=w.spawn(at,Mannequin.class,h->{
                Ui.tag(h,"gate");h.setProfile(profile);h.setDescription(null);h.setCustomNameVisible(false);
                h.setInvulnerable(true);h.setImmovable(true);h.setGravity(false);h.setCollidable(false);
                h.setSilent(true);h.setCanPickupItems(false);h.setRemoveWhenFarAway(false);
                h.setRotation(at.getYaw(),0);h.setBodyYaw(at.getYaw());
            });
            label=Ui.label(at.clone().add(0,2.16,0),"");Ui.tag(label,"gate-title");
            var transform=label.getTransformation();transform.getScale().set(1.18f);
            label.setTransformation(transform);label.setBackgroundColor(Color.fromARGB(145,13,19,32));
            sign="";
        }
        Match q=plugin.queue();int n=q==null?0:q.roster.size();
        String next=q==null?plugin.freeMap():q.map.id();
        String map=next==null?"§7所有场地对局中":"§f"+plugin.worlds.maps.get(next).name()+"  §7·  §b"+n+"§f/16";
        String state=next==null?"§e请稍候":q!=null&&q.countdownForGate()>0?
            "§a右键加入   §e"+Rules.time(q.countdownForGate()):"§a右键加入   §f2～16 人";
        String text="§6§l加入起床战争\n§c§l4§fv§9§l4§fv§a§l4§fv§e§l4\n"+map+"\n"+state;
        if(!text.equals(sign)){label.text(Ui.c(text));sign=text;}
    }
    void look(){
        if(npc==null||!npc.isValid())return;
        var here=npc.getLocation();double best=144;Player closest=null;
        for(Player p:here.getWorld().getNearbyPlayers(here,12)){
            if(!p.isOnline()||p.isDead()||p.hasMetadata("NPC")||p.isInvisible()||!p.isVisibleByDefault()||
                p.getGameMode()==GameMode.SPECTATOR||p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY))continue;
            double d=here.distanceSquared(p.getLocation());if(d<=best){closest=p;best=d;}
        }
        if(closest==null)return;
        var v=closest.getEyeLocation().toVector().subtract(npc.getEyeLocation().toVector());
        if(v.getX()*v.getX()+v.getZ()*v.getZ()<.0001){
            var unit=Math.toRadians(here.getYaw());
            v.setX(-Math.sin(unit)*.01);v.setZ(Math.cos(unit)*.01);
            if(Math.abs(v.getY())<.01)v.setY(0);
        }
        var target=here.setDirection(v);
        npc.setRotation(target.getYaw(),target.getPitch());npc.setBodyYaw(target.getYaw());
    }
    void close(){
        if(npc!=null)npc.remove();if(label!=null)label.remove();
        npc=null;label=null;
        if(pinned!=null&&Bukkit.getWorld(pinned.getWorld().getUID())==pinned.getWorld()){
            pinned.getWorld().removePluginChunkTicket(pinned.getBlockX()>>4,pinned.getBlockZ()>>4,plugin);
        }
        pinned=null;
    }
}
