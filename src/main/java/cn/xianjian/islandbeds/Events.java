package cn.xianjian.islandbeds;

import io.papermc.paper.event.entity.EntityCollideWithEntityEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.*;
import org.bukkit.potion.PotionEffectType;
import java.util.*;

final class Events implements Listener {
    private final IslandBeds plugin;
    private final Map<UUID,Integer> clicked=new HashMap<>();
    Events(IslandBeds plugin){this.plugin=plugin;}
    private Match game(Player p){
        Match g=plugin.match(p);return g!=null&&g.world==p.getWorld()?g:null;
    }
    private boolean active(Player p){Match m=game(p);return m!=null&&p.getGameMode()==GameMode.SURVIVAL&&m.canPlay(m.member(p));}
    private boolean managed(World w){return Worlds.managed(w);}
    @EventHandler public void join(PlayerJoinEvent e){
        Player p=e.getPlayer();plugin.later(()->plugin.arrival(p));
    }
    @EventHandler(priority=EventPriority.LOWEST) public void quit(PlayerQuitEvent e){
        clicked.remove(e.getPlayer().getUniqueId());plugin.quit(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e){
        Player p=e.getPlayer();
        if(plugin.sessions.moving(p))return;
        var a=e.getFrom();var b=e.getTo();
        if(b==null)return;
        if(!managed(a.getWorld())&&!managed(b.getWorld()))return;
        if(a.getWorld()!=b.getWorld() || !plugin.sessions.in(p)){e.setCancelled(true);return;}
        Match m=game(p);
        if(m==null){e.setCancelled(true);return;}
        if(e.getCause()==PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            if(!active(p)||b.getY()>m.map.ceiling()+2||b.getY()<m.map.voidY()||!m.map.inBounds(b)||!m.insideRing(b))
                e.setCancelled(true);
        }else if(e.getCause()!=PlayerTeleportEvent.TeleportCause.SPECTATE||p.getGameMode()!=GameMode.SPECTATOR)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void portal(PlayerPortalEvent e){
        if(managed(e.getFrom().getWorld())||managed(e.getTo().getWorld()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void command(PlayerCommandPreprocessEvent e){
        Player p=e.getPlayer();
        if(!plugin.sessions.in(p)&&!managed(p.getWorld()))return;
        String command=e.getMessage().substring(1).trim().split("\\s+",2)[0].toLowerCase(Locale.ROOT);
        if(command.startsWith("islandbeds:"))command=command.substring(11);
        if(Set.of("bw","bedwars","islandbeds").contains(command)||plugin.rules.allowed.contains(command))return;
        var custom=Bukkit.getPluginCommand(command);
        if(custom!=null&&custom.getPlugin().getName().equals("IslandVoice")&&custom.getName().equals("islandvoice"))return;
        e.setCancelled(true);Ui.say(p,"§7请先使用 §e/bw lobby §7退出本局并返回大厅。");
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void chat(AsyncChatEvent e) {
        UUID id=e.getPlayer().getUniqueId();
        Match m=plugin.current.get(id);
        if(m==null||m.phase==Match.Phase.WAITING)return;
        String msg=PlainTextComponentSerializer.plainText().serialize(e.message()).replace('§',' ');
        e.setCancelled(true);
        plugin.later(()->{
            if(plugin.current.get(id)!=m)return;
            Fighter f=m.roster.get(id);if(f==null)return;
            boolean all=msg.startsWith("!")||msg.startsWith("！");
            boolean spectator=f.out&&m.phase==Match.Phase.RUNNING;
            String content=all?msg.substring(1).strip():msg;
            if(content.isEmpty())return;
            boolean local=!spectator&&!all&&m.phase==Match.Phase.RUNNING;
            String prefix=spectator?"§8[旁观] ":local?"§b[队伍] ":"§6[全场] ";
            var line=Ui.c(prefix+f.display()+" §8» §f"+content);
            m.forPlayers(to->{
                var a=m.member(to);
                if(spectator&&!a.out || local&&a.team!=f.team)return;
                to.sendMessage(line);
            });
        });
    }
    @EventHandler public void finishTick(com.destroystokyo.paper.event.server.ServerTickEndEvent e){
        for(Match g:plugin.games){
            g.fun.masks.finishTick();
            for(var t:g.teams.values())t.vault.settle();
        }
    }
    @EventHandler public void input(PlayerInputEvent e){
        if(!WoolMasks.moving(e.getInput()))return;
        var p=e.getPlayer();var g=game(p);
        if(g!=null)g.fun.masks.end(g.member(p),"移动解除了伪装");
    }
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){
        Player p=e.getPlayer();if(!managed(p.getWorld())||e instanceof PlayerTeleportEvent)return;
        Match m=game(p);var dest=e.getTo();
        if(m!=null&&e.hasChangedPosition())m.fun.masks.move(m.member(p),e);
        if(m!=null&&m.spirits.duels.move(e,m.member(p)))return;
        if(m!=null&&m.spirits.playing(m.member(p))){
            if(e.hasChangedPosition()){
                var perch=m.spirits.room(m.member(p)).perch.clone();
                perch.setPitch(dest.getPitch());perch.setYaw(dest.getYaw());e.setTo(perch);
            }
            return;
        }
        if(!e.hasChangedBlock())return;
        if(m==null)return;
        if(m.phase==Match.Phase.WAITING){
            if(dest.getY()<m.map.waitingY()-2||Math.abs(dest.getX())>13||Math.abs(dest.getZ())>13)e.setTo(m.map.waiting(m.world));
        }else if((p.getGameMode()==GameMode.SPECTATOR||m.spirits.observing(m.member(p)))&&
            (dest.getY()<m.map.voidY()-4||dest.getY()>m.map.ceiling()+45||!m.map.inBounds(dest))){
            var f=m.member(p);if(f.team!=null)e.setTo(f.team.base.start(m.world).add(0,2,0));
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void entityClick(PlayerInteractEntityEvent e){
        var p=e.getPlayer();
        if(plugin.entrance.owns(e.getRightClicked())){
            e.setCancelled(true);
            if(e.getHand()!=EquipmentSlot.HAND||!plugin.entrance.gate(e.getRightClicked())||plugin.match(p)!=null)return;
            int now=Bukkit.getCurrentTick();
            if(clicked.getOrDefault(p.getUniqueId(),-100)+3>now)return;
            clicked.put(p.getUniqueId(),now);
            plugin.later(()->{
                if(p.isOnline()&&plugin.match(p)==null&&p.getWorld()==plugin.entrance.world()&&plugin.entrance.gate(e.getRightClicked())&&
                    p.getLocation().distanceSquared(e.getRightClicked().getLocation())<=32)plugin.join(p);
            });
            return;
        }
        if(!managed(p.getWorld()))return;
        e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND||!plugin.sessions.in(p))return;
        int now=Bukkit.getCurrentTick();
        if(clicked.getOrDefault(p.getUniqueId(),-100)+3>now)return;
        clicked.put(p.getUniqueId(),now);
        Match g=game(p);
        if(g!=null&&g.spirits.rightClick(p,g.member(p)))return;
        String kind=Ui.kind(e.getRightClicked());
        if(g!=null&&kind.equals("delivery")){g.fun.courier.flights.interact(p,e.getRightClicked());return;}
        if(g!=null&&active(p)&&!kind.equals("items")&&!kind.equals("upgrades")&&g.tasks.use(p))return;
        if(!Set.of("items","upgrades").contains(kind))return;
        if(e.getRightClicked()==null||p.getLocation().distanceSquared(e.getRightClicked().getLocation())>32)return;
        if(active(p))plugin.shop.open(game(p),p,kind.equals("upgrades"));
    }
    @EventHandler(priority=EventPriority.HIGHEST)public void atEntity(PlayerInteractAtEntityEvent e){entityClick(e);}
    @EventHandler public void ghostAttack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e){
        if(plugin.entrance.owns(e.getAttacked())){e.setCancelled(true);return;}
        Player p=e.getPlayer();if(!managed(p.getWorld()))return;
        Match g=game(p);
        if(g!=null&&e.getAttacked() instanceof Player opponent&&g.spirits.duels.canHit(p,opponent))return;
        if(!active(p)||e.getAttacked() instanceof Player other&&!active(other)){e.setCancelled(true);return;}
        if(TaskKit.loan(p.getInventory().getItemInMainHand())){e.setCancelled(true);return;}
        Entity target=e.getAttacked();
        g.fun.attack(g.member(p));
        if("double".equals(Ui.kind(target))){
            e.setCancelled(true);
            if(inReach(p,target)&&g.fun.copies.strike(target,g.member(p)))p.resetCooldown();
            return;
        }
        boolean turret=(target instanceof CopperGolem||target instanceof Interaction)&&"turret".equals(Ui.kind(target));
        boolean axe=Gear.executionAxe(p.getInventory().getItemInMainHand());
        if(!turret&&!axe)return;
        // Interaction consumes its vanilla attack before Paper raises this event.
        if(!turret&&(e.isCancelled()||!e.willAttack()))return;
        e.setCancelled(true);
        if(!target.isValid()||target.getWorld()!=g.world||!inReach(p,target))return;
        Fighter f=g.member(p);
        if(turret){
            if(!g.powers.turrets.attack(p,f,target,axe))return;
        }else if(target instanceof Player other){
            Fighter victim=g.member(other);
            if(!g.canPlay(victim)||victim.team==f.team)return;
            if(victim.protectedNow(g.age)){Ui.fail(p,"对方有重生保护，未消耗秒人斧");return;}
            useExecutionAxe(p);
            g.hit(victim,f);
            g.death(victim,f,false,"被秒人斧击败");
            return;
        }else if(!g.powers.executeGuard(target,f))return;
        if(axe)useExecutionAxe(p);
        else p.resetCooldown();
    }
    private static boolean inReach(Player p,Entity target){
        var eye=p.getEyeLocation();
        var box=target.getBoundingBox();
        var reach=p.getAttribute(org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE);
        double limit=reach==null?3:reach.getValue();
        double dx=eye.getX()-Math.clamp(eye.getX(),box.getMinX(),box.getMaxX());
        double dy=eye.getY()-Math.clamp(eye.getY(),box.getMinY(),box.getMaxY());
        double dz=eye.getZ()-Math.clamp(eye.getZ(),box.getMinZ(),box.getMaxZ());
        return dx*dx+dy*dy+dz*dz<=limit*limit&&p.hasLineOfSight(target);
    }
    private static void useExecutionAxe(Player p){
        p.getInventory().setItemInMainHand(null);
        p.resetCooldown();
        p.getWorld().playSound(p.getLocation(),Sound.ENTITY_ITEM_BREAK,.78f,.92f);
        p.getWorld().spawnParticle(Particle.CRIT,p.getEyeLocation(),8,.22,.15,.22,.12);
    }
    // Suppress body pushing only. Disabling collidability also makes live players
    // invisible to Paper's native projectile hit test.
    @EventHandler(ignoreCancelled=true)
    public void playerCollision(EntityCollideWithEntityEvent e){
        var pair=e.getEntities();
        if(pair.getFirst() instanceof Player p && pair.getLast() instanceof Player && managed(p.getWorld()))
            e.setCancelled(true);
    }
    @EventHandler public void observerFlight(PlayerToggleFlightEvent e){
        var p=e.getPlayer();var g=game(p);
        if(g!=null&&!e.isFlying()&&g.spirits.observing(g.member(p)))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void held(PlayerItemHeldEvent e){
        Player p=e.getPlayer();if(!managed(p.getWorld())||!active(p))return;
        Match m=game(p);Fighter f=m.member(p);
        m.tasks.interrupt(p);
        if(f.readingScroll()&&e.getNewSlot()!=f.scrollSlot)m.bases.cancel(f,"切换了手持物品");
        ItemStack item=p.getInventory().getItem(e.getNewSlot());
        if(Ui.empty(item)||!Gear.wool(item.getType()))return;
        f.bridgeTip(p,m.rules);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e){
        var p=e.getPlayer();if(!managed(p.getWorld()))return;
        if(e.getAction()==Action.PHYSICAL||e.getHand()==EquipmentSlot.OFF_HAND){e.setCancelled(true);return;}
        var m=game(p);
        if(!active(p)){
            e.setCancelled(true);
            if(m!=null&&m.phase==Match.Phase.RUNNING)m.spirits.interact(e,p,m.member(p));
            return;
        }
        var f=m.member(p);
        if(e.getAction().isLeftClick()){
            m.fun.attack(f);
            if(e.getClickedBlock()!=null&&m.fun.masks.dig(f,e.getClickedBlock())){
                e.setCancelled(true);return;
            }
        }
        if(TaskKit.loan(p.getInventory().getItemInMainHand())){
            e.setCancelled(true);
            if(e.getAction().isRightClick()){
                if(f.recallStart!=null)m.bases.cancel(f,"使用了任务道具");
                m.tasks.use(p);
            }
            return;
        }
        if(f.recallStart!=null&&e.getAction().isLeftClick())m.bases.cancel(f,"挥动手中物品");
        if(e.getAction().isLeftClick() && Gear.wool(p.getInventory().getItemInMainHand().getType())){
            // Paper can report both a swing and the start of a dig for a single click.
            if(m.age-f.lastToggle>=4){
                f.lastToggle=m.age;
                f.quickBridge=!f.quickBridge;
                f.bridgeTip(p,m.rules);
                Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_HAT,f.quickBridge?1.7f:.72f);
                m.panel(p);
            }
            return;
        }
        if(!e.getAction().isRightClick())return;
        String kind=Ui.kind(p.getInventory().getItemInMainHand());
        if("home-star".equals(kind)||"recall-scroll".equals(kind)){
            e.setCancelled(true);
            m.bases.request(p,f);return;
        }
        if(f.recallStart!=null)m.bases.cancel(f,"使用了其他物品");
        Block b=e.getClickedBlock();
        if(b!=null) {
            if((!p.isSneaking()||Ui.empty(e.getItem())&&b.getType()==Material.CHEST)&&m.openVault(p,f,b)){e.setCancelled(true);return;}
            // Secondary use already bypasses the bed GUI. DENY on Paper 26.2
            // returns before vanilla BlockItem placement, even while sneaking.
            boolean bed=m.bedAt(b)!=null;
            boolean cover=bed && p.isSneaking() && Powers.buildingBlock(e.getMaterial());
            if(!cover && (bed || b.getType()==Material.CAKE ||
                    b.getType().asBlockType()!=null&&b.getType().asBlockType().isInteractable()))
                e.setUseInteractedBlock(Event.Result.DENY);
        }
        var item=e.getItem();if(Ui.empty(item))return;
        if(m.powers.special(p,f,Ui.kind(item),b,e.getBlockFace())){e.setCancelled(true);return;}
        Material mat=item.getType();
        if(mat==Material.BUCKET||mat==Material.GLASS_BOTTLE||mat==Material.SHEARS||Gear.chopping(mat))
            e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void consume(PlayerItemConsumeEvent e){
        Player p=e.getPlayer();if(!managed(p.getWorld()))return;
        if(!active(p)){e.setCancelled(true);return;}
        Match g=game(p);Fighter f=g.member(p);
        String kind=Ui.kind(e.getItem());
        if(kind.equals("milk")){
            e.setCancelled(true);p.getInventory().setItem(e.getHand(),null);f.milkUntil=g.age+600;
            Ui.ok(p,"30 秒内不会触发敌方陷阱");return;
        }
        if(e.getItem().getType()==Material.POTION){
            e.setReplacement(new ItemStack(Material.AIR));
            if(kind.equals("invisible"))plugin.later(()->{
                if(g.canPlay(f)&&p.hasPotionEffect(PotionEffectType.INVISIBILITY))Gear.disguise(g,f,false);
            });
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void place(BlockPlaceEvent e){
        Block b=e.getBlockPlaced();if(!managed(b.getWorld()))return;
        var p=e.getPlayer();Match g=game(p);
        if(!active(p)||TaskKit.loan(e.getItemInHand())||!e.canBuild()|| !g.powers.canPlace(b,b.getType(),p) ||
            (!e.getBlockReplacedState().getType().isAir() && !g.powers.water.contains(b))){
            e.setCancelled(true);return;
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void placed(BlockPlaceEvent e){
        Block b=e.getBlockPlaced();Player p=e.getPlayer();
        if(!managed(b.getWorld())||!e.canBuild()||!active(p))return;
        Match g=game(p);Fighter f=g.member(p);
        g.powers.placed(b,f);
        if(!f.quickBridge||e.getHand()!=EquipmentSlot.HAND||!Gear.wool(b.getType()))return;
        BlockFace face=e.getBlockAgainst().getFace(b);
        if(face==null||!face.isCartesian())return;
        Material wool=b.getType();
        // Finish after vanilla has accepted the first block and charged it exactly once.
        plugin.later(()->{
            if(!p.isOnline()||game(p)!=g||!g.canPlay(f))return;
            g.powers.extendWool(p,b,face,wool);
        });
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void destroy(BlockBreakEvent e) {
        var b=e.getBlock();if(!managed(b.getWorld()))return;
        Player p=e.getPlayer();Match g=game(p);
        if(!active(p)){e.setCancelled(true);return;}
        if(g.fun.masks.dig(g.member(p),b)){e.setCancelled(true);return;}
        if(Gear.executionAxe(p.getInventory().getItemInMainHand())||TaskKit.loan(p.getInventory().getItemInMainHand())){e.setCancelled(true);return;}
        Fighter f=g.member(p);Squad t=g.bedAt(b);
        if(t!=null){
            e.setCancelled(true);
            if(t==f.team){Ui.fail(p,"不能破坏自己队伍的床");return;}
            g.destroy(t,f);return;
        }
        e.setExpToDrop(0);e.setDropItems(false);
        if(!g.powers.breakBuilt(p,b))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void damageBlock(BlockDamageEvent e) {
        if(!managed(e.getBlock().getWorld()))return;
        Match m=game(e.getPlayer());
        if(!active(e.getPlayer())){e.setCancelled(true);return;}
        if(m.fun.masks.dig(m.member(e.getPlayer()),e.getBlock())){e.setCancelled(true);return;}
        if(TaskKit.loan(e.getItemInHand())){e.setCancelled(true);return;}
        if(Gear.executionAxe(e.getItemInHand())){
            e.setCancelled(true);Ui.bar(e.getPlayer(),"§e秒人斧用于近战，请切换工具拆方块");return;
        }
        Squad t=m.bedAt(e.getBlock());
        if(t!=null&&t.bed.remaining(m.age)>0){
            e.setCancelled(true);
            Ui.bar(e.getPlayer(),"§b床处于保护中，还剩 "+Rules.time(t.bed.remaining(m.age)));return;
        }
        if(t==null&&!m.powers.placed.contains(e.getBlock()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)public void water(PlayerBucketEmptyEvent e){
        if(!managed(e.getPlayer().getWorld()))return;
        Match g=game(e.getPlayer());
        if(!active(e.getPlayer())||e.getBucket()!=Material.WATER_BUCKET||!g.powers.canPour(e.getBlock())){e.setCancelled(true);return;}
        g.powers.water.add(e.getBlock());e.setItemStack(new ItemStack(Material.AIR));
    }
    @EventHandler public void fill(PlayerBucketFillEvent e){if(managed(e.getPlayer().getWorld()))e.setCancelled(true);}
    // The arena removes only water placed in this match, never decorative map water.
    @EventHandler public void sponge(SpongeAbsorbEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true)public void flow(BlockFromToEvent e){
        if(!managed(e.getBlock().getWorld()))return;
        Match g=plugin.world(e.getBlock().getWorld());
        if(g==null||!g.powers.flow(e.getBlock(),e.getToBlock()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)public void physics(BlockPhysicsEvent e){
        if(!managed(e.getBlock().getWorld()))return;
        Match g=plugin.world(e.getBlock().getWorld());
        if(g==null||!g.powers.placed.contains(e.getBlock())&&!g.powers.water.contains(e.getBlock()))e.setCancelled(true);
    }
    @EventHandler public void physicsChange(EntityChangeBlockEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void fire(BlockIgniteEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void spread(BlockSpreadEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void decay(LeavesDecayEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void burn(BlockBurnEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void fade(BlockFadeEvent e){if(managed(e.getBlock().getWorld())&&e.getBlock().getType()!=Material.WATER)e.setCancelled(true);}
    @EventHandler public void grow(BlockGrowEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void weather(WeatherChangeEvent e){if(managed(e.getWorld())&&e.toWeatherState())e.setCancelled(true);}
    @EventHandler public void natural(CreatureSpawnEvent e){
        if(managed(e.getLocation().getWorld())&&e.getSpawnReason()!=CreatureSpawnEvent.SpawnReason.CUSTOM)e.setCancelled(true);
    }

    // Do not accept a creative inventory packet between the mode change and the next tick.
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void inventory(InventoryClickEvent e) {
        if(e instanceof InventoryCreativeEvent&&managed(e.getWhoClicked().getWorld())){e.setCancelled(true);return;}
        if(e.getView().getTopInventory().getHolder() instanceof Deliveries.Inbox mail){mail.click(e);return;}
        if(e.getView().getTopInventory().getHolder() instanceof Courier.Menu courier){courier.click(e);return;}
        if(e.getView().getTopInventory().getHolder() instanceof TaskMenu tasks){tasks.click(e);return;}
        if(managed(e.getWhoClicked().getWorld())&&(TaskKit.loan(e.getCurrentItem())||TaskKit.loan(e.getCursor())||
            e.getHotbarButton()>=0&&TaskKit.loan(e.getWhoClicked().getInventory().getItem(e.getHotbarButton())))){
            e.setCancelled(true);return;
        }
        if(e.getView().getTopInventory().getHolder() instanceof TeamVault.Index index){index.click(e);return;}
        if(e.getView().getTopInventory().getHolder() instanceof DuelInvites.Menu dm){
            dm.source.click(e,dm);return;
        }
        if(e.getView().getTopInventory().getHolder() instanceof SpiritGames.Menu sm){
            sm.source.click(e,sm);return;
        }
        if(e.getView().getTopInventory().getHolder() instanceof Shop.Menu menu){
            plugin.shop.click(e,menu);return;
        }
        if(!(e.getWhoClicked() instanceof Player p)||!managed(p.getWorld()))return;
        if(!active(p)){e.setCancelled(true);return;}
        Inventory top=e.getView().getTopInventory();int raw=e.getRawSlot();
        if(e.getClick()==ClickType.SWAP_OFFHAND){
            e.setCancelled(true);Match g=game(p);
            g.member(p).team.vault.next(g,p,top);return;
        }
        if(e.getSlotType()==InventoryType.SlotType.ARMOR ||
            e.getClick()==ClickType.DOUBLE_CLICK || e.getAction()==InventoryAction.COLLECT_TO_CURSOR ||
            e.getClickedInventory()==p.getInventory()&&e.getSlot()==40){
            e.setCancelled(true);return;
        }
        boolean craft=top.getType()==InventoryType.CRAFTING;
        boolean upper=raw>=0&&raw<top.getSize();
        if(craft&&upper){e.setCancelled(true);return;}
        boolean blocked=Gear.bound(e.getCurrentItem())||Gear.bound(e.getCursor())||
            (e.getHotbarButton()>=0&&Gear.bound(p.getInventory().getItem(e.getHotbarButton())));
        if(blocked && (upper||raw<0||(!craft&&e.isShiftClick())||e.getClick()==ClickType.DROP||e.getClick()==ClickType.CONTROL_DROP)){
            e.setCancelled(true);return;
        }
        Match g=game(p);
        g.member(p).team.vault.click(g,p,e);
    }
    private void watchVault(InventoryInteractEvent e){
        if(!(e.getWhoClicked() instanceof Player p)||!active(p))return;
        var f=game(p).member(p);
        f.team.vault.observe(e.getView().getTopInventory(),f.honours);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void vaultClick(InventoryClickEvent e){watchVault(e);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void vaultDrag(InventoryDragEvent e){watchVault(e);}
    @EventHandler(ignoreCancelled=true)public void open(InventoryOpenEvent e){
        if(!(e.getPlayer() instanceof Player p)||!managed(p.getWorld()))return;
        Inventory i=e.getInventory();Match g=game(p);
        if(g!=null&&i.getHolder() instanceof DuelInvites.Menu dm&&dm.source==g.spirits.duels.invites&&
            dm.owner.equals(p.getUniqueId())&&g.spirits.duels.free(g.member(p)))return;
        if(g!=null&&i.getHolder() instanceof SpiritGames.Menu sm&&sm.source==g.spirits&&
            sm.owner.equals(p.getUniqueId())&&g.spirits.allowed(g.member(p)))return;
        if(!active(p)){e.setCancelled(true);return;}
        if(i.getHolder() instanceof Deliveries.Inbox mail){if(!mail.valid(g,p))e.setCancelled(true);return;}
        if(i.getHolder() instanceof Courier.Menu menu){if(!menu.valid(g,p))e.setCancelled(true);return;}
        if(i.getHolder() instanceof TaskMenu menu){
            if(!g.tasks.valid(p,menu))e.setCancelled(true);
            return;
        }
        if(i.getHolder() instanceof Shop.Menu||i==g.member(p).personal||i.getType()==InventoryType.CRAFTING)return;
        var vault=g.member(p).team.vault;
        if(vault.owns(i))return;
        if(i.getHolder() instanceof TeamVault.Index index&&index.vault==vault&&index.game==g&&
            index.owner.equals(p.getUniqueId()))return;
        e.setCancelled(true);
    }
    @EventHandler public void drag(InventoryDragEvent e){
        if(!(e.getWhoClicked() instanceof Player p)||!managed(p.getWorld()))return;
        var top=e.getView().getTopInventory();
        if(active(p)&&game(p).member(p).team.vault.owns(top)&&e.getRawSlots().stream().anyMatch(TeamVault::header)){
            e.setCancelled(true);return;
        }
        if(top.getHolder() instanceof Deliveries.Inbox||top.getHolder() instanceof Courier.Menu||top.getHolder() instanceof TaskMenu||top.getHolder() instanceof Shop.Menu ||top.getHolder() instanceof TeamVault.Index|| !active(p)||Gear.bound(e.getOldCursor())||
            (top.getType()==InventoryType.CRAFTING&&e.getRawSlots().stream().anyMatch(i->i<9||i==45)))e.setCancelled(true);
    }
    @EventHandler public void swap(PlayerSwapHandItemsEvent e){if(managed(e.getPlayer().getWorld()))e.setCancelled(true);}
    @EventHandler public void drop(PlayerDropItemEvent e){
        Player p=e.getPlayer();if(!managed(p.getWorld()))return;
        if(!active(p)||Gear.bound(e.getItemDrop().getItemStack()))e.setCancelled(true);
        else {e.getItemDrop().setPersistent(false);refresh(p);}
    }
    @EventHandler(ignoreCancelled=true)public void pickup(EntityPickupItemEvent e){
        if(!managed(e.getEntity().getWorld()))return;
        if(!(e.getEntity() instanceof Player p)||!active(p)||Ui.kind(e.getItem()).equals("generator"))e.setCancelled(true);
        else refresh(p);
    }
    @EventHandler public void merge(ItemMergeEvent e){
        if(managed(e.getEntity().getWorld())&&(Ui.kind(e.getEntity()).equals("generator")||Ui.kind(e.getTarget()).equals("generator")))e.setCancelled(true);
    }
    private void refresh(Player p){
        Match g=game(p);if(g==null)return;
        plugin.later(()->{if(p.isOnline()&&game(p)==g&&active(p))Gear.refresh(p,g.member(p));});
    }
    @EventHandler public void close(InventoryCloseEvent e){
        if(e.getPlayer() instanceof Player p&&managed(p.getWorld())&&active(p)){
            game(p).member(p).team.vault.settle();
            refresh(p);
        }
    }
    @EventHandler public void hunger(FoodLevelChangeEvent e){if(managed(e.getEntity().getWorld()))e.setCancelled(true);}
    @EventHandler public void recipes(PlayerRecipeDiscoverEvent e){
        if(managed(e.getPlayer().getWorld()))e.setCancelled(true);
    }
    @EventHandler public void progress(com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent e){
        if(managed(e.getPlayer().getWorld()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGHEST)
    public void hurt(EntityDamageEvent e){
        if(plugin.entrance.owns(e.getEntity())){e.setCancelled(true);return;}
        Entity target=e.getEntity();World w=target.getWorld();if(!managed(w))return;
        Match g=plugin.world(w);
        if(g==null||g.phase!=Match.Phase.RUNNING){e.setCancelled(true);return;}
        Entity attacker=e instanceof EntityDamageByEntityEvent hit?hit.getDamager():null;
        if(attacker instanceof LargeFireball || attacker instanceof TNTPrimed){e.setCancelled(true);return;}
        Fighter owner=g.powers.owner(attacker);
        // Scale this particular melee roll once, before armor and the lethal-hit check.
        if(attacker instanceof IronGolem golem && owner!=null && e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK){
            // A new player can enter melee range between two target scans.
            if(!(target instanceof LivingEntity live)||!g.powers.permitTarget(attacker,live)){
                e.setCancelled(true);return;
            }
            e.setDamage(e.getDamage()*g.powers.guardMeleeMultiplier(golem));
        }
        if(!(target instanceof Player p)){
            if(g.fun.copies.strike(target,owner)){e.setCancelled(true);return;}
            if(Ui.kind(target).equals("guard")){
                Fighter creator=g.powers.owner(target);
                if(owner!=null&&creator!=null&&(owner.team==creator.team || (attacker instanceof Player&&!g.canPlay(owner))))e.setCancelled(true);
            }else if(!(target instanceof Item))e.setCancelled(true);
            else if("generator".equals(Ui.kind(target)))e.setCancelled(true);
            return;
        }
        Fighter f=g.member(p);
        if(g.spirits.duels.busy(f)){
            // Only a direct swing of the assigned stick gets the vanilla hit/knockback path.
            if(attacker instanceof Player source&&e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK&&
                g.spirits.duels.canHit(source,p))e.setDamage(0.0);
            else e.setCancelled(true);
            return;
        }
        if(!g.canPlay(f)||f.protectedNow(g.age)&&e.getCause()!=EntityDamageEvent.DamageCause.VOID){
            e.setCancelled(true);return;
        }
        if(e.getCause()==EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK){e.setCancelled(true);return;}
        if(attacker!=null) {
            if(owner==null || !g.canPlay(owner)&&attacker instanceof Player || owner.team==f.team && !(attacker instanceof EnderPearl)){
                e.setCancelled(true);return;
            }
            if(attacker instanceof Snowball || attacker instanceof Egg){e.setCancelled(true);return;}
            g.hit(f,owner);
        }
        if(e.getCause()==EntityDamageEvent.DamageCause.VOID&&g.fun.rescue(f)){e.setCancelled(true);return;}
        if(e.getFinalDamage()>0){g.fun.hurt(f);g.bases.cancel(f,"受到伤害");g.tasks.interrupt(p);}
        if(e.getCause()==EntityDamageEvent.DamageCause.VOID||e.getFinalDamage()>=p.getHealth()){
            e.setCancelled(true);g.death(f,owner,false,e.getCause()==EntityDamageEvent.DamageCause.VOID?"坠入虚空":"阵亡");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fallback(PlayerDeathEvent e){
        Player p=e.getEntity();if(!managed(p.getWorld()))return;
        e.setCancelled(true);e.setReviveHealth(Math.min(20,Sessions.maxHealth(p)));
        Match g=game(p);
        if(g!=null&&g.canPlay(g.member(p)))plugin.later(()->{if(game(p)==g)g.death(g.member(p),null,false,"阵亡");});
    }
    @EventHandler(ignoreCancelled=true)public void launch(ProjectileLaunchEvent e){
        if(e.getEntity().getShooter() instanceof Player p&&managed(p.getWorld())&&active(p)){
            var g=game(p);g.fun.attack(g.member(p));
        }
    }
    @EventHandler public void projectile(ProjectileHitEvent e){
        var pr=e.getEntity();if(!managed(pr.getWorld()))return;
        Match g=plugin.world(pr.getWorld());if(g==null){e.setCancelled(true);pr.remove();return;}
        if(e.getHitEntity() instanceof Player to&&(g.spirits.observing(g.member(to))||g.spirits.duels.busy(g.member(to)))){e.setCancelled(true);return;}
        if(Set.of("fireball","bridge","silverfish").contains(Ui.kind(pr))) {
            e.setCancelled(true);g.powers.impact(pr,pr.getLocation());
        }else if(pr instanceof Arrow&&e.getHitEntity() instanceof Player p) {
            var hit=g.member(p);var owner=g.powers.owner(pr);
            if(!g.canPlay(hit)||owner==null||owner.team==hit.team){e.setCancelled(true);pr.remove();}
        }else if(pr instanceof EnderPearl&&(g.phase!=Match.Phase.RUNNING||!g.canPlay(g.powers.owner(pr)))){
            e.setCancelled(true);pr.remove();
        }
    }
    @EventHandler public void prime(ExplosionPrimeEvent e){
        if(!managed(e.getEntity().getWorld()))return;
        e.setCancelled(true);
        Match g=plugin.world(e.getEntity().getWorld());if(g!=null)g.powers.explode(e.getEntity());
    }
    @EventHandler public void entityExplode(EntityExplodeEvent e){if(managed(e.getLocation().getWorld()))e.setCancelled(true);}
    @EventHandler public void blockExplode(BlockExplodeEvent e){if(managed(e.getBlock().getWorld()))e.setCancelled(true);}
    @EventHandler public void target(EntityTargetLivingEntityEvent e){
        World w=e.getEntity().getWorld();if(!managed(w)||e.getTarget()==null)return;
        Match g=plugin.world(w);if(g==null||!g.powers.permitTarget(e.getEntity(),e.getTarget()))e.setCancelled(true);
    }
}
