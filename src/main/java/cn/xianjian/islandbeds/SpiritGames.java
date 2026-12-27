package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;

/** Owns the memory platforms, final stand and shared redemption ledger of a single match. */
final class SpiritGames {
    static final int GEM=3, PLAYER=4, TEAM=12;
    static final int ROSTER_BUTTON=11, TEAM_BUTTON=13, GEM_BUTTON=15, BACK_BUTTON=40;
    final Match game;
    final Map<UUID,SpiritRoom> rooms=new HashMap<>();
    private final Map<UUID,Boolean> watching=new HashMap<>();
    final GhostDuels duels;
    SpiritGames(Match g){game=g;duels=new GhostDuels(this);}
    boolean allowed(Fighter f){
        return game.phase==Match.Phase.RUNNING&&f!=null&&f.out&&!f.left&&!f.offline&&f.team!=null&&!f.team.eliminated
            &&game.plugin.current.get(f.id)==game;
    }
    boolean canSingle(){return game.age<game.rules.events[5];}
    boolean canTeam(Squad t){return !t.teamRevived&&canSingle()&&!t.bed.standing();}
    boolean withBed(){return game.bedsOpen();}
    String unavailable(Squad t){
        if(t.teamRevived)return "§7全队复活机会已用";
        return canSingle()?"§e床仍在，破床后可兑换":"§7全队复活已关闭";
    }
    private boolean available(Fighter f){
        return f.out&&!f.left&&(f.offline?f.lease>game.age:game.plugin.current.get(f.id)==game);
    }
    int singles(Squad t){
        if(!canSingle())return 0;
        int n=0;
        for(var f:game.roster.values())if(f.team==t&&available(f)&&!f.singleRevival)n++;
        return n;
    }
    boolean hasChance(Squad t){
        if(t.eliminated)return false;
        if(game.remaining(t)>0)return true;
        // A repaired bed can coexist with ghosts. A temporarily blocked team purchase
        // is still a future chance if the last survivor leaves before the bed falls.
        for(var f:game.roster.values())if(f.team==t&&available(f)&&canSingle()&&(!f.singleRevival||!t.teamRevived))return true;
        return false;
    }
    SpiritRoom room(Fighter f){return f==null?null:rooms.get(f.id);}
    boolean playing(Fighter f){var room=room(f);return room!=null&&room.present;}
    boolean observing(Fighter f){return f!=null&&watching.containsKey(f.id);}
    static ItemStack exchangeItem(){
        return Ui.tag(Ui.icon(Material.ENDER_CHEST,"§d§l亡灵交易所","§f右键打开本队的交易所",
            "§7复活队伍成员、复活床，或给予队友绿宝石","§7本队阵亡玩家共享灵能"),"spirits");
    }
    private void stopObserving(Player p,Fighter f){
        Boolean visible=watching.remove(f.id);
        if(visible!=null&&p!=null){
            p.setVisibleByDefault(visible);
            p.setInvisible(false);p.setInvulnerable(false);
            p.setFlying(false);p.setAllowFlight(false);
        }
    }
    void enter(Player p,Fighter f){
        if(duels.busy(f)){Ui.fail(p,"请先结束本次决斗");return;}
        if(!allowed(f)){Ui.fail(p,"无床阵亡后才能参加记忆赛");return;}
        stopObserving(p,f);
        var room=rooms.computeIfAbsent(f.id,id->new SpiritRoom(game,f));
        room.enter(p);
        game.panel(p);
    }
    void leave(Player p,Fighter f){
        duels.leave(f);pause(p,f);
    }
    void pause(Player p,Fighter f){
        stopObserving(p,f);
        var r=room(f);if(r!=null)r.leave(p);
        if(p!=null){
            var holder=p.getOpenInventory().getTopInventory().getHolder();
            if(holder instanceof Menu||holder instanceof DuelInvites.Menu)p.closeInventory();
        }
    }
    void observe(Player p,Fighter f,boolean ended){
        if(duels.busy(f))return;
        pause(p,f);
        // Vanilla spectator mode consumes the number keys. Hidden flight keeps slot 6
        // usable even when a team has no remaining chance of revival.
        Sessions.clean(p,GameMode.ADVENTURE);
        watching.put(f.id,p.isVisibleByDefault());
        p.setVisibleByDefault(false);p.setInvisible(true);p.setInvulnerable(true);
        p.setAllowFlight(true);p.setFlying(true);
        var inv=p.getInventory();
        inv.setItem(5,DuelInvites.item());
        if(ended)inv.setHeldItemSlot(5);
        else{
            inv.setItem(6,Ui.tag(Ui.icon(Material.WRITABLE_BOOK,"§e返回记忆赛","§7右键返回场地，重新出题"),"back-puzzle"));
            inv.setItem(8,exchangeItem());inv.setHeldItemSlot(8);
        }
        game.plugin.sessions.warp(p,f.team.base.start(game.world).add(0,3,0));
        if(ended)Ui.say(p,"§7本队已淘汰。右键第 6 格仍可参加亡灵决斗，只娱乐、不计分。");
        else Ui.say(p,"§7旁观中。第 6 格决斗，第 7 格返回记忆赛，第 9 格打开§d亡灵交易所§7。");
        game.panel(p);
    }
    void clear(){
        duels.clear();
        for(UUID id:List.copyOf(watching.keySet())){
            var f=game.roster.get(id);stopObserving(f.online(),f);
        }
        for(var r:rooms.values())if(r.present)r.leave(r.f.online());
        rooms.clear();
    }
    void tick(){
        if(game.phase!=Match.Phase.RUNNING)return;
        duels.tick();
        for(var r:rooms.values()){
            var f=r.f;
            if(!allowed(f))continue;
            var p=f.online();if(p==null)continue;
            if(r.present)r.tick(p);
            if(game.age%10==0)refresh(p);
        }
    }
    boolean inLastStand(Squad t){
        if(!hasChance(t))return false;
        if(game.remaining(t)>0){t.waitingForRevival=false;return true;}
        if(!t.waitingForRevival){
            t.waitingForRevival=true;
            game.say(t.side.name+" §e全员阵亡，可通过记忆赛和圆环决斗争取返场。");
            game.teamMessage(t,"§d共享灵能 §f· 场上仅剩一队时立即结算。"+(singles(t)>0?"4 点复活一人。":"")+
                (canTeam(t)?(withBed()?"12 点恢复一心床和全队，每队限一次。":"12 点复活全队，不恢复床。"):""));
        }
        return true;
    }
    void eliminate(Squad t){
        t.waitingForRevival=false;
        for(var f:game.roster.values())if(f.team==t&&f.out&&!f.left){
            var p=f.online();
            if(p!=null&&game.plugin.current.get(f.id)==game)observe(p,f,true);
            if(f.offline)game.plugin.reserved.remove(f.id,game);
        }
    }
    boolean draw(Player p,Fighter f,Ui.Panel view){
        if(duels.draw(p,f,view))return true;
        if(!playing(f)||game.phase!=Match.Phase.RUNNING)return false;
        var r=room(f);var t=f.team;
        String activity=r.next>0?"§e下一题准备中":r.preview?"§e观察 "+MemoryRound.seconds(r.round.observeUntil-game.age)+"s":
            "§b复原 "+MemoryRound.seconds(r.round.deadline-game.age)+"s §f"+r.round.spent()+"/16";
        String teamOffer=canTeam(t)?(withBed()?"§d12 §f复床和全队":"§d12 §f只复活全队"):
            t.teamRevived?"§7全队机会已用":!canSingle()?"§7全队复活关闭":"§7破床后可复床";
        view.round(p,false,t.side.name+" §f羊毛记忆赛",
            t.waitingForRevival?"§e仅剩一队即结算":"§7队友在场 §a"+game.remaining(t)+" 人",
            activity,"§d共享灵能 §f"+t.energy,Ui.RULE,
            "§f1～4 §7选色","§f右键填色 §7左键撤回","§b6 决斗 §f7 面板","§f8 旁观 §d9 交易所",
            "§d"+GEM+" §a绿宝石 ×1",canSingle()?"§d4 §f复活一人":"§7单人复活关闭",teamOffer,
            !canSingle()?"§e仍可换绿宝石":f.singleRevival?"§7个人机会已用":"§a可复活自己");
        return true;
    }
    /** Keep each candidate in the same cell for the life of the open menu. A second
     * teammate's delayed click must never buy a different player after a refresh. */
    static final class RevivalChoices {
        private final List<UUID> people=new ArrayList<>(4);
        int slotFor(UUID player){
            if(!people.contains(player))people.add(player);
            return 20+people.indexOf(player);
        }
        UUID targetAt(int slot){
            return slot>=20&&slot<20+people.size()?people.get(slot-20):null;
        }
    }
    enum Page {
        PUZZLE(54,"§8记忆赛   §5◆   4 × 4"),
        EXCHANGE(27,"§5亡灵交易所"),
        PLAYERS(45,"§5复活队伍成员   §8本队阵亡名单");
        final int size;
        final String title;
        Page(int size,String title){this.size=size;this.title=title;}
    }
    static final class Menu implements InventoryHolder {
        final UUID owner;
        final SpiritGames source;
        final Page page;
        final Inventory inv;
        final RevivalChoices choices=new RevivalChoices();
        Menu(SpiritGames source,Fighter f,Page page){
            owner=f.id;this.source=source;this.page=page;
            inv=Bukkit.createInventory(this,page.size,Ui.c(page.title));
        }
        public Inventory getInventory(){return inv;}
    }
    void open(Player p,Fighter f,boolean puzzle){
        show(p,f,puzzle?Page.PUZZLE:Page.EXCHANGE);
    }
    private void show(Player p,Fighter f,Page page){
        if(duels.busy(f)){Ui.fail(p,"请先结束本次决斗");return;}
        if(!allowed(f)){Ui.fail(p,"请在无床阵亡后、队伍淘汰前使用");return;}
        if(page==Page.PUZZLE&&!playing(f))enter(p,f);
        var m=new Menu(this,f,page);
        render(m,f);p.openInventory(m.inv);
    }
    private void laterOpen(Player p,Fighter f,boolean puzzle){
        game.plugin.later(()->{if(p.isOnline()&&allowed(f))open(p,f,puzzle);});
    }
    void refresh(Player p){
        if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m&&m.source==this){
            var f=game.member(p);if(allowed(f))render(m,f);
        }
    }
    void updateTeam(Squad team){
        game.forPlayers(p->{if(game.member(p).team==team){refresh(p);game.panel(p);}});
    }
    private int tileCell(int i){return 10+(i/4)*9+(i%4);}
    private void render(Menu menu,Fighter f){
        var inv=menu.inv;var t=f.team;
        inv.clear();
        if(menu.page==Page.PUZZLE){
            var r=room(f);
            if(r==null||!r.present)return;
            String title=r.next>0?"§a准备下一题":r.preview?"§e观察 "+MemoryRound.seconds(r.round.observeUntil-game.age)+" 秒":
                "§b复原 "+MemoryRound.seconds(r.round.deadline-game.age)+" 秒";
            inv.setItem(4,Ui.icon(Material.CLOCK,title,"§7左侧 4×4 是场地图案，右侧选颜色","§7左键填色，右键撤回，限时内可以修改",
                t.waitingForRevival?"§e场上仅剩一队即结算":"§7全队共享 "+t.energy+" 点灵能"));
            for(int i=0;i<16;i++){
                int color=r.next>0?-1:r.preview?r.round.target[i]:r.round.tiles[i];
                var tile=color<0?Ui.icon(Material.GRAY_CONCRETE,"§7空格"):Ui.icon(SpiritRoom.WOOL[color],SpiritRoom.COLORS[color]+"色羊毛");
                inv.setItem(tileCell(i),tile);
            }
            for(int c=0;c<4;c++){
                int n=r.next>0?0:r.round.stock[c];
                var stack=Ui.icon(n>0?SpiritRoom.WOOL[c]:Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    SpiritRoom.COLORS[c]+"色羊毛 §f× "+n,r.palette==c?"§a正在使用":"§7点击选中");
                stack.setAmount(Math.max(1,n));
                if(c==r.palette)inv.setItem(15+c*9,Ui.icon(Material.SPECTRAL_ARROW,"§e已选 "+SpiritRoom.COLORS[c]+"色"));
                inv.setItem(16+c*9,stack);
            }
            inv.setItem(49,exchangeItem());
            return;
        }
        int last=inv.getSize()-9;
        var glass=Ui.icon(Material.PURPLE_STAINED_GLASS_PANE," ");
        var edge=Ui.icon(Material.BLACK_STAINED_GLASS_PANE," ");
        for(int i=0;i<9;i++){
            var filler=i==0||i==8?glass:edge;
            inv.setItem(i,filler);inv.setItem(last+i,filler);
        }
        var tally=Ui.icon(Material.NETHER_STAR,"§d共享灵能   §f"+t.energy+" 点",
            "§7每答对一题或赢一场决斗，全队 +1 灵能","§e场上只剩一队时立即结算");
        tally.setAmount(Math.clamp(t.energy,1,64));inv.setItem(4,tally);
        if(menu.page==Page.EXCHANGE){
            inv.setItem(ROSTER_BUTTON,Ui.icon(Material.PLAYER_HEAD,"§b§l复活队伍成员",
                "§f"+PLAYER+" 点灵能 / 人  §7每人限一次","§7可选择自己，也可选择阵亡队友",
                canSingle()?"§e点击查看本队阵亡名单":"§c复活已关闭，可查看名单"));
            boolean bed=withBed();
            inv.setItem(TEAM_BUTTON,Ui.icon(!canTeam(t)?Material.BARRIER:bed?t.side.block("BED"):Material.TOTEM_OF_UNDYING,
                bed?"§c§l复活床":"§6§l复活全队 §7（不复床）",
                "§f"+TEAM+" 点灵能  §7每队限一次",bed?"§7恢复一心床，并复活全队阵亡成员":"§7全场拆床后仅复活全队阵亡成员",
                "§7不消耗或重置任何人的单人名额",
                canTeam(t)?(bed?(t.bed.repaired()?"§e点击兑换，维修机会已用":"§e可再用维修套件补到 2 心"):"§e点击兑换，回城台仍停用"):unavailable(t)));
            inv.setItem(GEM_BUTTON,Ui.icon(Material.EMERALD,"§a§l给予队友绿宝石",
                "§f"+GEM+" 点灵能 / 颗","§7直接存入本队队伍箱，满页自动扩容","§e点击兑换 1 颗，可重复兑换"));
            return;
        }
        inv.setItem(BACK_BUTTON,Ui.icon(Material.ARROW,"§e返回亡灵交易所"));
        for(Fighter target:game.roster.values()){
            if(target.team!=t||!available(target))continue;
            int slot=menu.choices.slotFor(target.id);
            var online=target.online();
            boolean offline=online==null;
            Material icon=!canSingle()?Material.BARRIER:target.singleRevival||offline?Material.GRAY_DYE:Material.PLAYER_HEAD;
            var item=Ui.icon(icon,
                "§f"+target.name+(target==f?" §a（自己）":"")+"  §d"+PLAYER+" 点",
                !canSingle()?"§c决胜阶段已关闭复活":target.singleRevival?"§c本局单人复活已使用":
                    offline?"§7离线中，等待重连":"§a点击复活该玩家",
                "§7每人一次，不复床，不占全队机会");
            if(icon==Material.PLAYER_HEAD&&online!=null){
                var profile=online.getPlayerProfile();
                if(profile.hasTextures())item.editMeta(org.bukkit.inventory.meta.SkullMeta.class,meta->meta.setPlayerProfile(profile));
            }
            inv.setItem(slot,item);
        }
    }
    boolean rightClick(Player p,Fighter f){
        var id=Ui.kind(p.getInventory().getItemInMainHand());
        if(id.equals("duel")&&duels.free(f)){duels.invites.later(p,f);return true;}
        if(duels.busy(f)){
            if(id.equals("end-duel"))duels.withdraw(f);
            return true;
        }
        if(!allowed(f))return false;
        if(id.equals("spirits")){laterOpen(p,f,false);return true;}
        if(id.equals("back-puzzle")&&observing(f)){
            game.plugin.later(()->{if(allowed(f)&&observing(f))enter(p,f);});return true;
        }
        if(!playing(f))return false;
        if(id.equals("board")){laterOpen(p,f,true);return true;}
        if(id.equals("observe")){
            game.plugin.later(()->{if(allowed(f)&&playing(f))observe(p,f,false);});return true;
        }
        return false;
    }
    void interact(PlayerInteractEvent event,Player p,Fighter f){
        boolean right=event.getAction().isRightClick();
        if(right&&rightClick(p,f))return;
        if(!allowed(f)||!playing(f))return;
        var r=room(f);
        int selected=p.getInventory().getHeldItemSlot();
        int pos=r.index(event.getClickedBlock());
        if(pos<0||selected>4)return;
        if(event.getAction().isLeftClick()||right&&selected==4)r.place(p,pos,MemoryRound.EMPTY);
        else if(right)r.place(p,pos,selected);
    }
    void click(InventoryClickEvent event,Menu m){
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player p)||!m.owner.equals(p.getUniqueId())||m.source!=this)return;
        Fighter f=game.member(p);
        if(!allowed(f)||!Ui.empty(event.getCursor())||event.isShiftClick()||!event.isLeftClick()&&!event.isRightClick())return;
        int index=event.getRawSlot();
        if(index<0||index>=m.inv.getSize())return;
        if(m.page==Page.PUZZLE){
            var r=room(f);if(r==null||!r.present)return;
            if(index==49){laterOpen(p,f,false);return;}
            for(int c=0;c<4;c++)if(index==16+c*9){r.palette=c;render(m,f);return;}
            for(int i=0;i<16;i++)if(index==tileCell(i)){
                r.place(p,i,event.isRightClick()?MemoryRound.EMPTY:r.palette);return;
            }
            return;
        }
        if(Ui.empty(m.inv.getItem(index)))return;
        UUID target=m.choices.targetAt(index);
        game.plugin.later(()->{
            if(!p.isOnline()||!allowed(f)||p.getOpenInventory().getTopInventory()!=m.inv)return;
            if(m.page==Page.EXCHANGE){
                if(index==ROSTER_BUTTON)show(p,f,Page.PLAYERS);
                else if(index==TEAM_BUTTON)redeemBed(p,f.team);
                else if(index==GEM_BUTTON)redeemGem(p,f.team);
            }else if(m.page==Page.PLAYERS){
                if(index==BACK_BUTTON)show(p,f,Page.EXCHANGE);
                else if(target!=null)redeemPlayer(p,f,game.roster.get(target));
            }
        });
    }
    private boolean enough(Player p,Squad t,int cost){
        if(t.energy>=cost)return true;
        Ui.fail(p,"还差 "+(cost-t.energy)+" 点灵能");return false;
    }
    private void redeemGem(Player p,Squad t){
        if(!enough(p,t,GEM))return;
        t.vault.deposit(new ItemStack(Material.EMERALD,1));
        t.energy-=GEM;
        game.teamMessage(t,"§d花费 "+GEM+" 点灵能 §8· §a1 颗绿宝石已存入队伍箱 §7· 剩余 "+t.energy+" 点");
        updateTeam(t);
    }
    private void redeemPlayer(Player p,Fighter buyer,Fighter target){
        if(!canSingle()){Ui.fail(p,"决胜阶段已关闭所有复活");return;}
        var team=buyer.team;
        if(target==null||target.team!=team||!allowed(target)||target.online()==null||target.singleRevival){
            Ui.fail(p,"该玩家已回归或已用过单人复活");return;
        }
        if(!enough(p,team,PLAYER))return;
        team.energy-=PLAYER;target.singleRevival=true;
        team.waitingForRevival=false;
        game.revive(target);
        game.say(target.display()+" §a消耗 4 点队伍灵能重返战场！");
        game.teamMessage(team,target.display()+" §7的单人复活机会已用。"+(canTeam(team)?"§a全队复活仍可用。":unavailable(team)));
        updateTeam(team);game.evaluate();
    }
    private void redeemBed(Player p,Squad team){
        if(!canTeam(team)){Ui.fail(p,unavailable(team));return;}
        if(team.bed.standing()||team.footData==null||team.headData==null){
            Ui.fail(p,"当前无法复床");return;
        }
        if(!enough(p,team,TEAM))return;
        boolean restore=withBed();
        if(restore&&!game.restoreBed(team,Match.Restoration.SPIRIT)){Ui.fail(p,"床位暂不可用，未扣灵能");return;}
        team.energy-=TEAM;team.waitingForRevival=false;team.teamRevived=true;
        for(Fighter f:List.copyOf(game.roster.values())){
            if(f.team!=team||!f.out||f.left)continue;
            if(f.offline){
                f.out=false;f.reborn=game.age;f.pick=f.axe=0;f.shears=false;f.pendingRevival=true;
            }else if(f.online()!=null&&game.plugin.current.get(f.id)==game)game.revive(f);
        }
        if(restore){
            game.bases.openPad(team);
            game.forPlayers(to->{if(game.member(to).team==team)game.plugin.shop.refreshTeam(game,to);});
        }
        game.say(team.side.name+" §a消耗 12 点灵能，全队重返战场！"+(restore?" §c恢复一心床":" §7全场拆床后不复床。"));
        game.teamMessage(team,"§d已用全队复活机会。§f每个人原有的单人复活次数保持不变。");
        if(restore&&team.bed.canRepair()){
            game.teamMessage(team,"§b维修套件仍可用。§f现在交付可补到 2 心，等床再被摧毁后交付则重建 1 心。两种用法共用一次机会。");
        }
        updateTeam(team);game.evaluate();
    }
}
