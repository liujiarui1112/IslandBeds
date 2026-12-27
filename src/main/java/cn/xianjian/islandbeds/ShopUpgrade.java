package cn.xianjian.islandbeds;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Add missing goods and migrate the old stock fireball without rewriting custom offers or comments. */
final class ShopUpgrade {
    enum Change {
        FIREBALL("fireball","GOLD",4), SCROLL("recall-scroll","GOLD",10),
        TURRET("defense-turret","IRON",288), AXE("execution-axe","GOLD",88),
        ROPE("safety-rope","GOLD",12), PIG("crazy-pig","GOLD",20), PARROT("courier","GOLD",12),
        MASK("wool-mask","GOLD",20), DOUBLE("double","GOLD",36);
        final String id,key;
        final List<Object> after;
        Change(String id,String currency,int cost){
            this.id=id;
            key="items."+id;
            after=List.of(currency,cost,1);
        }
    }
    private static final Pattern ITEMS=Pattern.compile("(?m)^(\\uFEFF?items:\\h*(?:#.*)?)(\\R)(\\h+)(?=\\S)");
    private static final String START="(?m)^(\\h+fireball:";
    private static final String END="(?=\\h*(?:#.*)?$)";
    private static final Pattern FLOW=Pattern.compile(START+"\\h*)\\[\\h*IRON\\h*,\\h*40\\h*,\\h*1\\h*\\]"+END);
    private static final Pattern BLOCK=Pattern.compile(START+")\\h*\\R(\\h+)-\\h+IRON\\h*\\R\\2-\\h+40\\h*\\R\\2-\\h+1"+END);

    static EnumSet<Change> apply(YamlConfiguration shop){
        var changes=EnumSet.noneOf(Change.class);
        if(!shop.isConfigurationSection("items"))return changes;
        if(!shop.contains("shop-version")&&shop.getStringList(Change.FIREBALL.key).equals(List.of("IRON","40","1"))){
            changes.add(Change.FIREBALL);
            shop.set("shop-version",2);
        }
        for(Change change:Change.values())
            if(change!=Change.FIREBALL&&!shop.contains(change.key))changes.add(change);
        for(var change:changes)shop.set(change.key,change.after);
        return changes;
    }

    private static Map<String,Object> entries(YamlConfiguration config){
        var values=new HashMap<>(config.getValues(true));
        values.values().removeIf(v->v instanceof ConfigurationSection);
        return values;
    }

    static void persist(Path file,String original,Set<Change> changes,Logger log){
        if(changes.isEmpty())return;
        try {
            String text=original;
            if(changes.contains(Change.FIREBALL)){
                var line=FLOW.matcher(text);
                text=line.find()?line.replaceFirst("$1"+Change.FIREBALL.after):
                    BLOCK.matcher(text).replaceFirst("$1 "+Change.FIREBALL.after);
                String nl=original.contains("\r\n")?"\r\n":"\n";
                text+=(text.endsWith("\n")?"":nl)+"shop-version: 2"+nl;
            }
            for(Change change:changes)if(change!=Change.FIREBALL)
                text=ITEMS.matcher(text).replaceFirst("$1$2$3"+change.id+": "+change.after+"$2$3");
            var expected=new YamlConfiguration();
            expected.loadFromString(original);
            apply(expected);
            var check=new YamlConfiguration();
            check.loadFromString(text);
            if(!entries(check).equals(entries(expected))||!Files.readString(file).equals(original)){
                log.warning("已在内存更新商品 "+changes+"。shop.yml 格式特殊或已被修改，保留原文件。");
                return;
            }
            Records.write(file,text);
            log.info("已更新 shop.yml 中的商品 "+changes);
        }catch(IOException|InvalidConfigurationException e){
            log.warning("已在内存更新商品 "+changes+"，未写入 shop.yml。"+e.getMessage());
        }
    }
}
