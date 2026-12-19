package com.craftwarmc.duels;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/** Kit de duelo: armadura, inventario, mano secundaria y efectos. */
public class Kit {
    private final String name;
    private boolean enabled = true;
    private ItemStack[] storage = new ItemStack[36];
    private ItemStack[] armor = new ItemStack[4]; // boots, leggings, chestplate, helmet (orden de Bukkit)
    private ItemStack offhand;
    private final List<String> effects = new ArrayList<>(); // "TIPO:NIVEL:SEGUNDOS" (-1 = infinito)

    public Kit(String name) {
        this.name = name;
    }

    public String getName() { return name; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public List<String> getEffects() { return effects; }

    /** Copia el inventario actual del jugador al kit (armadura, mano secundaria y objetos). */
    public void captureFrom(Player p) {
        PlayerInventory inv = p.getInventory();
        storage = ItemUtil.cloneArray(inv.getStorageContents(), 36);
        armor = ItemUtil.cloneArray(inv.getArmorContents(), 4);
        ItemStack off = inv.getItemInOffHand();
        offhand = ItemUtil.isAir(off) ? null : off.clone();
    }

    /** Equipa automáticamente TODO el kit al jugador. */
    public void apply(Player p) {
        PlayerInventory inv = p.getInventory();
        p.closeInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        inv.setItemInOffHand(new ItemStack(Material.AIR));
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());

        inv.setStorageContents(ItemUtil.cloneArray(storage, 36));
        inv.setArmorContents(ItemUtil.cloneArray(armor, 4));
        inv.setItemInOffHand(offhand == null ? new ItemStack(Material.AIR) : offhand.clone());
        inv.setHeldItemSlot(0);

        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setLevel(0);
        p.setExp(0f);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setExhaustion(0f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        p.setVelocity(new Vector(0, 0, 0));
        p.setHealth(p.getMaxHealth());
        for (String s : effects) {
            PotionEffect e = parseEffect(s);
            if (e != null) p.addPotionEffect(e);
        }
        p.updateInventory();
    }

    public static PotionEffect parseEffect(String s) {
        if (s == null) return null;
        String[] parts = s.split(":");
        PotionEffectType type = effectType(parts[0]);
        if (type == null) return null;
        int amp = 0;
        int sec = -1;
        try {
            if (parts.length > 1) amp = Integer.parseInt(parts[1].trim());
            if (parts.length > 2) sec = Integer.parseInt(parts[2].trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        int ticks = sec < 0 ? -1 : sec * 20; // -1 = duración infinita (1.19.4+)
        return new PotionEffect(type, ticks, Math.max(0, amp));
    }

    @SuppressWarnings("deprecation")
    public static PotionEffectType effectType(String name) {
        if (name == null) return null;
        String n = name.trim();
        PotionEffectType t = PotionEffectType.getByName(n.toUpperCase());
        if (t == null) t = PotionEffectType.getByKey(NamespacedKey.minecraft(n.toLowerCase()));
        return t;
    }

    public void save(ConfigurationSection s) {
        s.set("enabled", enabled);
        for (int i = 0; i < 36; i++) if (storage[i] != null) s.set("storage." + i, storage[i]);
        String[] names = {"boots", "leggings", "chestplate", "helmet"};
        for (int i = 0; i < 4; i++) if (armor[i] != null) s.set("armor." + names[i], armor[i]);
        if (offhand != null) s.set("offhand", offhand);
        s.set("effects", new ArrayList<>(effects));
    }

    public static Kit load(String name, ConfigurationSection s) {
        Kit k = new Kit(name);
        k.enabled = s.getBoolean("enabled", true);
        for (int i = 0; i < 36; i++) k.storage[i] = s.getItemStack("storage." + i);
        String[] names = {"boots", "leggings", "chestplate", "helmet"};
        for (int i = 0; i < 4; i++) k.armor[i] = s.getItemStack("armor." + names[i]);
        k.offhand = s.getItemStack("offhand");
        k.effects.addAll(s.getStringList("effects"));
        return k;
    }
}
