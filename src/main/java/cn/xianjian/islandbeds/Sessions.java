package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

/** Snapshots persist until the home teleport AND inventory restore have both succeeded. */
final class Sessions {
    private record Session(YamlConfiguration data,Scoreboard original,Ui.Panel panel,WorldBorder border){}
    private final JavaPlugin plugin;
    private final Path folder;
    private final Map<UUID,Session> active=new HashMap<>();
    private final Set<UUID> transferring=new HashSet<>();
    Sessions(JavaPlugin plugin)throws IOException {
        this.plugin=plugin;
        folder=plugin.getDataFolder().toPath().resolve("return");
        Files.createDirectories(folder);
    }
    private Path file(Player p){return folder.resolve(p.getUniqueId()+".yml");}
    boolean in(Player p){return active.containsKey(p.getUniqueId());}
    boolean moving(Player p){return transferring.contains(p.getUniqueId());}
    Ui.Panel panel(Player p){return active.get(p.getUniqueId()).panel;}
    boolean pending(Player p){return Files.isRegularFile(file(p));}
    static double maxHealth(Player p){return Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).getValue();}
    boolean warp(Player p,Location target){
        transferring.add(p.getUniqueId());
        try {
            p.leaveVehicle();
            boolean moved=p.teleport(target);
            if(moved){p.setFallDistance(0);p.setVelocity(new Vector());}
            return moved;
        } finally {transferring.remove(p.getUniqueId());}
    }
    private static void writePosition(YamlConfiguration c,String path,Location pos) {
        if(pos==null||pos.getWorld()==null)return;
        c.set(path+".world",pos.getWorld().getUID().toString());c.set(path+".name",pos.getWorld().getName());
        c.set(path+".x",pos.getX());c.set(path+".y",pos.getY());c.set(path+".z",pos.getZ());
        c.set(path+".yaw",pos.getYaw());c.set(path+".pitch",pos.getPitch());
    }
    private static Location location(YamlConfiguration c,String path) {
        String uid=c.getString(path+".world");
        if(uid==null)return null;
        var w=Bukkit.getWorld(UUID.fromString(uid));
        if(w==null)w=Bukkit.getWorld(c.getString(path+".name",""));
        if(w==null||Worlds.managed(w))return null;
        return new Location(w,c.getDouble(path+".x"),c.getDouble(path+".y"),c.getDouble(path+".z"),
            (float)c.getDouble(path+".yaw"),(float)c.getDouble(path+".pitch"));
    }
    static Location fallback(){return Bukkit.getWorlds().getFirst().getSpawnLocation();}
    boolean capture(Player p){return capture(p,null);}
    boolean capture(Player p,Fighter waiting) {
        if(in(p))return true;
        if(p.isDead()||p.isSleeping()||p.isInsideVehicle()||!p.getPassengers().isEmpty()){
            Ui.fail(p,"请先起身、下坐骑并离开载具");return false;
        }
        if(pending(p) && !restore(p))return false;
        if(Worlds.managed(p.getWorld())){Ui.fail(p,"请先返回主世界");return false;}
        if(!Ui.empty(p.getItemOnCursor())){Ui.fail(p,"请先放下鼠标上的物品");return false;}
        p.closeInventory();
        try {
            YamlConfiguration c=new YamlConfiguration();
            writePosition(c,"home",p.getLocation());
            writePosition(c,"compass",p.getCompassTarget());
            c.set("id",p.getUniqueId().toString());c.set("mode",p.getGameMode().name());
            c.set("contents",Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(p.getInventory().getContents())));
            c.set("slot",p.getInventory().getHeldItemSlot());
            c.set("xp",p.getExp());c.set("level",p.getLevel());c.set("total",p.getTotalExperience());
            c.set("food",p.getFoodLevel());c.set("sat",p.getSaturation());c.set("exhaustion",p.getExhaustion());
            c.set("health",p.getHealth());c.set("absorb",p.getAbsorptionAmount());
            c.set("glow",p.isGlowing());c.set("invisible",p.isInvisible());c.set("invulnerable",p.isInvulnerable());
            c.set("fly",p.getAllowFlight());c.set("flying",p.isFlying());c.set("walkSpeed",p.getWalkSpeed());c.set("flySpeed",p.getFlySpeed());
            c.set("fire",p.getFireTicks());c.set("freeze",p.getFreezeTicks());c.set("air",p.getRemainingAir());
            c.set("arrows",p.getArrowsInBody());c.set("effects",new ArrayList<>(p.getActivePotionEffects()));
            c.set("collidable",p.isCollidable());c.set("noDamageMax",p.getMaximumNoDamageTicks());
            c.set("pearl",p.getCooldown(Material.ENDER_PEARL));
            Records.write(file(p),c.saveToString());
            // Retain the pre-queue board for restoration without showing it between queue and play.
            Scoreboard original=waiting==null?p.getScoreboard():waiting.hostBoard(p);
            active.put(p.getUniqueId(),new Session(c,original,new Ui.Panel(),p.getWorldBorder()));
            return true;
        } catch(Exception e) {
            plugin.getLogger().log(Level.SEVERE,"未能保存进场前的玩家状态 "+p.getName(),e);
            Ui.say(p,"§c背包快照未能写入，已取消进入。");return false;
        }
    }
    static void clean(Player p,GameMode mode) {
        p.setWorldBorder(null);
        var reach=p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        if(reach!=null)reach.removeModifier(SpiritRoom.REACH);
        p.closeInventory();p.setItemOnCursor(null);p.clearActiveItem();
        if(p.getGameMode()==GameMode.SPECTATOR)p.setSpectatorTarget(null);
        p.getInventory().clear();p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setItemInOffHand(null);p.getInventory().setHeldItemSlot(0);
        p.clearActivePotionEffects();p.setInvisible(false);
        p.setGlowing(false);p.setInvulnerable(false);p.setFallDistance(0);
        // Only live fighters can be hit by projectiles. Team rules and the
        // collision listener handle pushing separately, including on respawn.
        p.setCollidable(mode==GameMode.SURVIVAL);
        p.setFireTicks(0);p.setFreezeTicks(0);p.setRemainingAir(p.getMaximumAir());p.setArrowsInBody(0,false);
        p.setGameMode(mode);p.setWalkSpeed(.2f);p.setFlySpeed(.1f);
        if(mode!=GameMode.SPECTATOR){p.setFlying(false);p.setAllowFlight(false);}
        p.setFoodLevel(20);p.setSaturation(10);p.setExhaustion(0);
        p.setExp(0);p.setLevel(0);p.setTotalExperience(0);
        p.setAbsorptionAmount(0);p.setHealth(maxHealth(p));p.setMaximumNoDamageTicks(20);p.setNoDamageTicks(0);
        p.setCooldown(Material.ENDER_PEARL,0);p.setVelocity(new Vector());
    }
    boolean restore(Player p) {
        return restore(p,null);
    }
    boolean restore(Player p,Location destination) {
        Session s=active.get(p.getUniqueId());
        if(s==null&&!pending(p))return true;
        try {
            YamlConfiguration c;
            if(s!=null)c=s.data;
            else {c=new YamlConfiguration();c.load(file(p).toFile());}
            if(!p.getUniqueId().toString().equals(c.getString("id")))throw new IOException("快照标识不符");
            var inv=ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(Objects.requireNonNull(c.getString("contents"))));
            var previous=GameMode.valueOf(c.getString("mode","SURVIVAL"));
            var home=destination==null?location(c,"home"):destination;
            if(home==null)home=fallback();
            p.closeInventory();
            if(p.getGameMode()==GameMode.SPECTATOR)p.setSpectatorTarget(null);
            if(!warp(p,home))throw new IOException("原位置传送被拦截");
            clean(p,previous);
            if(s!=null&&s.border!=null)p.setWorldBorder(s.border);
            p.getInventory().setContents(inv);
            p.getInventory().setHeldItemSlot(c.getInt("slot"));
            for(Object v:c.getList("effects",List.of()))if(v instanceof PotionEffect effect)p.addPotionEffect(effect);
            p.setWalkSpeed((float)c.getDouble("walkSpeed",.2));p.setFlySpeed((float)c.getDouble("flySpeed",.1));
            p.setAllowFlight(c.getBoolean("fly"));p.setFlying(p.getAllowFlight()&&c.getBoolean("flying"));
            p.setInvulnerable(c.getBoolean("invulnerable"));p.setGlowing(c.getBoolean("glow"));p.setInvisible(c.getBoolean("invisible"));
            p.setFoodLevel(c.getInt("food"));p.setSaturation((float)c.getDouble("sat"));p.setExhaustion((float)c.getDouble("exhaustion"));
            p.setLevel(c.getInt("level"));p.setExp((float)c.getDouble("xp"));p.setTotalExperience(c.getInt("total"));
            p.setHealth(Math.max(.01,Math.min(maxHealth(p),c.getDouble("health",20))));
            p.setAbsorptionAmount(c.getDouble("absorb"));
            p.setRemainingAir(c.getInt("air",300));p.setFreezeTicks(c.getInt("freeze"));p.setFireTicks(c.getInt("fire"));
            p.setArrowsInBody(c.getInt("arrows"),false);p.setCollidable(c.getBoolean("collidable",true));
            p.setMaximumNoDamageTicks(c.getInt("noDamageMax",20));p.setCooldown(Material.ENDER_PEARL,c.getInt("pearl"));
            Location compass=location(c,"compass");if(compass!=null)p.setCompassTarget(compass);
            p.setScoreboard(s==null?Bukkit.getScoreboardManager().getMainScoreboard():s.original);
            p.clearTitle();Ui.bar(p,"");
            active.remove(p.getUniqueId());p.updateInventory();
            p.saveData();
            Files.deleteIfExists(file(p));
            return true;
        } catch(Exception e) {
            plugin.getLogger().log(Level.SEVERE,"返回失败，已保留背包快照 "+p.getName(),e);
            Ui.say(p,"§c未能完整恢复状态，已保留快照。请联系管理员检查。");
            return false;
        }
    }
    void disconnected(Player p){active.remove(p.getUniqueId());}
}
