package cn.xianjian.islandbeds;

import org.bukkit.Material;
import org.bukkit.Color;
import net.kyori.adventure.text.format.NamedTextColor;

enum Side {
    R("红","c","RED",0xDC3642,NamedTextColor.RED),
    B("蓝","9","BLUE",0x345BE1,NamedTextColor.BLUE),
    G("绿","a","LIME",0x6DBD20,NamedTextColor.GREEN),
    Y("黄","e","YELLOW",0xFFCD24,NamedTextColor.YELLOW);
    final String shortName, tint, name, material;
    final Color dye;
    final NamedTextColor color;
    Side(String name,String code,String material,int rgb,NamedTextColor color) {
        this.shortName=name;this.tint="§"+code;this.name=tint+name+"队";
        this.material=material; this.dye=Color.fromRGB(rgb);this.color=color;
    }
    Material block(String suffix){return Material.valueOf(material+"_"+suffix);}
}
