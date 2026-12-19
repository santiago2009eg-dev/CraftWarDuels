package com.craftwarmc.duels;

import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Construcción de items para los menús. */
public final class ItemUtil {
    private ItemUtil() {}

    public static Material material(String name, Material fallback) {
        if (name == null) return fallback;
        Material m = Material.matchMaterial(name);
        return m == null ? fallback : m;
    }

    public static ItemStack simple(Material m, String name, String... lore) {
        return simple(m, name, Arrays.asList(lore));
    }

    public static ItemStack simple(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Text.color(name));
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(Text.color(s));
            meta.setLore(l);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            it.setItemMeta(meta);
        }
        return it;
    }

    /** Construye un item desde una sección de menus.yml (material, name, lore). */
    public static ItemStack fromConfig(ConfigurationSection s, String... pairs) {
        if (s == null) return new ItemStack(Material.STONE);
        Material m = material(s.getString("material"), Material.STONE);
        return simple(m, Text.replace(s.getString("name", " "), pairs), Text.replace(s.getStringList("lore"), pairs));
    }

    public static ItemStack head(OfflinePlayer owner, String name, List<String> lore) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) it.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(owner);
            meta.setDisplayName(Text.color(name));
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(Text.color(s));
            meta.setLore(l);
            it.setItemMeta(meta);
        }
        return it;
    }

    public static boolean isAir(ItemStack it) {
        return it == null || it.getType() == Material.AIR;
    }

    public static ItemStack[] cloneArray(ItemStack[] src, int size) {
        ItemStack[] out = new ItemStack[size];
        if (src == null) return out;
        for (int i = 0; i < size && i < src.length; i++) out[i] = src[i] == null ? null : src[i].clone();
        return out;
    }
}
